package dev.xcrafttm.hostlet.ui.servers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.xcrafttm.hostlet.data.ServerDao
import dev.xcrafttm.hostlet.data.ServerEntity
import dev.xcrafttm.hostlet.mcjars.McJarsClient
import dev.xcrafttm.hostlet.mcjars.SoftwareType
import dev.xcrafttm.hostlet.server.ServerState
import dev.xcrafttm.hostlet.servers.InstallProgress
import dev.xcrafttm.hostlet.servers.ServerManager
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ServerItem(val server: ServerEntity, val state: ServerState, val install: InstallProgress?)

@HiltViewModel
class ServersViewModel @Inject constructor(
    dao: ServerDao,
    private val manager: ServerManager,
    mcJars: McJarsClient,
) : ViewModel() {

    @OptIn(ExperimentalCoroutinesApi::class)
    val items: StateFlow<List<ServerItem>> = dao.observeAll().flatMapLatest { servers ->
        if (servers.isEmpty()) flowOf(emptyList())
        else combine(servers.map { manager.process(it.id).state } + manager.installs) { values ->
            @Suppress("UNCHECKED_CAST")
            val installs = values.last() as Map<Long, InstallProgress>
            servers.mapIndexed { i, s -> ServerItem(s, values[i] as ServerState, installs[s.id]) }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Software metadata (icons, names) by id; empty until loaded or offline. */
    private val _types = MutableStateFlow<Map<String, SoftwareType>>(emptyMap())
    val types: StateFlow<Map<String, SoftwareType>> = _types

    init {
        viewModelScope.launch { runCatching { _types.value = mcJars.types().values.fold(emptyMap()) { a, m -> a + m } } }
    }

    fun start(id: Long) = manager.requestStart(id)
    fun stop(id: Long) = manager.requestStop(id)
}
