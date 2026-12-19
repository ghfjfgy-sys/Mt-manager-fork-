package com.example.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import com.example.BuildConfig
import com.example.IShizukuShellService
import com.example.model.FileCategory
import com.example.model.FileEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.io.ByteArrayOutputStream
import java.io.File

enum class ShizukuStatus {
    NOT_RUNNING,
    PERMISSION_REQUIRED,
    CONNECTING,
    CONNECTED_SHELL,
    CONNECTED_ROOT,
    ERROR
}

/**
 * Manages the lifecycle and privileged IPC connection to Shizuku or Shizuku-Next.
 * Both Shizuku and Shizuku-Next share the standard `moe.shizuku.privileged.api` binder protocol.
 */
object ShizukuManager {

    private const val REQUEST_CODE_SHIZUKU = 9021
    private const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    private const val MAX_CHUNK = ShizukuShellService.MAX_CHUNK_BYTES

    private val _status = MutableStateFlow(ShizukuStatus.NOT_RUNNING)
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    private val _uid = MutableStateFlow<Int?>(null)
    val uid: StateFlow<Int?> = _uid.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    @Volatile
    private var service: IShizukuShellService? = null

    @Volatile
    private var listenersRegistered = false

    @Volatile
    private var serviceBound = false

    private val userServiceArgs: Shizuku.UserServiceArgs by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(BuildConfig.APPLICATION_ID, ShizukuShellService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("shizuku_shell")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            if (binder == null || !binder.pingBinder()) {
                service = null
                _uid.value = null
                _status.value = ShizukuStatus.ERROR
                _lastError.value = "Shizuku service binder is inactive"
                return
            }
            val shell = IShizukuShellService.Stub.asInterface(binder)
            service = shell
            val myUid = runCatching { shell.uid }.getOrDefault(-1)
            _uid.value = if (myUid >= 0) myUid else null
            _lastError.value = null
            _status.value = if (myUid == 0) {
                ShizukuStatus.CONNECTED_ROOT
            } else {
                ShizukuStatus.CONNECTED_SHELL
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
            serviceBound = false
            _uid.value = null
            refreshStatus()
        }
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshStatus(autoBind = true)
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        service = null
        serviceBound = false
        _uid.value = null
        _status.value = ShizukuStatus.NOT_RUNNING
    }

    private val permissionResultListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == REQUEST_CODE_SHIZUKU) {
            if (grantResult == PackageManager.PERMISSION_GRANTED) {
                _lastError.value = null
                bindService()
            } else {
                _status.value = ShizukuStatus.PERMISSION_REQUIRED
                _lastError.value = "Shizuku permission denied"
            }
        }
    }

    fun registerListeners() {
        if (listenersRegistered) return
        runCatching {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(permissionResultListener)
            listenersRegistered = true
        }.onFailure {
            _status.value = ShizukuStatus.NOT_RUNNING
        }
        refreshStatus(autoBind = true)
    }

    fun unregisterListeners() {
        if (!listenersRegistered) return
        runCatching {
            Shizuku.removeBinderReceivedListener(binderReceivedListener)
            Shizuku.removeBinderDeadListener(binderDeadListener)
            Shizuku.removeRequestPermissionResultListener(permissionResultListener)
        }
        listenersRegistered = false
    }

    fun isBinderAlive(): Boolean = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    fun hasPermission(): Boolean {
        if (!isBinderAlive()) return false
        return runCatching {
            if (Shizuku.isPreV11()) false
            else Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
    }

    fun isReady(): Boolean {
        val current = service ?: return false
        return runCatching { current.asBinder().pingBinder() }.getOrDefault(false)
    }

    fun isRunningAsRoot(): Boolean = _uid.value == 0 && isReady()

    fun refreshStatus(autoBind: Boolean = false) {
        if (!isBinderAlive()) {
            service = null
            _uid.value = null
            _status.value = ShizukuStatus.NOT_RUNNING
            return
        }
        if (!hasPermission()) {
            _status.value = ShizukuStatus.PERMISSION_REQUIRED
            return
        }
        if (isReady()) {
            val myUid = _uid.value ?: runCatching { service?.uid }.getOrNull()
            _uid.value = myUid
            _status.value = if (myUid == 0) ShizukuStatus.CONNECTED_ROOT else ShizukuStatus.CONNECTED_SHELL
            return
        }
        if (autoBind) {
            bindService()
        } else {
            _status.value = ShizukuStatus.PERMISSION_REQUIRED
        }
    }

    fun requestPermission() {
        if (!isBinderAlive()) {
            _status.value = ShizukuStatus.NOT_RUNNING
            _lastError.value = "Shizuku or Shizuku-Next is not running"
            return
        }
        runCatching {
            if (Shizuku.isPreV11()) {
                _status.value = ShizukuStatus.ERROR
                _lastError.value = "Shizuku v11+ is required"
            } else if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                bindService()
            } else if (Shizuku.shouldShowRequestPermissionRationale()) {
                _status.value = ShizukuStatus.PERMISSION_REQUIRED
                Shizuku.requestPermission(REQUEST_CODE_SHIZUKU)
            } else {
                Shizuku.requestPermission(REQUEST_CODE_SHIZUKU)
            }
        }.onFailure { ex ->
            _status.value = ShizukuStatus.ERROR
            _lastError.value = ex.message ?: "Failed to request Shizuku permission"
        }
    }

    fun bindService() {
        if (!isBinderAlive() || !hasPermission()) {
            refreshStatus(autoBind = false)
            return
        }
        if (isReady()) {
            refreshStatus(autoBind = false)
            return
        }
        _status.value = ShizukuStatus.CONNECTING
        runCatching {
            Shizuku.bindUserService(userServiceArgs, serviceConnection)
            serviceBound = true
        }.onFailure { ex ->
            serviceBound = false
            _status.value = ShizukuStatus.ERROR
            _lastError.value = ex.message ?: "Could not bind Shizuku UserService"
        }
    }

    fun unbindService() {
        if (serviceBound) {
            runCatching { Shizuku.unbindUserService(userServiceArgs, serviceConnection, true) }
            serviceBound = false
        }
        service = null
        _uid.value = null
        refreshStatus(autoBind = false)
    }

    fun launchShizukuApp(context: Context): Boolean {
        val pm = context.packageManager
        val intent: Intent? = pm.getLaunchIntentForPackage(SHIZUKU_PACKAGE)
        return if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(intent); true }.getOrDefault(false)
        } else {
            false
        }
    }

    suspend fun exec(command: String): ShellResult = withContext(Dispatchers.IO) {
        val s = service ?: return@withContext ShellResult(
            exitCode = 127,
            stdout = "",
            stderr = "Shizuku service not connected"
        )
        runCatching {
            val raw = s.exec(command)
            val nl = raw.indexOf('\n')
            val nul = raw.indexOf('\u0000')
            val code = raw.substring(0, nl.coerceAtLeast(0)).toIntOrNull() ?: -1
            val stdout = if (nl >= 0 && nul > nl) raw.substring(nl + 1, nul) else ""
            val stderr = if (nul >= 0) raw.substring(nul + 1) else ""
            ShellResult(code, stdout, stderr)
        }.getOrElse { ex ->
            ShellResult(-1, "", ex.message ?: "Shizuku exec failed")
        }
    }

    suspend fun listDirectory(dirPath: String, showHidden: Boolean): Result<List<FileEntry>> =
        withContext(Dispatchers.IO) {
            val s = service ?: return@withContext Result.failure(
                SecurityException("Shizuku service not connected")
            )
            runCatching {
                val raw = s.listDir(dirPath, showHidden)
                val usedRoot = _uid.value == 0
                val list = mutableListOf<FileEntry>()
                val parent = File(dirPath).parent
                if (parent != null) {
                    list.add(
                        FileEntry(
                            id = "parent::$parent",
                            name = "..",
                            path = parent,
                            isDirectory = true,
                            sizeBytes = 0L,
                            lastModified = 0L,
                            category = FileCategory.PARENT,
                            isParentLink = true
                        )
                    )
                }
                val normalizedDir = if (dirPath == "/") "/" else "${dirPath.trimEnd('/')}/"
                when {
                    raw.startsWith("OK\n") -> {
                        val body = raw.removePrefix("OK\n")
                        val lineRegex = Regex(
                            """^([dlcbps\-][rwxstST\-]{9})\s+\d+\s+(\S+)\s+(\S+)\s+(\d+)\s+\S+\s+\S+\s+(.+)$"""
                        )
                        for (rawLine in body.lines()) {
                            val line = rawLine.trim()
                            if (line.isEmpty() || line.startsWith("total ")) continue
                            val m = lineRegex.matchEntire(line) ?: continue
                            val perm = m.groupValues[1]
                            val owner = m.groupValues[2]
                            val group = m.groupValues[3]
                            val size = m.groupValues[4].toLongOrNull() ?: 0L
                            val rawName = m.groupValues[5]
                            val name = if (perm.startsWith('l') && rawName.contains(" -> ")) {
                                rawName.substringBefore(" -> ")
                            } else {
                                rawName
                            }
                            if (name == "." || name == "..") continue
                            if (!showHidden && name.startsWith(".")) continue
                            val isDir = perm.startsWith('d') || (perm.startsWith('l') && !name.contains('.'))
                            val fullPath = "$normalizedDir$name"
                            list.add(
                                FileEntry(
                                    id = fullPath,
                                    name = name,
                                    path = fullPath,
                                    isDirectory = isDir,
                                    sizeBytes = if (isDir) 0L else size,
                                    lastModified = 0L,
                                    category = if (isDir) FileCategory.FOLDER else FileRepository.classifyFile(name),
                                    permissions = perm,
                                    octalMode = RootShell.permStringToOctal(perm),
                                    ownerGroup = "$owner:$group",
                                    mimeType = FileRepository.guessMimeType(name),
                                    isHidden = name.startsWith("."),
                                    isReadable = true,
                                    isWritable = true,
                                    usedRoot = usedRoot
                                )
                            )
                        }
                    }
                    raw.startsWith("JAVA\n") -> {
                        val body = raw.removePrefix("JAVA\n")
                        for (rawLine in body.lines()) {
                            if (rawLine.isBlank()) continue
                            val parts = rawLine.split('\t', limit = 4)
                            if (parts.size < 4) continue
                            val perm = parts[0]
                            val size = parts[1].toLongOrNull() ?: 0L
                            val mtime = parts[2].toLongOrNull() ?: 0L
                            val name = parts[3]
                            if (name == "." || name == "..") continue
                            if (!showHidden && name.startsWith(".")) continue
                            val isDir = perm.startsWith('d')
                            val fullPath = "$normalizedDir$name"
                            list.add(
                                FileEntry(
                                    id = fullPath,
                                    name = name,
                                    path = fullPath,
                                    isDirectory = isDir,
                                    sizeBytes = if (isDir) 0L else size,
                                    lastModified = mtime,
                                    category = if (isDir) FileCategory.FOLDER else FileRepository.classifyFile(name),
                                    permissions = perm,
                                    octalMode = RootShell.permStringToOctal(perm),
                                    ownerGroup = if (usedRoot) "root:root" else "shell:shell",
                                    mimeType = FileRepository.guessMimeType(name),
                                    isHidden = name.startsWith("."),
                                    isReadable = true,
                                    isWritable = true,
                                    usedRoot = usedRoot
                                )
                            )
                        }
                    }
                    else -> {
                        throw SecurityException(raw.removePrefix("ERR\n").ifEmpty { "Shizuku cannot list $dirPath" })
                    }
                }
                list
            }
        }

    suspend fun readBytes(path: String, maxBytes: Int = 1024 * 1024): Result<ByteArray> =
        withContext(Dispatchers.IO) {
            val s = service ?: return@withContext Result.failure(
                SecurityException("Shizuku service not connected")
            )
            runCatching {
                val out = ByteArrayOutputStream()
                var offset = 0L
                while (offset < maxBytes) {
                    val reqLen = minOf(MAX_CHUNK, maxBytes - offset.toInt())
                    val chunk = s.readFileChunk(path, offset, reqLen)
                    if (chunk.isEmpty()) break
                    out.write(chunk)
                    offset += chunk.size
                    if (chunk.size < reqLen) break
                }
                val result = out.toByteArray()
                if (result.isEmpty() && !s.exists(path)) {
                    throw SecurityException("Permission denied or file missing via Shizuku: $path")
                }
                result
            }
        }

    suspend fun readPage(path: String, offset: Long, length: Int): Result<Pair<Long, ByteArray>> =
        withContext(Dispatchers.IO) {
            val s = service ?: return@withContext Result.failure(
                SecurityException("Shizuku service not connected")
            )
            runCatching {
                val total = s.getFileSize(path)
                val out = ByteArrayOutputStream()
                var cursor = offset.coerceAtLeast(0L)
                var remaining = length.coerceAtLeast(0)
                while (remaining > 0) {
                    val reqLen = minOf(MAX_CHUNK, remaining)
                    val chunk = s.readFileChunk(path, cursor, reqLen)
                    if (chunk.isEmpty()) break
                    out.write(chunk)
                    cursor += chunk.size
                    remaining -= chunk.size
                    if (chunk.size < reqLen) break
                }
                val bytes = out.toByteArray()
                if (total < 0L && bytes.isEmpty()) {
                    throw SecurityException("Cannot inspect $path via Shizuku")
                }
                maxOf(total.coerceAtLeast(0L), offset + bytes.size) to bytes
            }
        }

    suspend fun writeBytes(path: String, data: ByteArray): Result<Unit> =
        withContext(Dispatchers.IO) {
            val s = service ?: return@withContext Result.failure(
                SecurityException("Shizuku service not connected")
            )
            runCatching {
                if (data.isEmpty()) {
                    val err = s.writeFileChunk(path, ByteArray(0), false)
                    if (err.isNotEmpty()) throw IllegalStateException(err)
                    return@runCatching
                }
                var offset = 0
                while (offset < data.size) {
                    val end = minOf(offset + MAX_CHUNK, data.size)
                    val slice = data.copyOfRange(offset, end)
                    val err = s.writeFileChunk(path, slice, offset > 0)
                    if (err.isNotEmpty()) throw IllegalStateException(err)
                    offset = end
                }
            }
        }

    suspend fun chmod(path: String, octalMode: String, recursive: Boolean = false): Result<Unit> =
        withContext(Dispatchers.IO) {
            val s = service ?: return@withContext Result.failure(
                SecurityException("Shizuku service not connected")
            )
            runCatching {
                val err = s.chmodPath(path, octalMode, recursive)
                if (err.isNotEmpty()) throw IllegalStateException(err)
            }
        }

    suspend fun delete(path: String): Result<Unit> = withContext(Dispatchers.IO) {
        val s = service ?: return@withContext Result.failure(
            SecurityException("Shizuku service not connected")
        )
        runCatching {
            val err = s.deletePath(path)
            if (err.isNotEmpty()) throw IllegalStateException(err)
        }
    }

    suspend fun rename(src: String, dst: String): Result<Unit> = withContext(Dispatchers.IO) {
        val s = service ?: return@withContext Result.failure(
            SecurityException("Shizuku service not connected")
        )
        runCatching {
            val err = s.movePath(src, dst)
            if (err.isNotEmpty()) throw IllegalStateException(err)
        }
    }

    suspend fun copy(src: String, dst: String): Result<Unit> = withContext(Dispatchers.IO) {
        val s = service ?: return@withContext Result.failure(
            SecurityException("Shizuku service not connected")
        )
        runCatching {
            val err = s.copyPath(src, dst)
            if (err.isNotEmpty()) throw IllegalStateException(err)
        }
    }

    suspend fun mkdir(path: String): Result<Unit> = withContext(Dispatchers.IO) {
        val s = service ?: return@withContext Result.failure(
            SecurityException("Shizuku service not connected")
        )
        runCatching {
            val err = s.mkdirPath(path)
            if (err.isNotEmpty()) throw IllegalStateException(err)
        }
    }

    suspend fun touch(path: String): Result<Unit> = withContext(Dispatchers.IO) {
        val s = service ?: return@withContext Result.failure(
            SecurityException("Shizuku service not connected")
        )
        runCatching {
            val err = s.touchPath(path)
            if (err.isNotEmpty()) throw IllegalStateException(err)
        }
    }
}
