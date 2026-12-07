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

data class ServerItem(val server: ServerEntity, val state: ServerState, val install: InstallProgress?, val sleeping: Boolean = false)

@HiltViewModel
class ServersViewModel @Inject constructor(
    private val dao: ServerDao,
    private val manager: ServerManager,
    mcJars: McJarsClient,
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context,
) : ViewModel() {

    @OptIn(ExperimentalCoroutinesApi::class)
    val items: StateFlow<List<ServerItem>> = dao.observeAll().flatMapLatest { servers ->
        if (servers.isEmpty()) flowOf(emptyList())
        else combine(servers.map { manager.process(it.id).state } + manager.installs + manager.sleeping) { values ->
            @Suppress("UNCHECKED_CAST")
            val installs = values[values.size - 2] as Map<Long, InstallProgress>
            @Suppress("UNCHECKED_CAST")
            val sleeping = values.last() as Set<Long>
            servers.mapIndexed { i, s -> ServerItem(s, values[i] as ServerState, installs[s.id], s.id in sleeping) }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Software metadata (icons, names) by id; empty until loaded or offline. */
    private val _types = MutableStateFlow<Map<String, SoftwareType>>(emptyMap())
    val types: StateFlow<Map<String, SoftwareType>> = _types

    init {
        // Long-pressing the app icon offers "Start <server>" for the first few servers.
        viewModelScope.launch {
            dao.observeAll().collect { servers ->
                runCatching {
                    val shortcuts = servers.filter { it.installState == dev.xcrafttm.hostlet.data.InstallState.Ready }.take(3).map { s ->
                        androidx.core.content.pm.ShortcutInfoCompat.Builder(context, "start-${s.id}")
                            .setShortLabel(s.name.take(24)).setLongLabel(context.getString(dev.xcrafttm.hostlet.R.string.shortcut_start, s.name))
                            .setIcon(androidx.core.graphics.drawable.IconCompat.createWithResource(context, dev.xcrafttm.hostlet.R.mipmap.ic_launcher))
                            .setIntent(android.content.Intent(context, dev.xcrafttm.hostlet.MainActivity::class.java).setAction(dev.xcrafttm.hostlet.MainActivity.ACTION_START).putExtra(dev.xcrafttm.hostlet.MainActivity.EXTRA_SERVER, s.id))
                            .build()
                    }
                    androidx.core.content.pm.ShortcutManagerCompat.setDynamicShortcuts(context, shortcuts)
                }
            }
        }
        viewModelScope.launch { runCatching { _types.value = mcJars.types().values.fold(emptyMap()) { a, m -> a + m } } }
    }

    val lastExit = manager.lastExit
    fun dismissLastExit() = manager.dismissLastExit()

    fun start(id: Long) = manager.requestStart(id)
    fun stop(id: Long) = manager.requestStop(id)
}
