package dev.xcrafttm.hostlet.web

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.xcrafttm.hostlet.data.InstallState
import dev.xcrafttm.hostlet.data.ServerDao
import dev.xcrafttm.hostlet.servers.Automation
import dev.xcrafttm.hostlet.servers.ServerManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.concurrent.thread

data class DashboardState(val enabled: Boolean = false, val port: Int = 0, val code: String = "", val addresses: List<String> = emptyList())

/**
 * A small web page for the local network: console, start/stop and file upload from a computer's
 * browser. Off by default. Whoever opens it needs the code the app shows; five wrong tries make
 * a new one. Plain HTTP, so it is meant for the home network only. It answers while the app is
 * open or a server runs.
 */
@Singleton
class Dashboard @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: ServerDao,
    private val manager: ServerManager,
    private val automation: Automation,
) {
    private val prefs = context.getSharedPreferences("dashboard", Context.MODE_PRIVATE)
    private val random = SecureRandom()
    /** Issued session tokens mapped to their expiration timestamp (epoch ms). */
    private val tokens = ConcurrentHashMap<String, Long>()
    private var socket: ServerSocket? = null
    private var pool: ExecutorService? = null
    private var failures = 0

    private val _state = MutableStateFlow(DashboardState())
    val state: StateFlow<DashboardState> = _state

    /** Called when the app starts: brings the dashboard back up when it was left on. */
    fun restore() { if (prefs.getBoolean("enabled", false)) setEnabled(true) }

    @Synchronized
    fun setEnabled(on: Boolean) {
        prefs.edit().putBoolean("enabled", on).apply()
        socket?.let { runCatching { it.close() } }
        socket = null
        pool?.shutdownNow()
        pool = null
        tokens.clear()
        if (!on) { _state.value = DashboardState(); return }
        val server = (PORT until PORT + 10).firstNotNullOfOrNull { p -> runCatching { ServerSocket(p) }.getOrNull() }
        if (server == null) { _state.value = DashboardState(); return }
        val workers = Executors.newFixedThreadPool(MAX_CONNECTIONS) { r ->
            Thread(r, "dashboard-worker").apply { isDaemon = true }
        }
        socket = server
        pool = workers
        failures = 0
        _state.value = DashboardState(true, server.localPort, newCode(), addresses())
        thread(isDaemon = true, name = "dashboard") {
            try {
                while (true) {
                    val client = server.accept()
                    try {
                        workers.execute { runCatching { client.use(::handle) } }
                    } catch (_: RejectedExecutionException) {
                        runCatching { client.close() }
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    fun refreshAddresses() { if (_state.value.enabled) _state.value = _state.value.copy(addresses = addresses()) }

    private fun newCode() = "%06d".format(random.nextInt(1_000_000))

    private fun addresses(): List<String> = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && !it.name.startsWith("rmnet") && !it.name.startsWith("dummy") }
            .flatMap { it.inetAddresses.toList() }.filterIsInstance<Inet4Address>().mapNotNull { it.hostAddress }
    }.getOrDefault(emptyList())

    // --------------------------------------------------------------------------------- HTTP

    private class Request(val method: String, val path: String, val query: Map<String, String>, val headers: Map<String, String>, val body: InputStream, val length: Long)

    private fun handle(client: Socket) {
        client.soTimeout = 30_000
        val input = BufferedInputStream(client.getInputStream())
        val out = client.getOutputStream()
        val first = readLine(input) ?: return
        val parts = first.split(' ')
        if (parts.size < 2) return
        val headers = HashMap<String, String>()
        while (true) {
            val line = readLine(input) ?: return
            if (line.isEmpty()) break
            val i = line.indexOf(':')
            if (i > 0) headers[line.substring(0, i).trim().lowercase()] = line.substring(i + 1).trim()
        }
        val target = parts[1]
        val path = target.substringBefore('?')
        val query = target.substringAfter('?', "").split('&').filter { it.isNotEmpty() }.associate {
            URLDecoder.decode(it.substringBefore('='), "UTF-8") to URLDecoder.decode(it.substringAfter('=', ""), "UTF-8")
        }
        val request = Request(parts[0].uppercase(), path, query, headers, input, headers["content-length"]?.toLongOrNull() ?: 0)
        try {
            route(request, out)
        } catch (e: Forbidden) {
            json(out, 403, buildJsonObject { put("error", "forbidden") })
        } catch (e: Exception) {
            json(out, 400, buildJsonObject { put("error", e.message ?: e.toString()) })
        }
    }

    private class Forbidden : Exception()

    private fun route(r: Request, out: OutputStream) {
        if (r.method == "GET" && (r.path == "/" || r.path == "/index.html")) {
            val page = context.assets.open("dashboard.html").use { it.readBytes() }
            return respond(out, 200, "text/html; charset=utf-8", page)
        }
        if (r.method == "POST" && r.path == "/api/login") return login(r, out)
        val token = r.headers["x-token"] ?: r.query["token"] ?: throw Forbidden()
        if (!validToken(token)) throw Forbidden()

        val segments = r.path.trim('/').split('/')
        if (segments.getOrNull(0) != "api" || segments.getOrNull(1) != "servers") return json(out, 404, buildJsonObject { put("error", "not found") })
        if (segments.size == 2) return json(out, 200, servers())
        val id = segments[2].toLongOrNull() ?: throw IllegalArgumentException("bad id")
        val server = runBlocking { dao.get(id) } ?: return json(out, 404, buildJsonObject { put("error", "no such server") })
        val root = server.directory(context).canonicalFile
        fun file(): File {
            val f = File(root, r.query["path"].orEmpty()).canonicalFile
            if (f != root && !f.path.startsWith(root.path + File.separator)) throw Forbidden()
            return f
        }
        when ("${r.method} ${segments.getOrNull(3)}") {
            "POST start" -> { manager.requestStart(id); ok(out) }
            "POST stop" -> { manager.requestStop(id); ok(out) }
            "POST restart" -> { manager.requestRestart(id); ok(out) }
            "POST command" -> {
                val command = body(r).jsonObject["command"]?.jsonPrimitive?.content?.trim().orEmpty()
                if (command.isNotEmpty()) manager.requestSend(id, command)
                ok(out)
            }
            "GET console" -> json(out, 200, buildJsonObject {
                put("lines", JsonArray(manager.process(id).console.value.takeLast(400).map { JsonPrimitive(it.replace(ANSI, "")) }))
            })
            "GET files" -> json(out, 200, buildJsonArray {
                file().listFiles().orEmpty().sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() })).forEach { f ->
                    add(buildJsonObject { put("name", f.name); put("dir", f.isDirectory); put("size", if (f.isFile) f.length() else 0) })
                }
            })
            "GET download" -> {
                val f = file()
                if (!f.isFile) return json(out, 404, buildJsonObject { put("error", "not a file") })
                head(out, 200, "application/octet-stream", f.length(), "Content-Disposition: attachment; filename=\"${f.name.replace('"', '_')}\"\r\n")
                f.inputStream().use { it.copyTo(out) }
                out.flush()
            }
            "PUT files" -> {
                if (r.length < 0 || r.length > MAX_UPLOAD_BYTES) throw IllegalArgumentException("upload too large")
                val f = file()
                if (f == root || f.isDirectory) throw IllegalArgumentException("not a file path")
                f.parentFile?.mkdirs()
                val tmp = File(f.path + ".upload")
                try {
                    tmp.outputStream().use { o ->
                        val buf = ByteArray(64 * 1024)
                        var left = r.length
                        while (left > 0) {
                            val n = r.body.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                            if (n < 0) throw java.io.EOFException("upload cut short")
                            o.write(buf, 0, n); left -= n
                        }
                    }
                    f.delete()
                    if (!tmp.renameTo(f)) throw java.io.IOException("cannot store the file")
                } catch (e: Exception) {
                    tmp.delete()
                    throw e
                }
                ok(out)
            }
            else -> json(out, 404, buildJsonObject { put("error", "not found") })
        }
    }

    @Synchronized
    private fun login(r: Request, out: OutputStream) {
        val code = body(r).jsonObject["code"]?.jsonPrimitive?.content.orEmpty()
        if (MessageDigest.isEqual(code.toByteArray(), _state.value.code.toByteArray())) {
            failures = 0
            val now = System.currentTimeMillis()
            pruneTokens(now)
            while (tokens.size >= MAX_TOKENS) {
                val oldest = tokens.entries.minByOrNull { it.value }?.key ?: break
                tokens.remove(oldest)
            }
            val token = ByteArray(24).also(random::nextBytes).joinToString("") { "%02x".format(it) }
            tokens[token] = now + TOKEN_TTL_MS
            return json(out, 200, buildJsonObject { put("token", token) })
        }
        // Guessing must not pay off: a new code after a few wrong ones.
        if (++failures >= 5) { failures = 0; _state.value = _state.value.copy(code = newCode()) }
        Thread.sleep(800)
        throw Forbidden()
    }

    private fun validToken(token: String): Boolean {
        val now = System.currentTimeMillis()
        pruneTokens(now)
        return tokens.entries.any { (k, exp) -> exp > now && MessageDigest.isEqual(k.toByteArray(), token.toByteArray()) }
    }

    private fun pruneTokens(now: Long) {
        tokens.entries.removeIf { it.value <= now }
    }

    private fun servers(): JsonElement = runBlocking {
        val sleeping = manager.sleeping.value
        val tunnels = manager.gateway.tunnels.value
        buildJsonArray {
            dao.all().forEach { s ->
                add(buildJsonObject {
                    put("id", s.id); put("name", s.name); put("software", s.software); put("version", s.version)
                    put("ready", s.installState == InstallState.Ready)
                    put("state", if (s.id in sleeping) "Sleeping" else manager.process(s.id).state.value.name)
                    put("players", JsonArray(automation.players.value[s.id].orEmpty().sorted().map(::JsonPrimitive)))
                    s.gatewayName?.let { tunnels[it]?.address }?.let { put("address", it) }
                })
            }
        }
    }

    private fun body(r: Request): JsonElement {
        if (r.length < 0 || r.length > 64 * 1024) throw IllegalArgumentException("too large")
        val bytes = ByteArray(r.length.toInt())
        var off = 0
        while (off < bytes.size) { val n = r.body.read(bytes, off, bytes.size - off); if (n < 0) break; off += n }
        return Json.parseToJsonElement(bytes.decodeToString(0, off))
    }

    private fun readLine(input: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val b = input.read()
            if (b < 0) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) return sb.toString().trimEnd('\r')
            if (sb.length > 8192) return null
            sb.append(b.toChar())
        }
    }

    private fun head(out: OutputStream, status: Int, type: String, length: Long, extra: String = "") {
        out.write("HTTP/1.1 $status ${if (status == 200) "OK" else "Error"}\r\nContent-Type: $type\r\nContent-Length: $length\r\nConnection: close\r\nCache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\n$extra\r\n".toByteArray())
    }

    private fun respond(out: OutputStream, status: Int, type: String, body: ByteArray) {
        head(out, status, type, body.size.toLong()); out.write(body); out.flush()
    }

    private fun json(out: OutputStream, status: Int, value: JsonElement) = respond(out, status, "application/json", value.toString().toByteArray())
    private fun ok(out: OutputStream) = json(out, 200, buildJsonObject { put("ok", true) })

    private companion object {
        const val PORT = 8765
        const val MAX_CONNECTIONS = 16
        const val MAX_UPLOAD_BYTES = 512L * 1024 * 1024
        const val MAX_TOKENS = 32
        const val TOKEN_TTL_MS = 24L * 60 * 60 * 1000
        val ANSI = Regex("\u001B\\[[;\\d]*m")
    }
}

/** Access for code Hilt does not construct (instrumented checks). */
@dagger.hilt.EntryPoint
@dagger.hilt.InstallIn(dagger.hilt.components.SingletonComponent::class)
interface DashboardAccess {
    fun dashboard(): Dashboard
}
