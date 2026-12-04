package dev.xcrafttm.hostlet.tunnel

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName
import kotlinx.serialization.json.Json

@Serializable
data class AgentTunnel(
    val id: String,
    val name: String = "",
    val address: String = "",
    @SerialName("tunnel_type") val tunnelType: String? = null,
    val local: String? = null,
    val disabled: String? = null,
)

/** What the native agent reports. */
@Serializable
data class AgentState(
    val running: Boolean = false,
    val connected: Boolean = false,
    val error: String? = null,
    @SerialName("agent_id") val agentId: String? = null,
    @SerialName("account_status") val accountStatus: String? = null,
    val tunnels: List<AgentTunnel> = emptyList(),
    val pending: List<String> = emptyList(),
    val notices: List<String> = emptyList(),
    @SerialName("bytes_in") val bytesIn: Long = 0,
    @SerialName("bytes_out") val bytesOut: Long = 0,
    @SerialName("active_tcp") val activeTcp: Long = 0,
    @SerialName("active_udp") val activeUdp: Long = 0,
)

/** Steps of connecting the app to a playit.gg account. */
sealed interface ClaimStep {
    /** The user should open [url] and accept; [code] is shown for comparison. */
    data class Open(val code: String, val url: String, val visited: Boolean) : ClaimStep
    data object Done : ClaimStep
    data class Failed(val reason: String) : ClaimStep
}

/**
 * playit.gg as the app's tunnel provider: the account link (the agent's secret key, kept in the
 * Keystore), the native agent and the tunnels of servers. The agent only runs while [run] is on.
 */
class Playit(context: Context, private val api: PlayitApi, private val scope: CoroutineScope) {
    private val secrets = SecretStore(context, "playit-agent")
    private val json = Json { ignoreUnknownKeys = true }

    private val _linked = MutableStateFlow(secrets.get() != null)
    val linked: StateFlow<Boolean> = _linked.asStateFlow()

    private val _state = MutableStateFlow(AgentState())
    val state: StateFlow<AgentState> = _state.asStateFlow()

    private var poller: Job? = null
    private var running = false

    /** Links the app to the user's playit account (they accept in the browser). */
    fun claim(version: String): Flow<ClaimStep> = flow {
        val code = PlayitApi.newClaimCode()
        val url = PlayitApi.claimUrl(code)
        emit(ClaimStep.Open(code, url, visited = false))
        val deadline = System.currentTimeMillis() + 30 * 60_000
        while (System.currentTimeMillis() < deadline) {
            val status = runCatching { api.claimSetup(code, version) }.getOrElse {
                emit(ClaimStep.Failed(it.message ?: "$it")); return@flow
            }
            when (status) {
                "UserAccepted" -> {
                    val secret = runCatching { api.claimExchange(code) }.getOrElse {
                        emit(ClaimStep.Failed(it.message ?: "$it")); return@flow
                    }
                    secrets.set(secret)
                    _linked.value = true
                    if (running) startAgent()
                    emit(ClaimStep.Done)
                    return@flow
                }
                "UserRejected" -> { emit(ClaimStep.Failed("rejected")); return@flow }
                "WaitingForUser" -> emit(ClaimStep.Open(code, url, visited = true))
            }
            delay(2_000)
        }
        emit(ClaimStep.Failed("timeout"))
    }

    /** Removes the account link (tunnels stay in the playit account). */
    fun unlink() {
        PlayitNative.stop()
        secrets.set(null)
        _linked.value = false
        _state.value = AgentState()
    }

    /** Runs the agent while [on] (servers with tunnels are running). */
    fun run(on: Boolean) {
        if (on == running) return
        running = on
        if (on) startAgent() else {
            PlayitNative.stop()
            poller?.cancel()
            _state.value = _state.value.copy(running = false, connected = false)
        }
    }

    private fun startAgent() {
        val secret = secrets.get() ?: return
        PlayitNative.start(secret, api.base)
        poller?.cancel()
        poller = scope.launch {
            while (isActive) {
                runCatching { _state.value = json.decodeFromString(AgentState.serializer(), PlayitNative.state()) }
                delay(2_000)
            }
        }
    }

    /** Creates a Minecraft Java tunnel to [localPort]; returns its id. */
    suspend fun createTunnel(localPort: Int, name: String): String {
        val secret = secrets.get() ?: error("playit.gg is not linked")
        // playit only creates tunnels for agents it has seen (it checks their version), so the
        // agent connects once first.
        connectOnce()
        val agentId = api.agentId(secret)
        return api.createMinecraftTunnel(secret, agentId, localPort, PlayitApi.tunnelName(name))
    }

    private suspend fun connectOnce() {
        if (_state.value.connected) return
        val wasRunning = running
        if (!wasRunning) startAgent()
        try {
            kotlinx.coroutines.withTimeoutOrNull(45_000) { state.first { it.connected } }
                ?: error(_state.value.error ?: "playit.gg agent could not connect")
        } finally {
            if (!wasRunning && !running) {
                PlayitNative.stop()
                poller?.cancel()
            }
        }
    }

    suspend fun setTunnelPort(tunnelId: String, localPort: Int) {
        val secret = secrets.get() ?: return
        api.setTunnelPort(secret, tunnelId, api.agentId(secret), localPort)
    }

    suspend fun deleteTunnel(tunnelId: String) {
        val secret = secrets.get() ?: return
        runCatching { api.deleteTunnel(secret, tunnelId) }.onFailure {
            if (it !is PlayitApiException || "TunnelNotFound" !in it.detail) throw it
        }
    }

    /** The public address of a tunnel once playit allocated it. */
    fun address(tunnelId: String?): String? =
        tunnelId?.let { id -> state.value.tunnels.firstOrNull { it.id == id }?.address?.takeIf { it.isNotBlank() } }
}
