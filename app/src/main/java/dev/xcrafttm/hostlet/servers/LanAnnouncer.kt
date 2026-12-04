package dev.xcrafttm.hostlet.servers

import java.net.DatagramPacket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.MulticastSocket
import java.net.NetworkInterface

/**
 * Announces servers like "Open to LAN" does: the vanilla client lists every server that sends
 * `[MOTD]name[/MOTD][AD]port[/AD]` to 224.0.2.60:4445 under "LAN worlds".
 */
class LanAnnouncer {
    private val group: InetAddress = InetAddress.getByName("224.0.2.60")
    private var socket: MulticastSocket? = null

    /** Sends one announcement per server on every local IPv4 network (Wi-Fi, hotspot, Ethernet). */
    fun announce(servers: List<Pair<String, Int>>) {
        if (servers.isEmpty()) return
        val s = socket ?: MulticastSocket().apply { timeToLive = 4 }.also { socket = it }
        val interfaces = runCatching {
            NetworkInterface.getNetworkInterfaces().toList().filter {
                it.isUp && !it.isLoopback && it.supportsMulticast() && it.inetAddresses.toList().any { a -> a is Inet4Address }
            }
        }.getOrDefault(emptyList())
        for ((name, port) in servers) {
            val data = "[MOTD]${sanitize(name)}[/MOTD][AD]$port[/AD]".toByteArray(Charsets.UTF_8)
            val packet = DatagramPacket(data, data.size, group, 4445)
            if (interfaces.isEmpty()) runCatching { s.send(packet) }
            for (ni in interfaces) runCatching {
                s.networkInterface = ni
                s.send(packet)
            }
        }
    }

    fun close() {
        socket?.close()
        socket = null
    }

    private fun sanitize(name: String) = name.replace("[", "(").replace("]", ")")
}
