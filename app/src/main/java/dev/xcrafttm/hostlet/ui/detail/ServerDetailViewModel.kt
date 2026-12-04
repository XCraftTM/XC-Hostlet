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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.net.Inet4Address
import java.net.NetworkInterface
import javax.inject.Inject

@HiltViewModel
class ServerDetailViewModel @Inject constructor(
    savedState: SavedStateHandle,
    dao: ServerDao,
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

    init {
        viewModelScope.launch {
            val software = dao.get(id)?.software ?: return@launch
            runCatching { _type.value = mcJars.types().values.firstNotNullOfOrNull { it[software] } }
        }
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
