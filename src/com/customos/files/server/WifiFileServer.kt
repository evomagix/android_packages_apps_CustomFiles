/*
 * SPDX-FileCopyrightText: 2026 CustomOS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.customos.files.server

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.IBinder
import android.webkit.MimeTypeMap
import com.customos.files.CustomFilesActivity
import com.customos.files.R
import com.customos.files.data.FileEngine
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class SharedPayload(
    val name: String,
    val uri: Uri? = null,
    val file: File? = null,
    val textContent: ByteArray? = null,
    val mimeType: String = "application/octet-stream",
    val sizeBytes: Long = -1L,
)

data class WifiServerState(
    val running: Boolean = false,
    val url: String = "",
    val rootPath: String = Environment.getExternalStorageDirectory().absolutePath,
    val pin: String = "",
    val port: Int = 8080,
    val shareUrl: String = "",
    val sharedFileName: String = "",
    val shareOnly: Boolean = false,
)

/**
 * Lightweight local Wi-Fi HTTP file server (browse, download, upload from PC browser,
 * plus instant `/share/<name>` single-file sharing with QR code).
 */
class WifiFileServerService : Service() {

    private val executor = Executors.newCachedThreadPool()
    private var serverSocket: ServerSocket? = null
    @Volatile private var running = false
    private var rootDir: File = Environment.getExternalStorageDirectory()
    private var sessionPin: String = ""
    private var port: Int = 8080
    @Volatile private var sharedPayload: SharedPayload? = null
    @Volatile private var shareStartedServer = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                sharedPayload = null
                shareStartedServer = false
                stopServer()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_STOP_SHARE -> {
                clearShareOnly()
                return if (running) START_STICKY else START_NOT_STICKY
            }
            ACTION_SHARE_FILE -> {
                configureSharedPayload(intent)
                if (!running) {
                    shareStartedServer = true
                    sessionPin = ""
                    port = intent.getIntExtra(EXTRA_PORT, 8080)
                    startServer(shareOnly = true)
                } else {
                    refreshShareStateAndNotification()
                }
                return START_STICKY
            }
        }
        val path = intent?.getStringExtra(EXTRA_ROOT_PATH)
        if (!path.isNullOrBlank()) {
            val f = File(path)
            if (f.exists() && f.isDirectory) rootDir = f
        }
        sessionPin = intent?.getStringExtra(EXTRA_PIN).orEmpty()
        port = intent?.getIntExtra(EXTRA_PORT, 8080) ?: 8080
        shareStartedServer = false
        if (running) {
            refreshShareStateAndNotification()
        } else {
            startServer(shareOnly = false)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        clearShareCache()
        sharedPayload = null
        stopServer()
        executor.shutdownNow()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun configureSharedPayload(intent: Intent) {
        val rawName = intent.getStringExtra(EXTRA_SHARE_NAME).orEmpty().trim()
        val mime = intent.getStringExtra(EXTRA_SHARE_MIME).orEmpty().ifBlank { "application/octet-stream" }
        val sizeExtra = intent.getLongExtra(EXTRA_SHARE_SIZE, -1L)
        val uri = intent.getParcelableExtra(EXTRA_SHARE_URI, Uri::class.java) ?: intent.data
        val filePath = intent.getStringExtra(EXTRA_SHARE_FILE_PATH)
        val textExtra = intent.getStringExtra(EXTRA_SHARE_TEXT)

        val safeName = sanitizeShareFileName(rawName, mime, textExtra != null && uri == null && filePath == null)
        when {
            !filePath.isNullOrBlank() -> {
                val f = File(filePath)
                if (f.exists() && f.isFile) {
                    sharedPayload = SharedPayload(
                        name = safeName,
                        file = f,
                        mimeType = FileEngine.getMimeType(f).let { if (it == "*/*") mime else it },
                        sizeBytes = f.length()
                    )
                }
            }
            uri != null -> {
                sharedPayload = SharedPayload(
                    name = safeName,
                    uri = uri,
                    mimeType = contentResolver.getType(uri) ?: mime,
                    sizeBytes = sizeExtra
                )
            }
            !textExtra.isNullOrEmpty() -> {
                val bytes = textExtra.toByteArray(Charsets.UTF_8)
                sharedPayload = SharedPayload(
                    name = safeName,
                    textContent = bytes,
                    mimeType = "text/plain; charset=utf-8",
                    sizeBytes = bytes.size.toLong()
                )
            }
        }
    }

    private fun sanitizeShareFileName(rawName: String, mime: String, isText: Boolean): String {
        val cleaned = File(rawName).name
            .replace(Regex("""[\r\n\t/\\:*?"<>|]"""), "_")
            .trim()
        if (cleaned.isNotEmpty()) return cleaned
        if (isText) return "shared_text.txt"
        val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
        return if (!ext.isNullOrBlank()) "shared_file.$ext" else "shared_file"
    }

    private fun buildShareUrl(baseUrl: String, payload: SharedPayload?): String {
        if (baseUrl.isBlank() || payload == null) return ""
        val encName = URLEncoder.encode(payload.name, "UTF-8").replace("+", "%20")
        return "$baseUrl/share/$encName"
    }

    private fun refreshShareStateAndNotification() {
        val cur = _state.value
        if (!running) return
        val baseUrl = cur.url.ifBlank {
            val ip = detectWifiIpv4() ?: "127.0.0.1"
            "http://$ip:$port"
        }
        val payload = sharedPayload
        val shareUrl = buildShareUrl(baseUrl, payload)
        _state.value = cur.copy(
            running = true,
            url = baseUrl,
            rootPath = rootDir.absolutePath,
            pin = sessionPin,
            port = port,
            shareUrl = shareUrl,
            sharedFileName = payload?.name.orEmpty(),
            shareOnly = shareStartedServer,
        )
        val notifTarget = shareUrl.ifBlank { baseUrl }
        getSystemService(NotificationManager::class.java)?.notify(NOTIF_ID, buildNotification(notifTarget))
    }

    private fun clearShareOnly() {
        clearShareCache()
        sharedPayload = null
        if (shareStartedServer) {
            shareStartedServer = false
            stopServer()
            stopSelf()
        } else if (running) {
            _state.value = _state.value.copy(shareUrl = "", sharedFileName = "", shareOnly = false)
            getSystemService(NotificationManager::class.java)
                ?.notify(NOTIF_ID, buildNotification(_state.value.url))
        } else {
            _state.value = _state.value.copy(shareUrl = "", sharedFileName = "", shareOnly = false)
        }
    }

    private fun startServer(shareOnly: Boolean = false) {
        if (running) {
            refreshShareStateAndNotification()
            return
        }
        val ip = detectWifiIpv4() ?: "127.0.0.1"
        val baseUrl = "http://$ip:$port"
        val payload = sharedPayload
        val shareUrl = buildShareUrl(baseUrl, payload)
        val notifText = if (shareOnly && shareUrl.isNotBlank()) shareUrl else baseUrl

        startForeground(NOTIF_ID, buildNotification(notifText))
        running = true

        executor.execute {
            val boundSocket = openServerSocket(port)
            if (boundSocket == null) {
                stopServer()
                stopSelf()
                return@execute
            }
            serverSocket = boundSocket
            val actualPort = boundSocket.localPort
            port = actualPort
            val actualBaseUrl = "http://$ip:$actualPort"
            val actualPayload = sharedPayload
            val actualShareUrl = buildShareUrl(actualBaseUrl, actualPayload)
            _state.value = WifiServerState(
                running = true,
                url = actualBaseUrl,
                rootPath = rootDir.absolutePath,
                pin = sessionPin,
                port = actualPort,
                shareUrl = actualShareUrl,
                sharedFileName = actualPayload?.name.orEmpty(),
                shareOnly = shareStartedServer,
            )
            if (actualPort != 8080 || actualShareUrl.isNotBlank()) {
                val updatedText = if (shareOnly && actualShareUrl.isNotBlank()) actualShareUrl else actualBaseUrl
                getSystemService(NotificationManager::class.java)
                    ?.notify(NOTIF_ID, buildNotification(updatedText))
            }

            runCatching {
                while (running && !boundSocket.isClosed) {
                    val client = boundSocket.accept()
                    executor.execute { handleClient(client) }
                }
            }.onFailure {
                if (running) stopServer()
            }
        }
    }

    private fun openServerSocket(preferredPort: Int): ServerSocket? {
        runCatching { return ServerSocket(preferredPort) }
        return runCatching { ServerSocket(0) }.getOrNull()
    }

    private fun stopServer() {
        running = false
        clearShareCache()
        runCatching { serverSocket?.close() }
        serverSocket = null
        _state.value = _state.value.copy(
            running = false,
            url = "",
            shareUrl = "",
            sharedFileName = "",
            shareOnly = false
        )
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    private fun clearShareCache() {
        runCatching { File(cacheDir, "wifi_share").deleteRecursively() }
    }

    private fun buildNotification(url: String): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm?.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                getString(R.string.wifi_server_channel_name),
                NotificationManager.IMPORTANCE_LOW
            )
        )
        val openPi = PendingIntent.getActivity(
            this, 1,
            Intent(this, CustomFilesActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopPi = PendingIntent.getService(
            this, 2,
            Intent(this, WifiFileServerService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getString(R.string.wifi_server_running))
            .setContentText(url)
            .setContentIntent(openPi)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, getString(R.string.wifi_server_stop), stopPi).build())
            .build()
    }

    private fun handleClient(socket: Socket) {
        socket.soTimeout = 30_000
        socket.use { s ->
            val input = BufferedInputStream(s.getInputStream())
            val output = BufferedOutputStream(s.getOutputStream())

            val requestLine = readLineCrLf(input) ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0]
            val rawTarget = parts[1]

            val headers = HashMap<String, String>()
            while (true) {
                val line = readLineCrLf(input) ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    headers[line.substring(0, colon).trim().lowercase()] =
                        line.substring(colon + 1).trim()
                }
            }

            val qIdx = rawTarget.indexOf('?')
            val rawPath = if (qIdx >= 0) rawTarget.substring(0, qIdx) else rawTarget
            val query = if (qIdx >= 0) rawTarget.substring(qIdx + 1) else ""
            val decodedPath = URLDecoder.decode(rawPath, "UTF-8")

            // Direct single-file QR share route (/share/<name>), bypasses full directory browsing & PIN
            val activeShare = sharedPayload
            if (activeShare != null && (decodedPath == "/share/${activeShare.name}" || decodedPath == "/share")) {
                if (method != "GET" && method != "HEAD") {
                    sendText(output, 405, "Method Not Allowed")
                    return
                }
                s.soTimeout = 120_000
                sendSharedPayload(output, activeShare, headOnly = method == "HEAD")
                return
            }

            if (shareStartedServer) {
                sendText(output, 404, "Not Found")
                return
            }

            // Optional PIN gate via cookie or query
            if (sessionPin.isNotEmpty()) {
                val cookie = headers["cookie"].orEmpty()
                val authed = cookie.contains("cf_pin=$sessionPin")
                if (rawPath == "/login" && method == "POST") {
                    val len = headers["content-length"]?.toIntOrNull() ?: 0
                    val body = if (len in 1..1024) String(readExact(input, len), Charsets.UTF_8) else ""
                    if (body.contains("pin=$sessionPin")) {
                        sendRedirect(output, "/", "Set-Cookie: cf_pin=$sessionPin; Path=/; HttpOnly\r\n")
                    } else {
                        sendHtml(output, loginHtml(true))
                    }
                    return
                }
                if (!authed) {
                    sendHtml(output, loginHtml(false))
                    return
                }
            }

            val relPath = decodedPath.removePrefix("/")
            val target = resolveSafeFile(relPath)
            if (target == null) {
                sendText(output, 403, "Forbidden")
                return
            }

            if (method == "POST" && query.contains("upload=1") && target.isDirectory) {
                s.soTimeout = 120_000
                val ct = headers["content-type"].orEmpty()
                val len = headers["content-length"]?.toLongOrNull() ?: 0L
                val saved = handleMultipartUpload(input, ct, len, target)
                val back = "/" + relPath.split("/").filter { it.isNotEmpty() }
                    .joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
                if (saved) sendRedirect(output, back, "")
                else sendText(output, 400, "Upload failed")
                return
            }

            if (!target.exists()) {
                sendText(output, 404, "Not Found")
                return
            }

            if (target.isDirectory) {
                sendHtml(output, directoryHtml(target, relPath))
            } else {
                sendFile(output, target)
            }
        }
    }

    private fun resolveSafeFile(relPath: String): File? {
        val baseCanonical = rootDir.canonicalPath
        val candidate = if (relPath.isEmpty()) rootDir else File(rootDir, relPath)
        val candCanonical = candidate.canonicalPath
        if (candCanonical != baseCanonical && !candCanonical.startsWith(baseCanonical + File.separator)) {
            return null
        }
        return candidate
    }

    private class LimitedInputStream(
        private val delegate: InputStream,
        private var remaining: Long,
    ) : InputStream() {
        override fun read(): Int {
            if (remaining <= 0L) return -1
            val b = delegate.read()
            if (b >= 0) remaining--
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (remaining <= 0L) return -1
            val toRead = minOf(len.toLong(), remaining).toInt()
            val n = delegate.read(b, off, toRead)
            if (n > 0) remaining -= n
            return n
        }

        fun drain() {
            val skipBuf = ByteArray(8192)
            while (remaining > 0L) {
                val n = read(skipBuf, 0, skipBuf.size)
                if (n <= 0) break
            }
        }
    }

    private fun handleMultipartUpload(
        input: InputStream,
        contentType: String,
        contentLength: Long,
        targetDir: File,
    ): Boolean {
        val bIdx = contentType.indexOf("boundary=")
        if (bIdx < 0 || contentLength <= 0L) return false
        val rawBoundary = contentType.substring(bIdx + 9)
            .substringBefore(';')
            .trim()
            .trim('"')
        if (rawBoundary.isEmpty()) return false
        val boundary = "--$rawBoundary"
        val limited = LimitedInputStream(input, contentLength)

        // Advance to the opening boundary line
        var line: String?
        var foundStart = false
        while (true) {
            line = readLineCrLf(limited) ?: break
            if (line.startsWith(boundary)) {
                foundStart = true
                break
            }
        }
        if (!foundStart) return false

        // Parse part headers until blank line
        var fileName: String? = null
        val fnRegex = Regex("""filename="([^"]+)"""")
        while (true) {
            line = readLineCrLf(limited) ?: return false
            if (line.isEmpty()) break
            if (fileName == null) {
                fnRegex.find(line)?.let { match ->
                    fileName = File(match.groupValues[1]).name.ifBlank { "upload.bin" }
                }
            }
        }
        val finalName = fileName ?: return false

        // Stream file payload directly to disk in 64 KB chunks while scanning for "\r\n--boundary"
        val delim = "\r\n$boundary".toByteArray(Charsets.ISO_8859_1)
        val outFile = FileEngine.uniqueTarget(targetDir, finalName)
        var foundEnd = false

        val ok = runCatching {
            BufferedOutputStream(FileOutputStream(outFile), 65536).use { fos ->
                val buf = ByteArray(65536 + delim.size)
                var carry = 0
                while (true) {
                    val n = limited.read(buf, carry, buf.size - carry)
                    if (n <= 0) break
                    val total = carry + n
                    val idx = indexOfBytes(buf, delim, 0, total)
                    if (idx >= 0) {
                        if (idx > 0) fos.write(buf, 0, idx)
                        foundEnd = true
                        break
                    }
                    val safeToWrite = (total - delim.size).coerceAtLeast(0)
                    if (safeToWrite > 0) {
                        fos.write(buf, 0, safeToWrite)
                        carry = total - safeToWrite
                        System.arraycopy(buf, safeToWrite, buf, 0, carry)
                    } else {
                        carry = total
                    }
                }
                fos.flush()
            }
            if (foundEnd) {
                limited.drain()
            }
            foundEnd
        }.getOrDefault(false)

        if (!ok) {
            outFile.delete()
        }
        return ok
    }

    private fun indexOfBytes(
        haystack: ByteArray,
        needle: ByteArray,
        from: Int,
        limit: Int = haystack.size,
    ): Int {
        val maxStart = limit - needle.size
        if (maxStart < from) return -1
        outer@ for (i in from..maxStart) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }

    private fun readLineCrLf(input: InputStream, maxLen: Int = 8192): String? {
        val baos = ByteArrayOutputStream()
        var prev = -1
        while (baos.size() < maxLen) {
            val b = input.read()
            if (b == -1) return if (baos.size() == 0) null else baos.toString("UTF-8")
            if (b == '\n'.code) {
                val bytes = baos.toByteArray()
                val len = if (prev == '\r'.code && bytes.isNotEmpty()) bytes.size - 1 else bytes.size
                return String(bytes, 0, len, Charsets.UTF_8)
            }
            baos.write(b)
            prev = b
        }
        return baos.toString("UTF-8")
    }

    private fun readExact(input: InputStream, len: Int): ByteArray {
        val buf = ByteArray(len)
        var off = 0
        while (off < len) {
            val n = input.read(buf, off, len - off)
            if (n <= 0) break
            off += n
        }
        return if (off == len) buf else buf.copyOf(off)
    }

    private fun sendFile(out: OutputStream, file: File) {
        val mime = FileEngine.getMimeType(file)
        val safeName = file.name.replace("\"", "_")
        val header = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("Content-Type: $mime\r\n")
            append("Content-Length: ${file.length()}\r\n")
            append("Content-Disposition: attachment; filename=\"$safeName\"\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(header.toByteArray(Charsets.UTF_8))
        FileInputStream(file).use { fis ->
            val buf = ByteArray(65536)
            while (true) {
                val n = fis.read(buf)
                if (n <= 0) break
                out.write(buf, 0, n)
            }
        }
        out.flush()
    }

    private fun sendSharedPayload(out: OutputStream, payload: SharedPayload, headOnly: Boolean) {
        val safeName = payload.name.replace("\"", "_")
        val mime = payload.mimeType.ifBlank { "application/octet-stream" }

        when {
            payload.file != null -> {
                val f = payload.file
                if (!f.exists() || !f.isFile) {
                    sendText(out, 404, "Not Found")
                    return
                }
                val header = buildString {
                    append("HTTP/1.1 200 OK\r\n")
                    append("Content-Type: $mime\r\n")
                    append("Content-Length: ${f.length()}\r\n")
                    append("Content-Disposition: attachment; filename=\"$safeName\"\r\n")
                    append("Connection: close\r\n\r\n")
                }
                out.write(header.toByteArray(Charsets.UTF_8))
                if (!headOnly) {
                    FileInputStream(f).use { fis ->
                        val buf = ByteArray(65536)
                        while (true) {
                            val n = fis.read(buf)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                        }
                    }
                }
                out.flush()
            }
            payload.uri != null -> {
                val knownLength = resolveUriLength(payload.uri, payload.sizeBytes)
                val stream = runCatching { contentResolver.openInputStream(payload.uri) }.getOrNull()
                if (stream == null) {
                    sendText(out, 404, "Not Found")
                    return
                }
                stream.use { input ->
                    val header = buildString {
                        append("HTTP/1.1 200 OK\r\n")
                        append("Content-Type: $mime\r\n")
                        if (knownLength >= 0L) {
                            append("Content-Length: $knownLength\r\n")
                        }
                        append("Content-Disposition: attachment; filename=\"$safeName\"\r\n")
                        append("Connection: close\r\n\r\n")
                    }
                    out.write(header.toByteArray(Charsets.UTF_8))
                    if (!headOnly) {
                        val buf = ByteArray(65536)
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                        }
                    }
                    out.flush()
                }
            }
            payload.textContent != null -> {
                val bytes = payload.textContent
                val header = buildString {
                    append("HTTP/1.1 200 OK\r\n")
                    append("Content-Type: $mime\r\n")
                    append("Content-Length: ${bytes.size}\r\n")
                    append("Content-Disposition: inline; filename=\"$safeName\"\r\n")
                    append("Connection: close\r\n\r\n")
                }
                out.write(header.toByteArray(Charsets.UTF_8))
                if (!headOnly) {
                    out.write(bytes)
                }
                out.flush()
            }
            else -> sendText(out, 404, "Not Found")
        }
    }

    private fun resolveUriLength(uri: Uri, hint: Long): Long {
        if (hint >= 0L) return hint
        return runCatching {
            contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                afd.length
            } ?: -1L
        }.getOrDefault(-1L)
    }

    private fun sendHtml(out: OutputStream, html: String) {
        val bytes = html.toByteArray(Charsets.UTF_8)
        val header = "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        out.write(header.toByteArray(Charsets.UTF_8))
        out.write(bytes)
        out.flush()
    }

    private fun sendRedirect(out: OutputStream, location: String, extraHeader: String) {
        val header = "HTTP/1.1 302 Found\r\nLocation: $location\r\n${extraHeader}Content-Length: 0\r\nConnection: close\r\n\r\n"
        out.write(header.toByteArray(Charsets.UTF_8))
        out.flush()
    }

    private fun sendText(out: OutputStream, code: Int, msg: String) {
        val bytes = msg.toByteArray(Charsets.UTF_8)
        val header = "HTTP/1.1 $code $msg\r\nContent-Type: text/plain\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        out.write(header.toByteArray(Charsets.UTF_8))
        out.write(bytes)
        out.flush()
    }

    private fun loginHtml(wrong: Boolean): String = """
        <!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
        <title>CustomFiles Wi-Fi</title>
        <style>body{font-family:system-ui;background:#0e1116;color:#f0f4f8;display:flex;justify-content:center;align-items:center;height:100vh;margin:0}
        form{background:#181d26;padding:28px;border-radius:18px;width:300px;text-align:center}
        input{width:100%;padding:12px;border-radius:10px;border:1px solid #334;background:#0e1116;color:#fff;font-size:18px;text-align:center;box-sizing:border-box}
        button{margin-top:14px;width:100%;padding:12px;border:0;border-radius:10px;background:#40c4ff;color:#002;font-weight:700;cursor:pointer}</style>
        </head><body><form method="POST" action="/login"><h2>CustomFiles Wi-Fi</h2>
        ${if (wrong) "<p style='color:#ff6b6b'>PIN incorrecto</p>" else ""}
        <input name="pin" type="password" inputmode="numeric" placeholder="PIN" autofocus required />
        <button type="submit">Entrar</button></form></body></html>
    """.trimIndent()

    private fun directoryHtml(dir: File, relPath: String): String {
        val items = (dir.listFiles() ?: emptyArray())
            .filter { !it.name.startsWith(".") }
            .sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })

        val encRel = relPath.split("/").filter { it.isNotEmpty() }
            .joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
        val uploadAction = "/$encRel?upload=1"
        val parentUrl = if (relPath.isEmpty()) null else {
            val idx = relPath.lastIndexOf('/')
            val p = if (idx > 0) relPath.substring(0, idx) else ""
            "/" + p.split("/").filter { it.isNotEmpty() }
                .joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
        }

        val rows = buildString {
            if (parentUrl != null) {
                append("<tr><td><a href='$parentUrl'>⬆️ ..</a></td><td>—</td></tr>")
            }
            for (f in items) {
                val childRel = if (relPath.isEmpty()) f.name else "$relPath/${f.name}"
                val href = "/" + childRel.split("/").filter { it.isNotEmpty() }
                    .joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
                val icon = if (f.isDirectory) "📁" else "📄"
                val size = if (f.isDirectory) "Carpeta" else FileEngine.formatSize(f.length())
                val escName = f.name.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                append("<tr><td><a href='$href'>$icon $escName</a></td><td>$size</td></tr>")
            }
        }

        return """
            <!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
            <title>CustomFiles — /${relPath}</title>
            <style>body{font-family:system-ui;background:#0e1116;color:#eef2f6;margin:0;padding:20px;max-width:960px;margin:auto}
            h2{margin:0 0 12px}form{background:#181d26;padding:14px;border-radius:14px;margin-bottom:16px;display:flex;gap:10px;flex-wrap:wrap;align-items:center}
            button{padding:9px 16px;border:0;border-radius:10px;background:#40c4ff;color:#002;font-weight:700;cursor:pointer}
            table{width:100%;border-collapse:collapse;background:#161b22;border-radius:14px;overflow:hidden}
            td{padding:11px 14px;border-bottom:1px solid #242b35}a{color:#7dd3fc;text-decoration:none}a:hover{text-decoration:underline}</style>
            </head><body><h2>📂 CustomFiles — /${relPath}</h2>
            <form method="POST" action="$uploadAction" enctype="multipart/form-data">
            <input type="file" name="file" required />
            <button type="submit">Subir archivo aquí</button></form>
            <table>$rows</table></body></html>
        """.trimIndent()
    }

    companion object {
        const val ACTION_START = "com.customos.files.action.START_WIFI_SERVER"
        const val ACTION_STOP = "com.customos.files.action.STOP_WIFI_SERVER"
        const val ACTION_SHARE_FILE = "com.customos.files.action.SHARE_WIFI_FILE"
        const val ACTION_STOP_SHARE = "com.customos.files.action.STOP_SHARE_WIFI_FILE"
        const val EXTRA_ROOT_PATH = "root_path"
        const val EXTRA_PIN = "pin"
        const val EXTRA_PORT = "port"
        const val EXTRA_SHARE_URI = "share_uri"
        const val EXTRA_SHARE_FILE_PATH = "share_file_path"
        const val EXTRA_SHARE_TEXT = "share_text"
        const val EXTRA_SHARE_NAME = "share_name"
        const val EXTRA_SHARE_MIME = "share_mime"
        const val EXTRA_SHARE_SIZE = "share_size"

        private const val CHANNEL_ID = "customfiles_wifi_server"
        private const val NOTIF_ID = 4410

        private val _state = MutableStateFlow(WifiServerState())
        val state: StateFlow<WifiServerState> = _state

        fun detectWifiIpv4(): String? = runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return null
            while (ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        return addr.hostAddress
                    }
                }
            }
            null
        }.getOrNull()

        fun start(context: Context, rootPath: String, pin: String, port: Int = 8080) {
            val intent = Intent(context, WifiFileServerService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_ROOT_PATH, rootPath)
                putExtra(EXTRA_PIN, pin)
                putExtra(EXTRA_PORT, port)
            }
            context.startForegroundService(intent)
        }

        fun startFileShare(
            context: Context,
            name: String,
            mimeType: String,
            uri: Uri? = null,
            filePath: String? = null,
            textContent: String? = null,
            sizeBytes: Long = -1L,
            port: Int = 8080,
        ) {
            val intent = Intent(context, WifiFileServerService::class.java).apply {
                action = ACTION_SHARE_FILE
                putExtra(EXTRA_SHARE_NAME, name)
                putExtra(EXTRA_SHARE_MIME, mimeType)
                putExtra(EXTRA_SHARE_SIZE, sizeBytes)
                putExtra(EXTRA_PORT, port)
                if (uri != null) {
                    data = uri
                    putExtra(EXTRA_SHARE_URI, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                if (!filePath.isNullOrBlank()) {
                    putExtra(EXTRA_SHARE_FILE_PATH, filePath)
                }
                if (!textContent.isNullOrEmpty()) {
                    putExtra(EXTRA_SHARE_TEXT, textContent)
                }
            }
            context.startForegroundService(intent)
        }

        fun stopFileShare(context: Context) {
            context.startService(
                Intent(context, WifiFileServerService::class.java).setAction(ACTION_STOP_SHARE)
            )
        }

        fun stop(context: Context) {
            context.startService(
                Intent(context, WifiFileServerService::class.java).setAction(ACTION_STOP)
            )
        }
    }
}
