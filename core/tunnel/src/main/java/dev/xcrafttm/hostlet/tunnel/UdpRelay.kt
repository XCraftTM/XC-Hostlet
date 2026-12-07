package dev.xcrafttm.hostlet.tunnel

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

/**
 * The phone's end of one UDP forward (see /gateway): datagrams arrive from the gateway's relay
 * socket as `token | client | payload` and leave the same way. Every remote client gets a local
 * socket of its own, so the server sees one sender per player and its answers find their way back.
 */
internal class UdpRelay(private val host: String, private val port: Int, tokenHex: String, private val localPort: Int) {
    private val token = ByteArray(8) { tokenHex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    private val socket = DatagramSocket()
    private val clients = ConcurrentHashMap<Int, Client>()
    @Volatile private var closed = false

    private class Client(val socket: DatagramSocket) { @Volatile var lastUsed = System.nanoTime() }

    fun start() {
        thread(isDaemon = true, name = "udp-relay-$localPort") {
            try {
                socket.connect(InetSocketAddress(host, port))
                thread(isDaemon = true, name = "udp-relay-keepalive") { keepAlive() }
                val buf = ByteArray(HEADER + MAX)
                val packet = DatagramPacket(buf, buf.size)
                val local = InetAddress.getByName("127.0.0.1")
                while (!closed) {
                    packet.length = buf.size
                    socket.receive(packet)
                    if (packet.length <= HEADER || !buf.copyOfRange(0, 8).contentEquals(token)) continue
                    val id = ByteBuffer.wrap(buf, 8, 4).int
                    if (id == 0) continue
                    val client = clients[id] ?: open(id).also { clients[id] = it }
                    client.lastUsed = System.nanoTime()
                    runCatching { client.socket.send(DatagramPacket(buf, HEADER, packet.length - HEADER, local, localPort)) }
                }
            } catch (_: Exception) {
            } finally {
                close()
            }
        }
    }

    /** A local socket for one remote client; its reader wraps the server's answers. */
    private fun open(id: Int): Client {
        val client = Client(DatagramSocket())
        thread(isDaemon = true, name = "udp-relay-client") {
            val buf = ByteArray(HEADER + MAX)
            System.arraycopy(token, 0, buf, 0, 8)
            ByteBuffer.wrap(buf, 8, 4).putInt(id)
            val packet = DatagramPacket(buf, HEADER, MAX)
            try {
                while (!closed) {
                    packet.setData(buf, HEADER, MAX)
                    client.socket.receive(packet)
                    socket.send(DatagramPacket(buf, 0, HEADER + packet.length))
                }
            } catch (_: Exception) {
            } finally {
                clients.remove(id, client)
                client.socket.close()
            }
        }
        return client
    }

    /** Tells the gateway where this phone is and drops clients that went quiet. */
    private fun keepAlive() {
        val hello = token + ByteArray(4)
        while (!closed) {
            runCatching { socket.send(DatagramPacket(hello, hello.size)) }
            val now = System.nanoTime()
            clients.values.filter { now - it.lastUsed > IDLE_NANOS }.forEach { it.socket.close() }
            Thread.sleep(10_000)
        }
    }

    fun close() {
        closed = true
        socket.close()
        clients.values.forEach { it.socket.close() }
    }

    private companion object {
        const val HEADER = 12
        const val MAX = 2048
        const val IDLE_NANOS = 120_000_000_000L
    }
}
