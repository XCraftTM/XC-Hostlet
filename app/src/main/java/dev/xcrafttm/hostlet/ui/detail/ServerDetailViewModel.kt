package dev.xcrafttm.hostlet.ui.detail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.xcrafttm.hostlet.ServerRoute
import dev.xcrafttm.hostlet.data.ServerDao
import dev.xcrafttm.hostlet.mcjars.McJarsClient
import dev.xcrafttm.hostlet.mcjars.SoftwareType
import dev.xcrafttm.hostlet.servers.ServerManager
import dev.xcrafttm.hostlet.tunnel.ClaimStep
import dev.xcrafttm.hostlet.tunnel.GatewayConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import dev.xcrafttm.hostlet.server.ProcessStats
import dev.xcrafttm.hostlet.server.ProcessUsage
import java.net.Inet4Address
import java.net.NetworkInterface
import javax.inject.Inject

@HiltViewModel
class ServerDetailViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val dao: ServerDao,
    private val manager: ServerManager,
    mcJars: McJarsClient,
) : ViewModel() {
    val id: Long = savedState.toRoute<ServerRoute>().id

    val server = dao.observe(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val state = manager.process(id).state
    val console = manager.process(id).console
    val install = manager.installs.map { it[id] }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val error = manager.errors.map { it[id] }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _type = MutableStateFlow<SoftwareType?>(null)
    val type: StateFlow<SoftwareType?> = _type

    private val _usage = MutableStateFlow<Pair<ProcessUsage, Long>?>(null)
    /** CPU/RAM of the running server and its start time. */
    val usage: StateFlow<Pair<ProcessUsage, Long>?> = _usage

    init {
        viewModelScope.launch {
            val software = dao.get(id)?.software ?: return@launch
            runCatching { _type.value = mcJars.types().values.firstNotNullOfOrNull { it[software] } }
        }
        viewModelScope.launch {
            val stats = ProcessStats()
            while (isActive) {
                val process = manager.process(id)
                _usage.value = process.pid?.let { pid -> stats.sample(pid)?.let { it to process.startedAt } }
                delay(2_000)
            }
        }
    }

    val gatewayConfig = manager.gateway.config
    val gatewayTunnels = manager.gateway.tunnels
    fun setGatewayConfig(c: GatewayConfig) = manager.gateway.setConfig(c)
    fun setGatewayName(name: String?) = viewModelScope.launch { dao.setGatewayName(id, name) }

    val playitLinked = manager.playit.linked
    val playitState = manager.playit.state

    private val _claim = MutableStateFlow<ClaimStep?>(null)
    /** The running playit.gg account link, if any. */
    val claim: StateFlow<ClaimStep?> = _claim
    private var claimJob: kotlinx.coroutines.Job? = null

    private val _publicBusy = MutableStateFlow(false)
    val publicBusy: StateFlow<Boolean> = _publicBusy
    private val _publicError = MutableStateFlow<String?>(null)
    val publicError: StateFlow<String?> = _publicError

    fun linkPlayit() {
        claimJob?.cancel()
        claimJob = viewModelScope.launch {
            manager.playit.claim("XC Hostlet").collect { step ->
                _claim.value = step
                if (step == ClaimStep.Done) setPublic(true)
            }
        }
    }

    fun cancelClaim() {
        claimJob?.cancel()
        _claim.value = null
    }

    fun setPublic(on: Boolean) = viewModelScope.launch {
        _publicBusy.value = true
        _publicError.value = null
        runCatching { manager.setPublic(id, on) }.onFailure { _publicError.value = it.message ?: "$it" }
        _publicBusy.value = false
    }

    fun unlinkPlayit() = manager.playit.unlink()

    fun setAutoRestart(on: Boolean) = viewModelScope.launch {
        dao.get(id)?.let { dao.update(it.copy(autoRestart = on)) }
    }

    /** IPv4 addresses of the device in local networks (Wi-Fi, hotspot, Ethernet). */
    fun lanAddresses(): List<String> = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && !it.name.startsWith("rmnet") && !it.name.startsWith("dummy") }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .mapNotNull { it.hostAddress }
    }.getOrDefault(emptyList())

    fun start() = manager.requestStart(id)
    fun stop() = manager.requestStop(id)
    fun restart() = manager.requestRestart(id)
    fun kill() = manager.process(id).kill()
    fun send(command: String) = manager.requestSend(id, command)
    fun reinstall() = manager.install(id)
    fun delete() = manager.requestDelete(id)
}
