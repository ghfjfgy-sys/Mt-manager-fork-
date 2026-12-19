package com.example.data

import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2CreateOptions
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.share.DiskShare
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import java.io.File
import java.io.FileOutputStream
import java.net.URLDecoder
import java.util.EnumSet
import java.util.Properties
import java.util.concurrent.TimeUnit

enum class RemoteProtocol { WEBDAV, SFTP, FTP, SMB }

fun RemoteProtocol.defaultPort(): Int = when (this) {
    RemoteProtocol.WEBDAV -> 443
    RemoteProtocol.SFTP -> 22
    RemoteProtocol.FTP -> 21
    RemoteProtocol.SMB -> 445
}

data class RemoteConnectionConfig(
    val protocol: RemoteProtocol,
    val host: String,
    val port: Int = protocol.defaultPort(),
    val path: String = "/",
    val username: String = "",
    val password: String = "",
    val domain: String = ""
)

data class RemoteFileEntry(
    val name: String,
    val fullPath: String,
    val isDirectory: Boolean,
    val sizeBytes: Long
)

/**
 * Real remote storage client supporting:
 * - **WebDAV** via OkHttp (`PROPFIND`, `GET`, `PUT`, `MKCOL`, `DELETE`)
 * - **SFTP** via maintained JSch (`com.github.mwiede:jsch`)
 * - **FTP** via Apache Commons Net (`commons-net`, passive binary mode)
 * - **SMB2/SMB3** via SMBJ (`com.hierynomus:smbj`, path format `/ShareName/subpath`)
 *
 * Credentials are passed in memory per session only and never hardcoded.
 */
object RemoteClient {

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    suspend fun list(config: RemoteConnectionConfig): Result<List<RemoteFileEntry>> = withContext(Dispatchers.IO) {
        when (config.protocol) {
            RemoteProtocol.WEBDAV -> webDavList(config)
            RemoteProtocol.SFTP -> sftpList(config)
            RemoteProtocol.FTP -> ftpList(config)
            RemoteProtocol.SMB -> smbList(config)
        }
    }

    suspend fun download(
        config: RemoteConnectionConfig,
        remotePath: String,
        localDest: File
    ): Result<File> = withContext(Dispatchers.IO) {
        when (config.protocol) {
            RemoteProtocol.WEBDAV -> webDavDownload(config, remotePath, localDest)
            RemoteProtocol.SFTP -> sftpDownload(config, remotePath, localDest)
            RemoteProtocol.FTP -> ftpDownload(config, remotePath, localDest)
            RemoteProtocol.SMB -> smbDownload(config, remotePath, localDest)
        }
    }

    suspend fun upload(
        config: RemoteConnectionConfig,
        localFile: File,
        remoteDir: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        when (config.protocol) {
            RemoteProtocol.WEBDAV -> webDavUpload(config, localFile, remoteDir)
            RemoteProtocol.SFTP -> sftpUpload(config, localFile, remoteDir)
            RemoteProtocol.FTP -> ftpUpload(config, localFile, remoteDir)
            RemoteProtocol.SMB -> smbUpload(config, localFile, remoteDir)
        }
    }

    suspend fun mkdir(config: RemoteConnectionConfig, remoteDir: String): Result<Unit> = withContext(Dispatchers.IO) {
        when (config.protocol) {
            RemoteProtocol.WEBDAV -> webDavMkcol(config, remoteDir)
            RemoteProtocol.SFTP -> sftpMkdir(config, remoteDir)
            RemoteProtocol.FTP -> ftpMkdir(config, remoteDir)
            RemoteProtocol.SMB -> smbMkdir(config, remoteDir)
        }
    }

    suspend fun delete(config: RemoteConnectionConfig, remotePath: String): Result<Unit> = withContext(Dispatchers.IO) {
        when (config.protocol) {
            RemoteProtocol.WEBDAV -> webDavDelete(config, remotePath)
            RemoteProtocol.SFTP -> sftpDelete(config, remotePath)
            RemoteProtocol.FTP -> ftpDelete(config, remotePath)
            RemoteProtocol.SMB -> smbDelete(config, remotePath)
        }
    }

    // --- WebDAV (OkHttp) ---

    private fun buildWebDavUrl(config: RemoteConnectionConfig, path: String): String {
        val rawHost = config.host.trim().trimEnd('/')
        val base = if (rawHost.startsWith("http://") || rawHost.startsWith("https://")) {
            rawHost
        } else {
            val scheme = if (config.port == 80) "http" else "https"
            "$scheme://$rawHost:${config.port}"
        }
        val cleanPath = if (path.startsWith("/")) path else "/$path"
        return "$base$cleanPath"
    }

    private fun Request.Builder.withOptionalBasicAuth(config: RemoteConnectionConfig): Request.Builder {
        if (config.username.isNotEmpty() || config.password.isNotEmpty()) {
            header("Authorization", Credentials.basic(config.username, config.password))
        }
        return this
    }

    private fun webDavList(config: RemoteConnectionConfig): Result<List<RemoteFileEntry>> = runCatching {
        val url = buildWebDavUrl(config, config.path)
        val propBody = """<?xml version="1.0" encoding="utf-8" ?><D:propfind xmlns:D="DAV:"><D:allprop/></D:propfind>"""
            .toRequestBody("application/xml".toMediaTypeOrNull())
        val req = Request.Builder()
            .url(url)
            .method("PROPFIND", propBody)
            .header("Depth", "1")
            .withOptionalBasicAuth(config)
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful && resp.code != 207) {
                throw IllegalStateException("WebDAV HTTP ${resp.code}: ${resp.message}")
            }
            val xml = resp.body?.string().orEmpty()
            parsePropfindXml(xml, config.path)
        }
    }

    private fun parsePropfindXml(xml: String, basePath: String): List<RemoteFileEntry> {
        val responseRegex = Regex("""<(?:\w+:)?response\b[\s\S]*?</(?:\w+:)?response>""", RegexOption.IGNORE_CASE)
        val hrefRegex = Regex("""<(?:\w+:)?href[^>]*>([\s\S]*?)</(?:\w+:)?href>""", RegexOption.IGNORE_CASE)
        val sizeRegex = Regex("""<(?:\w+:)?getcontentlength[^>]*>(\d+)</(?:\w+:)?getcontentlength>""", RegexOption.IGNORE_CASE)
        val colRegex = Regex("""<(?:\w+:)?collection\s*/?>""", RegexOption.IGNORE_CASE)
        val normBase = basePath.trimEnd('/').ifEmpty { "/" }

        val entries = mutableListOf<RemoteFileEntry>()
        for (match in responseRegex.findAll(xml)) {
            val block = match.value
            val rawHref = hrefRegex.find(block)?.groupValues?.get(1)?.trim() ?: continue
            val decodedPath = runCatching { URLDecoder.decode(rawHref, "UTF-8") }.getOrDefault(rawHref)
            val pathOnly = decodedPath.replace(Regex("^https?://[^/]+"), "").trimEnd('/').ifEmpty { "/" }
            if (pathOnly == normBase) continue
            val name = pathOnly.substringAfterLast('/')
            if (name.isEmpty()) continue
            val isDir = colRegex.containsMatchIn(block) || rawHref.endsWith("/")
            val size = sizeRegex.find(block)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
            entries.add(RemoteFileEntry(name, pathOnly, isDir, size))
        }
        return entries.sortedWith(compareByDescending<RemoteFileEntry> { it.isDirectory }.thenBy { it.name.lowercase() })
    }

    private fun webDavDownload(config: RemoteConnectionConfig, remotePath: String, dest: File): Result<File> = runCatching {
        val req = Request.Builder()
            .url(buildWebDavUrl(config, remotePath))
            .get()
            .withOptionalBasicAuth(config)
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("Download HTTP ${resp.code}: ${resp.message}")
            dest.parentFile?.mkdirs()
            resp.body?.byteStream()?.use { input ->
                FileOutputStream(dest).use { out -> input.copyTo(out) }
            } ?: throw IllegalStateException("Empty response body")
        }
        dest
    }

    private fun webDavUpload(config: RemoteConnectionConfig, localFile: File, remoteDir: String): Result<Unit> = runCatching {
        val targetPath = "${remoteDir.trimEnd('/')}/${localFile.name}"
        val req = Request.Builder()
            .url(buildWebDavUrl(config, targetPath))
            .put(localFile.asRequestBody("application/octet-stream".toMediaTypeOrNull()))
            .withOptionalBasicAuth(config)
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("Upload HTTP ${resp.code}: ${resp.message}")
        }
    }

    private fun webDavMkcol(config: RemoteConnectionConfig, remoteDir: String): Result<Unit> = runCatching {
        val req = Request.Builder()
            .url(buildWebDavUrl(config, remoteDir))
            .method("MKCOL", ByteArray(0).toRequestBody(null))
            .withOptionalBasicAuth(config)
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful && resp.code != 201) {
                throw IllegalStateException("MKCOL HTTP ${resp.code}: ${resp.message}")
            }
        }
    }

    private fun webDavDelete(config: RemoteConnectionConfig, remotePath: String): Result<Unit> = runCatching {
        val req = Request.Builder()
            .url(buildWebDavUrl(config, remotePath))
            .delete()
            .withOptionalBasicAuth(config)
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful && resp.code != 204) {
                throw IllegalStateException("DELETE HTTP ${resp.code}: ${resp.message}")
            }
        }
    }

    // --- SFTP (JSch) ---

    private fun <T> withSftp(config: RemoteConnectionConfig, block: (ChannelSftp) -> T): Result<T> = runCatching {
        val jsch = JSch()
        val session: Session = jsch.getSession(config.username, config.host.trim(), config.port)
        session.setPassword(config.password)
        val props = Properties().apply {
            put("StrictHostKeyChecking", "no")
        }
        session.setConfig(props)
        session.connect(15_000)
        val channel = session.openChannel("sftp") as ChannelSftp
        try {
            channel.connect(15_000)
            block(channel)
        } finally {
            runCatching { channel.disconnect() }
            runCatching { session.disconnect() }
        }
    }

    private fun sftpList(config: RemoteConnectionConfig): Result<List<RemoteFileEntry>> = withSftp(config) { ch ->
        val path = config.path.ifEmpty { "." }
        val normalized = if (path == "/") "/" else "${path.trimEnd('/')}/"
        @Suppress("UNCHECKED_CAST")
        val raw = ch.ls(path) as java.util.Vector<ChannelSftp.LsEntry>
        raw.filter { it.filename != "." && it.filename != ".." }
            .map { e ->
                RemoteFileEntry(
                    name = e.filename,
                    fullPath = "$normalized${e.filename}",
                    isDirectory = e.attrs.isDir,
                    sizeBytes = e.attrs.size
                )
            }
            .sortedWith(compareByDescending<RemoteFileEntry> { it.isDirectory }.thenBy { it.name.lowercase() })
    }

    private fun sftpDownload(config: RemoteConnectionConfig, remotePath: String, dest: File): Result<File> =
        withSftp(config) { ch ->
            dest.parentFile?.mkdirs()
            FileOutputStream(dest).use { out -> ch.get(remotePath, out) }
            dest
        }

    private fun sftpUpload(config: RemoteConnectionConfig, localFile: File, remoteDir: String): Result<Unit> =
        withSftp(config) { ch ->
            val target = "${remoteDir.trimEnd('/')}/${localFile.name}"
            localFile.inputStream().use { input -> ch.put(input, target) }
        }

    private fun sftpMkdir(config: RemoteConnectionConfig, remoteDir: String): Result<Unit> =
        withSftp(config) { ch -> ch.mkdir(remoteDir) }

    private fun sftpDelete(config: RemoteConnectionConfig, remotePath: String): Result<Unit> =
        withSftp(config) { ch ->
            val attrs = ch.lstat(remotePath)
            if (attrs.isDir) ch.rmdir(remotePath) else ch.rm(remotePath)
        }

    // --- FTP (Apache Commons Net) ---

    private fun <T> withFtp(config: RemoteConnectionConfig, block: (FTPClient) -> T): Result<T> = runCatching {
        val ftp = FTPClient()
        ftp.connectTimeout = 15_000
        ftp.defaultTimeout = 20_000
        ftp.connect(config.host.trim(), config.port)
        val user = config.username.ifBlank { "anonymous" }
        val pass = if (config.username.isBlank()) "guest@dualdex" else config.password
        if (!ftp.login(user, pass)) {
            throw IllegalStateException("FTP login failed: ${ftp.replyString.trim()}")
        }
        ftp.enterLocalPassiveMode()
        ftp.setFileType(FTP.BINARY_FILE_TYPE)
        try {
            block(ftp)
        } finally {
            runCatching { ftp.logout() }
            runCatching { ftp.disconnect() }
        }
    }

    private fun ftpList(config: RemoteConnectionConfig): Result<List<RemoteFileEntry>> = withFtp(config) { ftp ->
        val dir = config.path.ifBlank { "/" }
        val norm = if (dir == "/") "/" else "${dir.trimEnd('/')}/"
        ftp.listFiles(dir)
            .filter { it != null && it.name != "." && it.name != ".." }
            .map { f ->
                RemoteFileEntry(
                    name = f.name,
                    fullPath = "$norm${f.name}",
                    isDirectory = f.isDirectory,
                    sizeBytes = f.size.coerceAtLeast(0L)
                )
            }
            .sortedWith(compareByDescending<RemoteFileEntry> { it.isDirectory }.thenBy { it.name.lowercase() })
    }

    private fun ftpDownload(config: RemoteConnectionConfig, remotePath: String, dest: File): Result<File> =
        withFtp(config) { ftp ->
            dest.parentFile?.mkdirs()
            FileOutputStream(dest).use { out ->
                if (!ftp.retrieveFile(remotePath, out)) {
                    throw IllegalStateException("FTP download failed: ${ftp.replyString.trim()}")
                }
            }
            dest
        }

    private fun ftpUpload(config: RemoteConnectionConfig, localFile: File, remoteDir: String): Result<Unit> =
        withFtp(config) { ftp ->
            val target = "${remoteDir.trimEnd('/')}/${localFile.name}"
            localFile.inputStream().use { input ->
                if (!ftp.storeFile(target, input)) {
                    throw IllegalStateException("FTP upload failed: ${ftp.replyString.trim()}")
                }
            }
        }

    private fun ftpMkdir(config: RemoteConnectionConfig, remoteDir: String): Result<Unit> =
        withFtp(config) { ftp ->
            if (!ftp.makeDirectory(remoteDir)) {
                throw IllegalStateException("FTP mkdir failed: ${ftp.replyString.trim()}")
            }
        }

    private fun ftpDelete(config: RemoteConnectionConfig, remotePath: String): Result<Unit> =
        withFtp(config) { ftp ->
            if (!ftp.deleteFile(remotePath) && !ftp.removeDirectory(remotePath)) {
                throw IllegalStateException("FTP delete failed: ${ftp.replyString.trim()}")
            }
        }

    // --- SMB2/SMB3 (SMBJ) ---

    private fun splitSmbPath(rawPath: String): Pair<String, String> {
        val cleaned = rawPath.trim().trimStart('/', '\\').replace('/', '\\')
        val share = cleaned.substringBefore('\\')
        val sub = if (cleaned.contains('\\')) cleaned.substringAfter('\\').trimEnd('\\') else ""
        require(share.isNotBlank()) { "SMB path must start with /ShareName (e.g. /Public/docs)" }
        return share to sub
    }

    private fun <T> withSmbShare(
        config: RemoteConnectionConfig,
        rawPath: String,
        block: (DiskShare, String, String) -> T
    ): Result<T> = runCatching {
        val (shareName, subPath) = splitSmbPath(rawPath)
        val client = SMBClient()
        try {
            client.connect(config.host.trim(), config.port).use { conn ->
                val auth = if (config.username.isBlank()) {
                    AuthenticationContext.guest()
                } else {
                    AuthenticationContext(config.username, config.password.toCharArray(), config.domain)
                }
                conn.authenticate(auth).use { session ->
                    (session.connectShare(shareName) as DiskShare).use { share ->
                        block(share, shareName, subPath)
                    }
                }
            }
        } finally {
            runCatching { client.close() }
        }
    }

    private fun smbList(config: RemoteConnectionConfig): Result<List<RemoteFileEntry>> =
        withSmbShare(config, config.path) { share, shareName, subPath ->
            val entries = share.list(subPath)
            val prefix = if (subPath.isEmpty()) "/$shareName/" else "/$shareName/${subPath.replace('\\', '/')}/"
            entries
                .filter { it.fileName != "." && it.fileName != ".." }
                .map { info ->
                    val isDir = (info.fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value) != 0L
                    RemoteFileEntry(
                        name = info.fileName,
                        fullPath = "$prefix${info.fileName}",
                        isDirectory = isDir,
                        sizeBytes = if (isDir) 0L else info.endOfFile.coerceAtLeast(0L)
                    )
                }
                .sortedWith(compareByDescending<RemoteFileEntry> { it.isDirectory }.thenBy { it.name.lowercase() })
        }

    private fun smbDownload(config: RemoteConnectionConfig, remotePath: String, dest: File): Result<File> =
        withSmbShare(config, remotePath) { share, _, subPath ->
            dest.parentFile?.mkdirs()
            share.openFile(
                subPath,
                EnumSet.of(AccessMask.GENERIC_READ),
                null,
                SMB2ShareAccess.ALL,
                SMB2CreateDisposition.FILE_OPEN,
                null
            ).use { f ->
                f.inputStream.use { input ->
                    FileOutputStream(dest).use { out -> input.copyTo(out) }
                }
            }
            dest
        }

    private fun smbUpload(config: RemoteConnectionConfig, localFile: File, remoteDir: String): Result<Unit> =
        withSmbShare(config, "$remoteDir/${localFile.name}") { share, _, subPath ->
            share.openFile(
                subPath,
                EnumSet.of(AccessMask.GENERIC_WRITE),
                EnumSet.of(FileAttributes.FILE_ATTRIBUTE_NORMAL),
                SMB2ShareAccess.ALL,
                SMB2CreateDisposition.FILE_OVERWRITE_IF,
                EnumSet.of(SMB2CreateOptions.FILE_NON_DIRECTORY_FILE)
            ).use { f ->
                f.outputStream.use { out ->
                    localFile.inputStream().use { input -> input.copyTo(out) }
                }
            }
        }

    private fun smbMkdir(config: RemoteConnectionConfig, remoteDir: String): Result<Unit> =
        withSmbShare(config, remoteDir) { share, _, subPath ->
            if (subPath.isNotEmpty()) share.mkdir(subPath)
        }

    private fun smbDelete(config: RemoteConnectionConfig, remotePath: String): Result<Unit> =
        withSmbShare(config, remotePath) { share, _, subPath ->
            if (share.folderExists(subPath)) share.rmdir(subPath, true) else share.rm(subPath)
        }
}
