package dev.xcrafttm.hostlet.servers

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

/**
 * Stands in for a sleeping server on its port: answers the server list with [motd] and wakes the
 * server ([onWake]) when a player tries to join, who is told to come back in a moment.
 */
class WakeListener(private val port: Int, private val motd: String, private val wakingText: String, private val onWake: () -> Unit) {
    private var socket: ServerSocket? = null
    @Volatile private var woke = false

    fun start() {
        val server = ServerSocket(port).also { socket = it }
        thread(isDaemon = true, name = "wake-$port") {
            try {
                while (true) {
                    val client = server.accept()
                    thread(isDaemon = true) { runCatching { client.use(::handle) } }
                }
            } catch (_: Exception) {
            }
        }
    }

    fun close() = runCatching { socket?.close() }

    private fun handle(client: Socket) {
        client.soTimeout = 8_000
        val input = DataInputStream(client.getInputStream())
        val out = client.getOutputStream()
        val length = readVarInt(input)
        if (length !in 3..1024) return
        val packet = DataInputStream(ByteArray(length).also(input::readFully).inputStream())
        if (readVarInt(packet) != 0) return
        val protocol = readVarInt(packet)
        packet.skipBytes(readVarInt(packet) + 2) // host, port
        when (readVarInt(packet)) {
            1 -> {
                // Server list: the player's own protocol number keeps the entry "compatible".
                val json = """{"version":{"name":"zZz","protocol":$protocol},"players":{"max":0,"online":0},"description":{"text":${quote(motd)}}}"""
                // The status request comes first; the ping (id 1 + 8 bytes) is echoed.
                readPacket(input)
                out.write(packet(0, string(json)))
                out.flush()
                val ping = readPacket(input) ?: return
                out.write(packet(1, ping.copyOfRange(1, ping.size)))
                out.flush()
            }
            else -> {
                // Login (or a transfer): explain, then wake up.
                out.write(packet(0, string("""{"text":${quote(wakingText)}}""")))
                out.flush()
                if (!woke) { woke = true; onWake() }
            }
        }
    }

    /** One packet's content (id + body), or null at the end of the stream. */
    private fun readPacket(input: DataInputStream): ByteArray? = runCatching {
        val n = readVarInt(input)
        if (n !in 1..4096) null else ByteArray(n).also(input::readFully)
    }.getOrNull()

    private fun readVarInt(input: InputStream): Int {
        var value = 0
        for (i in 0 until 5) {
            val b = input.read()
            if (b < 0) throw java.io.EOFException()
            value = value or ((b and 0x7f) shl (7 * i))
            if (b and 0x80 == 0) return value
        }
        throw java.io.IOException("bad varint")
    }

    private fun varInt(value: Int, out: OutputStream) {
        var v = value
        while (true) {
            if (v and 0x7f.inv() == 0) { out.write(v); return }
            out.write((v and 0x7f) or 0x80)
            v = v ushr 7
        }
    }

    private fun string(s: String): ByteArray = ByteArrayOutputStream().also { o ->
        val bytes = s.toByteArray()
        varInt(bytes.size, o); o.write(bytes)
    }.toByteArray()

    private fun packet(id: Int, body: ByteArray): ByteArray {
        val inner = ByteArrayOutputStream().also { varInt(id, it); it.write(body) }.toByteArray()
        return ByteArrayOutputStream().also { varInt(inner.size, it); it.write(inner) }.toByteArray()
    }

    private fun quote(s: String) = buildString {
        append('"')
        for (c in s) when (c) {
            '"' -> append("\\\""); '\\' -> append("\\\\"); '\n' -> append("\\n")
            else -> if (c < ' ') append(' ') else append(c)
        }
        append('"')
    }
}
