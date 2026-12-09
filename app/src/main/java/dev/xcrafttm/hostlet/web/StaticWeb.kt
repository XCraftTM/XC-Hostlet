package dev.xcrafttm.hostlet.web

import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import kotlin.concurrent.thread

/**
 * Serves a folder of web files to this phone only (127.0.0.1). It is what shows a server's world
 * map while the server is stopped: BlueMap's page and the tiles it rendered are plain files.
 * Files stored as `name.gz` are sent as `name` with gzip encoding, the way BlueMap expects.
 */
class StaticWeb(private val root: File) : AutoCloseable {
    // 127.0.0.1 by number: Android's "loopback address" is the IPv6 one (::1), where the page's
    // address would be refused.
    private val socket = ServerSocket(0, 50, InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)))
    val port: Int get() = socket.localPort

    init {
        thread(isDaemon = true, name = "static-web") {
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                thread(isDaemon = true) { runCatching { client.use(::handle) } }
            }
        }
    }

    private fun handle(client: Socket) {
        client.soTimeout = 15_000
        val input = client.getInputStream().bufferedReader(Charsets.ISO_8859_1)
        val out = client.getOutputStream()
        // One connection serves many requests: the map asks for thousands of tiles.
        while (true) {
            val request = input.readLine() ?: return
            while (true) { val line = input.readLine() ?: return; if (line.isEmpty()) break }
            val parts = request.split(' ')
            if (parts.size < 2 || (parts[0] != "GET" && parts[0] != "HEAD")) { head(out, 405, "text/plain", 0); return }
            val path = URLDecoder.decode(parts[1].substringBefore('?').substringBefore('#'), "UTF-8").trimStart('/').ifEmpty { "index.html" }
            val base = root.canonicalFile
            val plain = File(base, path).canonicalFile
            if (plain != base && !plain.path.startsWith(base.path + File.separator)) { head(out, 403, "text/plain", 0); continue }
            val packed = File(plain.path + ".gz")
            val file = when { plain.isFile -> plain; packed.isFile -> packed; else -> null }
            // A tile that was never rendered is simply not there; "no content" keeps the page quiet.
            if (file == null) { head(out, if (path.startsWith("maps/")) 204 else 404, "text/plain", 0); continue }
            head(out, 200, type(plain.name), file.length(), if (file === packed) "Content-Encoding: gzip\r\n" else "")
            if (parts[0] == "GET") file.inputStream().use { it.copyTo(out, 64 * 1024) }
            out.flush()
        }
    }

    private fun head(out: java.io.OutputStream, status: Int, type: String, length: Long, extra: String = "") {
        out.write("HTTP/1.1 $status OK\r\nContent-Type: $type\r\nContent-Length: $length\r\nCache-Control: no-cache\r\n${extra}Connection: keep-alive\r\n\r\n".toByteArray(Charsets.ISO_8859_1))
        out.flush()
    }

    private fun type(name: String) = when (name.substringAfterLast('.').lowercase()) {
        "html" -> "text/html; charset=utf-8"; "js" -> "text/javascript"; "css" -> "text/css"; "json" -> "application/json"
        "png" -> "image/png"; "jpg", "jpeg" -> "image/jpeg"; "svg" -> "image/svg+xml"; "ttf" -> "font/ttf"; "woff2" -> "font/woff2"
        else -> "application/octet-stream"
    }

    override fun close() { runCatching { socket.close() } }
}
