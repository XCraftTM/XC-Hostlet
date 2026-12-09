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

/** What a running server's card shows beyond its name: where to join, who is on, what it uses. */
data class ServerLive(
    /** Address for Java players and whether it is the public one (else the Wi-Fi one). */
    val java: String?, val public: Boolean,
    val bedrockHost: String?, val bedrockPort: Int?,
    val players: Set<String>, val cpuPercent: Int?, val memoryMb: Int?, val startedAt: Long,
)

data class ServerItem(val server: ServerEntity, val state: ServerState, val install: InstallProgress?, val sleeping: Boolean = false)

@HiltViewModel
class ServersViewModel @Inject constructor(
    private val dao: ServerDao,
    private val manager: ServerManager,
    private val catalog: dev.xcrafttm.hostlet.servers.SoftwareCatalog,
    private val serverSizes: dev.xcrafttm.hostlet.servers.ServerSizes,
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context,
    automation: dev.xcrafttm.hostlet.servers.Automation,
) : ViewModel() {

    private val reload = MutableStateFlow(0)

    /** Builds the list anew from the database and the running servers (pull to refresh). */
    fun refresh() { reload.value++; viewModelScope.launch { runCatching { catalog.refresh() } }; serverSizes.refresh(items.value.map { it.server.id }, maxAgeMs = 0) }

    /** Storage each server takes on the phone, by server id. */
    val sizes = serverSizes.bytes

    @OptIn(ExperimentalCoroutinesApi::class)
    val items: StateFlow<List<ServerItem>> = reload.flatMapLatest { dao.observeAll() }.flatMapLatest { servers ->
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
        // Counted whenever the list changes (a server appears, starts, stops).
        viewModelScope.launch { items.collect { list -> serverSizes.refresh(list.map { it.server.id }) } }
        viewModelScope.launch { catalog.types.collect { byCategory -> _types.value = byCategory.values.fold(emptyMap()) { a, m -> a + m } } }
    }

    /** Live details of every running server, for the cards. */
    val live: StateFlow<Map<Long, ServerLive>> = combine(items, manager.gateway.tunnels, automation.players, automation.history) { list, tunnels, players, history ->
        val lan = manager.addons.lanAddresses().firstOrNull()
        list.filter { it.state == ServerState.Running }.associate { item ->
            val s = item.server
            val t = s.gatewayName?.let { tunnels[it] }?.takeIf { it.connected }
            val bedrock = s.bedrock && manager.addons.bedrockSupported(s)
            val sample = history[s.id]?.lastOrNull()
            s.id to ServerLive(
                java = t?.address ?: lan?.let { if (s.port == 25565) it else "$it:${s.port}" },
                public = t?.address != null,
                bedrockHost = if (!bedrock) null else if (t?.bedrockPort != null) t.host else lan,
                bedrockPort = if (!bedrock) null else t?.bedrockPort ?: manager.addons.bedrockPort(s),
                players = players[s.id].orEmpty(), cpuPercent = sample?.cpuPercent?.toInt(), memoryMb = sample?.memoryMb,
                startedAt = manager.process(s.id).startedAt,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val lastExit = manager.lastExit
    fun dismissLastExit() = manager.dismissLastExit()

    fun start(id: Long) = manager.requestStart(id)
    fun delete(ids: Set<Long>) = ids.forEach(manager::requestDelete)

    /** Moves the chosen servers one place up ([delta] -1) or down (+1) in the list, keeping their order. */
    fun move(ids: Set<Long>, delta: Int) = viewModelScope.launch {
        val list = items.value.map { it.server.id }.toMutableList()
        val range = if (delta < 0) list.indices else list.indices.reversed()
        for (i in range) {
            val j = i + delta
            if (list[i] in ids && j in list.indices && list[j] !in ids) list[i] = list[j].also { list[j] = list[i] }
        }
        list.forEachIndexed { i, id -> dao.setPosition(id, i) }
    }
    fun stop(id: Long) = manager.requestStop(id)
}
