package dev.xcrafttm.hostlet.servers

import android.net.LocalSocket
import android.net.LocalSocketAddress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import java.io.BufferedReader
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Talks to the helper plugin (the one from the Calagopus Minecraft Server Manager) inside a
 * running server. The plugin listens on a unix socket in the server's folder (`.mcmanager.sock`);
 * only this app can reach that folder, so no password is involved.
 *
 * Protocol: one JSON object per line. The plugin greets with `{"hello": {...}}`; requests are
 * `{"id": n, "type": "...", ...}`, answers `{"id": n, "ok": true, "data": ...}` or
 * `{"id": n, "ok": false, "error": "..."}`. Lines without an id are events and are skipped.
 */
@Singleton
class Bridge @Inject constructor() {
    private class Connection(val socket: LocalSocket, val reader: BufferedReader, val out: OutputStream, val hello: JsonObject) {
        var nextId = 1L
        val lock = Mutex()
    }

    private val connections = ConcurrentHashMap<String, Connection>()
    private val json = Json { ignoreUnknownKeys = true }

    /** Whether the helper answers in the server folder [dir] (i.e. the server runs with it). */
    fun available(dir: File) = File(dir, SOCKET).exists()

    private fun connect(dir: File): Connection {
        val socket = LocalSocket()
        try {
            socket.connect(LocalSocketAddress(File(dir, SOCKET).absolutePath, LocalSocketAddress.Namespace.FILESYSTEM))
            socket.soTimeout = 8_000
            val reader = socket.inputStream.bufferedReader()
            val hello = json.parseToJsonElement(reader.readLine() ?: throw IOException("the helper closed the connection")).jsonObject["hello"]?.jsonObject
                ?: throw IOException("the helper did not greet")
            return Connection(socket, reader, socket.outputStream, hello)
        } catch (e: Exception) {
            runCatching { socket.close() }
            throw e
        }
    }

    /**
     * Sends one request and returns its `data`. Throws with the helper's own message when it
     * refuses, and when the helper is not there (server stopped, plugin missing).
     */
    suspend fun request(dir: File, type: String, params: JsonObject = JsonObject(emptyMap())): JsonElement = withContext(Dispatchers.IO) {
        val key = dir.absolutePath
        var lastError: Exception? = null
        // One retry: a kept connection may have gone stale with a server restart.
        repeat(2) {
            val c = connections[key] ?: runCatching { connect(dir) }.getOrElse { throw IOException("helper not reachable: ${it.message}") }.also { connections[key] = it }
            try {
                return@withContext c.lock.withLock {
                    val id = c.nextId++
                    val line = buildJsonObject { put("id", JsonPrimitive(id)); put("type", JsonPrimitive(type)); params.forEach { (k, v) -> put(k, v) } }
                    c.out.write((line.toString() + "\n").toByteArray()); c.out.flush()
                    while (true) {
                        val answer = json.parseToJsonElement(c.reader.readLine() ?: throw IOException("the helper closed the connection")).jsonObject
                        if (answer["id"]?.jsonPrimitive?.long != id) continue
                        if (answer["ok"]?.jsonPrimitive?.boolean == true) return@withLock answer["data"] ?: JsonObject(emptyMap())
                        throw IllegalStateException(answer["error"]?.jsonPrimitive?.content ?: "the helper refused")
                    }
                    @Suppress("UNREACHABLE_CODE") JsonObject(emptyMap())
                }
            } catch (e: IllegalStateException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                connections.remove(key)?.let { old -> runCatching { old.socket.close() } }
            }
        }
        throw IOException("helper not reachable: ${lastError?.message}")
    }

    /** Forgets the connection to a server (it stopped). */
    fun forget(dir: File) { connections.remove(dir.absolutePath)?.let { runCatching { it.socket.close() } } }

    companion object {
        const val SOCKET = ".mcmanager.sock"
        /** The plugin's jar inside the app and in a server's `plugins` folder. */
        const val JAR = "CalagopusMcManager.jar"
    }
}
