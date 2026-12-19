package com.example.data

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
import java.io.File
import java.io.FileOutputStream
import java.net.URLDecoder
import java.util.Properties
import java.util.concurrent.TimeUnit

enum class RemoteProtocol { WEBDAV, SFTP }

data class RemoteConnectionConfig(
    val protocol: RemoteProtocol,
    val host: String,
    val port: Int = if (protocol == RemoteProtocol.SFTP) 22 else 443,
    val path: String = "/",
    val username: String = "",
    val password: String = ""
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
        }
    }

    suspend fun mkdir(config: RemoteConnectionConfig, remoteDir: String): Result<Unit> = withContext(Dispatchers.IO) {
        when (config.protocol) {
            RemoteProtocol.WEBDAV -> webDavMkcol(config, remoteDir)
            RemoteProtocol.SFTP -> sftpMkdir(config, remoteDir)
        }
    }

    suspend fun delete(config: RemoteConnectionConfig, remotePath: String): Result<Unit> = withContext(Dispatchers.IO) {
        when (config.protocol) {
            RemoteProtocol.WEBDAV -> webDavDelete(config, remotePath)
            RemoteProtocol.SFTP -> sftpDelete(config, remotePath)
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
            // Note: StrictHostKeyChecking=no keeps first-time SFTP connection ergonomic on mobile tools.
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
}
