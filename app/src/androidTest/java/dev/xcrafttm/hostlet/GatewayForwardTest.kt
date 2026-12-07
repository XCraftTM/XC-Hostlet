package dev.xcrafttm.hostlet

import androidx.test.platform.app.InstrumentationRegistry
import dev.xcrafttm.hostlet.tunnel.Gateway
import dev.xcrafttm.hostlet.tunnel.TunnelSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.ServerSocket
import kotlin.concurrent.thread

/**
 * Manual check of the gateway's extra ports: registers the name `forward-test` with echo servers
 * behind a "bedrock" (TCP + UDP) and a "voice" (UDP) forward and keeps them up for `seconds`
 * (default 60), so the ports can be probed from outside. Uses the gateway the app is set to.
 *
 * am instrument -w -e class dev.xcrafttm.hostlet.GatewayForwardTest [-e seconds 90] dev.xcrafttm.hostlet.test/androidx.test.runner.AndroidJUnitRunner
 */
class GatewayForwardTest {
    @Test
    fun forwardsReachLocalServers() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val seconds = InstrumentationRegistry.getArguments().getString("seconds")?.toLongOrNull() ?: 60
        val udpA = DatagramSocket(0)
        val udpB = DatagramSocket(0)
        val tcp = ServerSocket(udpA.localPort)
        for ((socket, tag) in listOf(udpA to "bedrock", udpB to "voice")) thread(isDaemon = true) {
            val buf = ByteArray(2048)
            runCatching {
                while (true) {
                    val p = DatagramPacket(buf, buf.size)
                    socket.receive(p)
                    val answer = "$tag:".toByteArray() + buf.copyOf(p.length)
                    socket.send(DatagramPacket(answer, answer.size, p.socketAddress))
                }
            }
        }
        thread(isDaemon = true) {
            runCatching {
                while (true) tcp.accept().use { s ->
                    val line = s.getInputStream().bufferedReader().readLine()
                    s.getOutputStream().write("tcp:$line\n".toByteArray())
                }
            }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val gateway = Gateway(context, scope)
        try {
            gateway.sync(mapOf("forward-test" to TunnelSpec(25565, mapOf(Gateway.BEDROCK to udpA.localPort, Gateway.VOICE to udpB.localPort))))
            val tunnel = withTimeout(30_000) { gateway.tunnels.first { it["forward-test"]?.forwards?.size == 2 } }.getValue("forward-test")
            println("FORWARDS ${tunnel.forwards}")
            android.util.Log.i("HostletTest", "forwards ${tunnel.forwards}")
            delay(seconds * 1000)
        } finally {
            gateway.sync(emptyMap())
            scope.cancel()
            udpA.close(); udpB.close(); tcp.close()
        }
    }
}
