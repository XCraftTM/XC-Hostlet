package dev.xcrafttm.hostlet.tunnel

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import kotlin.concurrent.thread

/** Where the gateway is; [devCode] skips its device check (emulators, development). */
data class GatewayConfig(val host: String, val controlPort: Int, val devCode: String = "") {
    val configured get() = host.isNotBlank()
}

/** State of one server's tunnel through the gateway. */
data class GatewayTunnel(
    val name: String,
    val connected: Boolean = false,
    /** Public address once registered, e.g. `erik.srv.example.dev`. */
    val address: String? = null,
    val error: String? = null,
    val players: Int = 0,
    /** Public ports of the extra forwards that are up, by kind ([Gateway.BEDROCK], [Gateway.VOICE]). */
    val forwards: Map<String, Int> = emptyMap(),
    /** The port all servers share for Bedrock players (routed by host name); 0 when the gateway has none. */
    val sharedBedrockPort: Int = 0,
) {
    /** The port Bedrock players use: the shared standard one when there is one, else the server's own. */
    val bedrockPort: Int? get() = forwards[Gateway.BEDROCK]?.let { own -> sharedBedrockPort.takeIf { it != 0 } ?: own }

    /** The address without a port, e.g. for Bedrock's separate port field. */
    val host: String? get() = address?.substringBefore(':')
}

/** What one server needs from the gateway: its Java port and extra forwards (kind → local port). */
data class TunnelSpec(val port: Int, val forwards: Map<String, Int> = emptyMap())

/**
 * Client of the XC Hostlet gateway (see /gateway): registers a name per server over an outbound
 * control connection and opens one more outbound connection per player, which it splices with
 * the local server. Works behind any NAT; no account – the device proves with [DeviceKey] that it
 * is real hardware running this app, and a name belongs to the first device that registers it.
 */
class Gateway(context: Context, private val scope: CoroutineScope) {
    private val prefs = context.getSharedPreferences("gateway", Context.MODE_PRIVATE)
    private val jobs = HashMap<String, Pair<TunnelSpec, Job>>()
    /** The open control connection per name; closing it is what ends a blocked read at once. */
    private val sockets = java.util.concurrent.ConcurrentHashMap<String, Socket>()

    private val _config = MutableStateFlow(
        GatewayConfig(
            prefs.getString("host", DEFAULT_HOST) ?: DEFAULT_HOST,
            prefs.getInt("port", DEFAULT_PORT),
            prefs.getString("dev", "") ?: "",
        ),
    )
    val config: StateFlow<GatewayConfig> = _config.asStateFlow()

    private val _tunnels = MutableStateFlow<Map<String, GatewayTunnel>>(emptyMap())
    val tunnels: StateFlow<Map<String, GatewayTunnel>> = _tunnels.asStateFlow()

    fun setConfig(config: GatewayConfig) {
        prefs.edit().putString("host", config.host.trim()).putInt("port", config.controlPort).putString("dev", config.devCode.trim()).apply()
        _config.value = config.copy(host = config.host.trim(), devCode = config.devCode.trim())
        // Reconnect running tunnels with the new settings.
        val running = synchronized(jobs) { jobs.mapValues { it.value.first } }
        scope.launch { sync(emptyMap()); sync(running) }
    }

    /** Ends every tunnel without making the caller wait (for the service's teardown on the main thread). */
    fun stopAll() { scope.launch { sync(emptyMap()) } }

    /** Runs exactly the tunnels in [wanted] (name → what to forward). */
    suspend fun sync(wanted: Map<String, TunnelSpec>) {
        val stop = synchronized(jobs) {
            val gone = jobs.filter { (name, v) -> wanted[name] != v.first }
            gone.keys.forEach { jobs.remove(it) }
            // A read on a socket does not notice cancellation; without this, stopping a tunnel
            // would wait for the gateway's next message (up to 15 seconds).
            gone.keys.forEach { name -> sockets.remove(name)?.let { s -> runCatching { s.close() } } }
            gone.values.map { it.second }
        }
        stop.forEach { it.cancelAndJoin() }
        _tunnels.update { it.filterKeys { name -> name in wanted } }
        synchronized(jobs) {
            for ((name, port) in wanted) if (name !in jobs) jobs[name] = port to scope.launch(Dispatchers.IO) { run(name, port) }
        }
    }

    private fun set(name: String, f: (GatewayTunnel) -> GatewayTunnel) =
        _tunnels.update { it + (name to f(it[name] ?: GatewayTunnel(name))) }

    /** Keeps one name registered; reconnects with backoff. */
    private suspend fun run(name: String, spec: TunnelSpec) {
        val localPort = spec.port
        var backoff = 2_000L
        while (scope.isActive && kotlinx.coroutines.currentCoroutineContext()[Job]?.isActive == true) {
            val cfg = _config.value
            var socket: Socket? = null
            try {
                socket = Socket().apply { tcpNoDelay = true; connect(InetSocketAddress(cfg.host, cfg.controlPort), 10_000); soTimeout = 45_000 }
                val s = socket
                sockets[name] = s
                val input = s.getInputStream().bufferedReader()
                val out = s.getOutputStream()
                val challenge = json.parseToJsonElement(input.readLine() ?: error("gateway closed")).jsonObject
                val nonce = challenge.getValue("nonce").jsonPrimitive.content
                // Older gateways drop the connection on messages they do not know.
                val canForward = (challenge["version"]?.jsonPrimitive?.int ?: 0) >= 3
                out.line(buildJsonObject {
                    put("t", "register"); put("name", name)
                    put("key", DeviceKey.publicKey())
                    put("sig", DeviceKey.sign("hostlet-register:$nonce:$name"))
                    put("chain", buildJsonArray { DeviceKey.chain().forEach { add(JsonPrimitive(it)) } })
                    put("device", "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
                    if (cfg.devCode.isNotEmpty()) put("dev", sha("$nonce:${cfg.devCode}"))
                })
                val answer = json.parseToJsonElement(input.readLine() ?: error("gateway closed")).jsonObject
                if (answer["t"]?.jsonPrimitive?.content != "ok") {
                    val code = answer["code"]?.jsonPrimitive?.content ?: "error"
                    set(name) { it.copy(connected = false, address = null, error = code) }
                    // Wrong code or a taken name will not fix itself quickly.
                    s.close(); delay(30_000); continue
                }
                val host = answer.getValue("host").jsonPrimitive.content
                val port = answer["port"]?.jsonPrimitive?.int ?: 25565
                val sharedBedrock = answer["bedrock"]?.jsonPrimitive?.int ?: 0
                set(name) { it.copy(connected = true, address = if (port == 25565) host else "$host:$port", error = null, forwards = emptyMap(), sharedBedrockPort = sharedBedrock) }
                backoff = 2_000
                if (canForward) for (kind in spec.forwards.keys) synchronized(out) { out.line(buildJsonObject { put("t", "forward"); put("kind", kind) }) }
                val relays = ArrayList<UdpRelay>()
                val retries = HashMap<String, Int>()
                // Pings keep NAT mappings alive and notice dead connections.
                val pinger = scope.launch(Dispatchers.IO) {
                    while (isActive) { delay(15_000); runCatching { synchronized(out) { out.line(buildJsonObject { put("t", "ping") }) } }.onFailure { s.close() } }
                }
                try {
                    while (true) {
                        val line = runInterruptible { input.readLine() } ?: break
                        val msg = json.parseToJsonElement(line).jsonObject
                        when (msg["t"]?.jsonPrimitive?.content) {
                            "conn" -> {
                                val id = msg.getValue("id").jsonPrimitive.content
                                val kind = msg["kind"]?.jsonPrimitive?.content
                                val target = if (kind == null) localPort else spec.forwards[kind] ?: continue
                                thread(isDaemon = true, name = "gateway-$name") { serve(cfg, id, target, name, counted = kind == null) }
                            }
                            "forward" -> {
                                val kind = msg.getValue("kind").jsonPrimitive.content
                                val public = msg["port"]?.jsonPrimitive?.int ?: 0
                                val local = spec.forwards[kind]
                                if (public != 0 && local != null) {
                                    relays += UdpRelay(cfg.host, cfg.controlPort, msg.getValue("token").jsonPrimitive.content, local).also { it.start() }
                                    set(name) { it.copy(forwards = it.forwards + (kind to public)) }
                                } else if (local != null && retries.merge(kind, 1, Int::plus)!! <= 6) {
                                    // The port may still be held by this phone's previous connection: ask again shortly.
                                    scope.launch(Dispatchers.IO) {
                                        delay(4_000)
                                        runCatching { synchronized(out) { out.line(buildJsonObject { put("t", "forward"); put("kind", kind) }) } }
                                    }
                                }
                            }
                        }
                    }
                } finally {
                    pinger.cancel()
                    relays.forEach { it.close() }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                socket?.close()
                throw e
            } catch (e: Exception) {
                set(name) { it.copy(connected = false, error = e.message ?: e.toString()) }
            } finally {
                runCatching { socket?.close() }
            }
            set(name) { it.copy(connected = false, forwards = emptyMap()) }
            delay(backoff)
            backoff = (backoff * 2).coerceAtMost(30_000)
        }
    }

    /** One player: connect out to the gateway, in to the local server, copy both ways. */
    private fun serve(cfg: GatewayConfig, id: String, localPort: Int, name: String, counted: Boolean = true) {
        var remote: Socket? = null
        var local: Socket? = null
        try {
            remote = Socket().apply { tcpNoDelay = true; connect(InetSocketAddress(cfg.host, cfg.controlPort), 10_000) }
            val rin = remote.getInputStream()
            readLine(rin) // challenge
            remote.getOutputStream().line(buildJsonObject { put("t", "accept"); put("id", id) })
            local = Socket().apply { tcpNoDelay = true; connect(InetSocketAddress("127.0.0.1", localPort), 5_000) }
            if (counted) set(name) { it.copy(players = it.players + 1) }
            val l = local
            val r = remote
            val up = thread(isDaemon = true) { pipe(rin, l.getOutputStream()); runCatching { l.shutdownOutput() } }
            pipe(l.getInputStream(), r.getOutputStream())
            runCatching { r.shutdownOutput() }
            up.join()
            if (counted) set(name) { it.copy(players = (it.players - 1).coerceAtLeast(0)) }
        } catch (_: Exception) {
        } finally {
            runCatching { remote?.close() }
            runCatching { local?.close() }
        }
    }

    private fun pipe(input: InputStream, output: OutputStream) {
        val buf = ByteArray(16 * 1024)
        try {
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                output.write(buf, 0, n); output.flush()
            }
        } catch (_: Exception) {
        }
    }

    /** Reads one line byte by byte, so nothing after it is swallowed by a buffer. */
    private fun readLine(input: InputStream): String {
        val sb = StringBuilder()
        while (true) {
            val b = input.read()
            if (b < 0 || b == '\n'.code) break
            sb.append(b.toChar())
        }
        return sb.toString()
    }

    private fun OutputStream.line(obj: kotlinx.serialization.json.JsonObject) {
        write((obj.toString() + "\n").toByteArray()); flush()
    }

    companion object {
        const val DEFAULT_HOST = "srv.xcrafttm.dev"
        const val DEFAULT_PORT = 25564
        /** Forward kinds the gateway knows. */
        const val BEDROCK = "bedrock"
        const val VOICE = "voice"
        private val json = Json { ignoreUnknownKeys = true }

        fun sha(s: String): String =
            MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

        /** A valid gateway name from free text: a-z, 0-9 and "-", 3–32 characters. */
        fun cleanName(text: String): String =
            text.lowercase().map { if (it in 'a'..'z' || it in '0'..'9') it else '-' }.joinToString("")
                .replace(Regex("-+"), "-").trim('-').take(32)

        fun validName(name: String) = name.length in 3..32 && name == cleanName(name)
    }
}
