package com.example.data

import android.content.Context
import android.os.Environment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class RecycleItem(
    val trashName: String,
    val trashPath: String,
    val originalPath: String,
    val originalName: String,
    val deletedAtMs: Long,
    val isDirectory: Boolean,
    val sizeBytes: Long
) {
    fun remainingDays(nowMs: Long = System.currentTimeMillis(), retentionDays: Int = DualDexDirs.RECYCLE_RETENTION_DAYS): Int {
        val expiresAt = deletedAtMs + retentionDays * DualDexDirs.DAY_MS
        val leftMs = (expiresAt - nowMs).coerceAtLeast(0L)
        return ((leftMs + DualDexDirs.DAY_MS - 1) / DualDexDirs.DAY_MS).toInt()
    }
}

/**
 * Organized MT Manager-style root workspace (`DualDex/`):
 * - `DualDex/apks/`      — extracted & exported APKs
 * - `DualDex/keys/`      — custom signature keys (`.jks`, `.p12`, `.bks`)
 * - `DualDex/.recycle/`  — soft-deleted items, auto-purged after 7 days
 *
 * Prefers `/storage/emulated/0/DualDex/` when writable; falls back seamlessly to
 * app external storage (`Android/data/<pkg>/files/DualDex/`) or internal storage so
 * operations never crash under strict Scoped Storage.
 */
object DualDexDirs {

    const val ROOT_FOLDER_NAME = "DualDex"
    const val APKS_FOLDER_NAME = "apks"
    const val KEYS_FOLDER_NAME = "keys"
    const val RECYCLE_FOLDER_NAME = ".recycle"
    const val INDEX_FILE_NAME = "recycle_index.json"
    const val RECYCLE_RETENTION_DAYS = 7
    const val DAY_MS = 24L * 60L * 60L * 1000L

    fun rootDir(context: Context): File {
        val sharedRoot = runCatching {
            val ext = Environment.getExternalStorageDirectory()
            if (ext != null && ext.exists()) File(ext, ROOT_FOLDER_NAME) else null
        }.getOrNull()

        if (sharedRoot != null && (sharedRoot.exists() && sharedRoot.canWrite() || runCatching { sharedRoot.mkdirs() }.getOrDefault(false))) {
            return sharedRoot
        }

        val appExt = context.getExternalFilesDir(null)?.let { File(it, ROOT_FOLDER_NAME) }
        if (appExt != null && (appExt.exists() || runCatching { appExt.mkdirs() }.getOrDefault(false))) {
            return appExt
        }

        return File(context.filesDir, ROOT_FOLDER_NAME).apply { mkdirs() }
    }

    fun apksDir(context: Context): File = File(rootDir(context), APKS_FOLDER_NAME).apply { mkdirs() }

    fun keysDir(context: Context): File = File(rootDir(context), KEYS_FOLDER_NAME).apply { mkdirs() }

    fun recycleDir(context: Context): File = File(rootDir(context), RECYCLE_FOLDER_NAME).apply { mkdirs() }

    fun ensureStructure(context: Context): File {
        val root = rootDir(context)
        apksDir(context)
        keysDir(context)
        recycleDir(context)
        return root
    }

    fun isInsideRecycle(context: Context, path: String): Boolean {
        val recPath = recycleDir(context).absolutePath.trimEnd('/')
        val norm = path.trimEnd('/')
        return norm == recPath || norm.startsWith("$recPath/")
    }

    /**
     * Moves a local file/directory into `DualDex/.recycle/` and records metadata so it can be
     * restored or automatically purged after [RECYCLE_RETENTION_DAYS] days.
     */
    suspend fun moveToRecycle(context: Context, source: File): Result<RecycleItem> = withContext(Dispatchers.IO) {
        runCatching {
            require(source.exists()) { "Source not found: ${source.absolutePath}" }
            val rDir = recycleDir(context)
            val now = System.currentTimeMillis()
            val safeName = source.name.replace('/', '_')
            val trashName = "${now}_$safeName"
            val dest = File(rDir, trashName)
            val totalSize = computeSize(source)

            val moved = source.renameTo(dest)
            if (!moved) {
                if (source.isDirectory) {
                    source.copyRecursively(dest, overwrite = true)
                    source.deleteRecursively()
                } else {
                    source.copyTo(dest, overwrite = true)
                    if (!source.delete()) {
                        dest.delete()
                        throw IllegalStateException("Could not move ${source.name} to .recycle")
                    }
                }
            }
            dest.setLastModified(now)

            val item = RecycleItem(
                trashName = trashName,
                trashPath = dest.absolutePath,
                originalPath = source.absolutePath,
                originalName = source.name,
                deletedAtMs = now,
                isDirectory = dest.isDirectory,
                sizeBytes = totalSize
            )
            val index = loadIndex(rDir).toMutableMap()
            index[trashName] = item
            saveIndex(rDir, index.values.toList())
            item
        }
    }

    suspend fun listRecycleItems(context: Context): List<RecycleItem> = withContext(Dispatchers.IO) {
        val rDir = recycleDir(context)
        val index = loadIndex(rDir).toMutableMap()
        val entries = rDir.listFiles()
            ?.filter { it.name != INDEX_FILE_NAME }
            .orEmpty()

        val result = mutableListOf<RecycleItem>()
        for (f in entries) {
            val existing = index[f.name]
            if (existing != null) {
                result.add(existing.copy(trashPath = f.absolutePath, isDirectory = f.isDirectory))
            } else {
                // Recover orphan items sitting inside .recycle/
                val orig = f.name.substringAfter('_', f.name)
                result.add(
                    RecycleItem(
                        trashName = f.name,
                        trashPath = f.absolutePath,
                        originalPath = File(rootDir(context), orig).absolutePath,
                        originalName = orig,
                        deletedAtMs = f.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis(),
                        isDirectory = f.isDirectory,
                        sizeBytes = computeSize(f)
                    )
                )
            }
        }
        result.sortedByDescending { it.deletedAtMs }
    }

    suspend fun restoreItem(context: Context, item: RecycleItem): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val rDir = recycleDir(context)
            val src = File(item.trashPath)
            require(src.exists()) { "Item missing from .recycle" }
            val orig = File(item.originalPath)
            val target = if (!orig.exists()) orig else {
                val base = orig.nameWithoutExtension
                val ext = orig.extension.let { if (it.isNotEmpty()) ".$it" else "" }
                File(orig.parentFile ?: rootDir(context), "${base}_restored$ext")
            }
            target.parentFile?.mkdirs()
            val moved = src.renameTo(target)
            if (!moved) {
                if (src.isDirectory) {
                    src.copyRecursively(target, overwrite = true)
                    src.deleteRecursively()
                } else {
                    src.copyTo(target, overwrite = true)
                    src.delete()
                }
            }
            val updated = loadIndex(rDir).toMutableMap().apply { remove(item.trashName) }
            saveIndex(rDir, updated.values.toList())
            target
        }
    }

    suspend fun deletePermanently(context: Context, item: RecycleItem): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val rDir = recycleDir(context)
            val target = File(item.trashPath)
            if (target.exists()) {
                val ok = if (target.isDirectory) target.deleteRecursively() else target.delete()
                if (!ok) throw IllegalStateException("Failed to permanently delete ${item.originalName}")
            }
            val updated = loadIndex(rDir).toMutableMap().apply { remove(item.trashName) }
            saveIndex(rDir, updated.values.toList())
        }
    }

    suspend fun emptyRecycleBin(context: Context): Int = withContext(Dispatchers.IO) {
        val rDir = recycleDir(context)
        var removed = 0
        rDir.listFiles()?.forEach { f ->
            if (f.name == INDEX_FILE_NAME) return@forEach
            val ok = if (f.isDirectory) f.deleteRecursively() else f.delete()
            if (ok) removed++
        }
        saveIndex(rDir, emptyList())
        removed
    }

    /**
     * Automatically deletes items inside `.recycle/` older than [retentionDays] days (default 7).
     */
    suspend fun purgeExpiredInDir(
        rDir: File,
        nowMs: Long = System.currentTimeMillis(),
        retentionDays: Int = RECYCLE_RETENTION_DAYS
    ): Int = withContext(Dispatchers.IO) {
        if (!rDir.exists()) return@withContext 0
        val cutoff = nowMs - (retentionDays * DAY_MS)
        val index = loadIndex(rDir).toMutableMap()
        var purged = 0

        rDir.listFiles()?.forEach { f ->
            if (f.name == INDEX_FILE_NAME) return@forEach
            val deletedAt = index[f.name]?.deletedAtMs ?: f.lastModified()
            if (deletedAt in 1..cutoff) {
                val ok = if (f.isDirectory) f.deleteRecursively() else f.delete()
                if (ok) {
                    index.remove(f.name)
                    purged++
                }
            }
        }
        // Also prune dead index entries whose files no longer exist
        val existingNames = rDir.list()?.toSet().orEmpty()
        val cleaned = index.values.filter { it.trashName in existingNames }
        if (cleaned.size != index.size || purged > 0) {
            saveIndex(rDir, cleaned)
        }
        purged
    }

    suspend fun purgeExpiredRecycle(
        context: Context,
        nowMs: Long = System.currentTimeMillis(),
        retentionDays: Int = RECYCLE_RETENTION_DAYS
    ): Int = purgeExpiredInDir(recycleDir(context), nowMs, retentionDays)

    private fun computeSize(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        return file.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    private fun loadIndex(rDir: File): Map<String, RecycleItem> {
        val idxFile = File(rDir, INDEX_FILE_NAME)
        if (!idxFile.exists()) return emptyMap()
        return runCatching {
            val arr = JSONArray(idxFile.readText(Charsets.UTF_8))
            val map = linkedMapOf<String, RecycleItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val trashName = obj.optString("trashName")
                if (trashName.isBlank()) continue
                map[trashName] = RecycleItem(
                    trashName = trashName,
                    trashPath = File(rDir, trashName).absolutePath,
                    originalPath = obj.optString("originalPath"),
                    originalName = obj.optString("originalName"),
                    deletedAtMs = obj.optLong("deletedAtMs"),
                    isDirectory = obj.optBoolean("isDirectory"),
                    sizeBytes = obj.optLong("sizeBytes")
                )
            }
            map
        }.getOrDefault(emptyMap())
    }

    private fun saveIndex(rDir: File, items: List<RecycleItem>) {
        runCatching {
            val arr = JSONArray()
            items.forEach { item ->
                arr.put(
                    JSONObject().apply {
                        put("trashName", item.trashName)
                        put("originalPath", item.originalPath)
                        put("originalName", item.originalName)
                        put("deletedAtMs", item.deletedAtMs)
                        put("isDirectory", item.isDirectory)
                        put("sizeBytes", item.sizeBytes)
                    }
                )
            }
            File(rDir, INDEX_FILE_NAME).writeText(arr.toString(2), Charsets.UTF_8)
        }
    }
}
