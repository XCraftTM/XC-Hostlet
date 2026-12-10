package dev.xcrafttm.hostlet.ui.detail

import android.content.Context
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.xcrafttm.hostlet.R
import dev.xcrafttm.hostlet.ServerRoute
import dev.xcrafttm.hostlet.data.ServerDao
import dev.xcrafttm.hostlet.servers.Connector
import dev.xcrafttm.hostlet.servers.Pumpkin
import dev.xcrafttm.hostlet.servers.ServerManager
import dev.xcrafttm.hostlet.ui.common.Choice
import dev.xcrafttm.hostlet.ui.common.GroupSwitch
import dev.xcrafttm.hostlet.ui.common.Grouped
import dev.xcrafttm.hostlet.ui.common.Tone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

/** Proxy flavour handled by [ProxyTab]. */
enum class ProxyKind { Velocity, Bungee }

/** The settings of `velocity.toml` or BungeeCord/Waterfall `config.yml` people change most. */
data class ProxyUi(
    /** False until the proxy has started once and written its config. */
    val exists: Boolean = false,
    val kind: ProxyKind = ProxyKind.Velocity,
    val motd: String = "", val maxPlayers: String = "", val onlineMode: Boolean = true, val forceKey: Boolean = true,
    val kickExisting: Boolean = false, val logAddresses: Boolean = true,
    /** BungeeCord/Waterfall `ip_forward`. */
    val ipForward: Boolean = true,
    /** Older Velocity: one setting (DISABLED, DESCRIPTION, MODS, ALL). Null when the config has the section instead. */
    val pingPassthrough: String? = null,
    /** Newer Velocity: what the server list takes from the servers behind the proxy, part by part. */
    val pass: Set<String> = emptySet(),
    /** The servers behind the proxy (name to address) and the order players are sent to them. */
    val servers: List<Pair<String, String>> = emptyList(), val order: List<String> = emptyList(),
    val saved: Boolean = false,
)

/** Pure read/write helpers for Velocity `velocity.toml` and BungeeCord/Waterfall `config.yml`. */
object ProxyConfigCodec {
    val PASS = listOf("description", "favicon", "players", "version", "modinfo")

    fun loadVelocity(file: File): ProxyUi {
        if (!file.isFile) return ProxyUi(kind = ProxyKind.Velocity)
        fun top(key: String) = Pumpkin.read(file, "", key)
        val lines = file.readLines()
        val start = lines.indexOfFirst { it.trim() == "[servers]" }
        val section = if (start < 0) emptyList() else lines.drop(start + 1).takeWhile { !it.trimStart().startsWith("[") || it.contains('=') }
        val servers = section.map { it.trim() }.filter { '=' in it && !it.startsWith("#") && !it.startsWith("try") }
            .map { it.substringBefore('=').trim().trim('"') to it.substringAfter('=').trim().trim('"') }
        val order = Regex("\"([^\"]+)\"").findAll(section.joinToString(" ").substringAfter("try", "").substringBefore("]")).map { it.groupValues[1] }.toList()
        return ProxyUi(
            exists = true, kind = ProxyKind.Velocity, motd = top("motd").orEmpty(), maxPlayers = top("show-max-players").orEmpty(),
            onlineMode = top("online-mode") != "false", forceKey = top("force-key-authentication") != "false",
            kickExisting = top("kick-existing-players") == "true", logAddresses = top("enable-player-address-logging") != "false",
            pingPassthrough = if (lines.any { it.trim() == "[ping-passthrough]" }) null else top("ping-passthrough")?.uppercase() ?: "DISABLED",
            pass = PASS.filter { Pumpkin.read(file, "ping-passthrough", it) == "true" }.toSet(),
            servers = servers, order = order,
        )
    }

    fun saveVelocity(file: File, u: ProxyUi) {
        val top = buildMap {
            put("motd", Pumpkin.quote(u.motd)); put("show-max-players", (u.maxPlayers.toIntOrNull() ?: 500).toString())
            put("online-mode", u.onlineMode.toString()); put("force-key-authentication", u.forceKey.toString())
            put("kick-existing-players", u.kickExisting.toString()); put("enable-player-address-logging", u.logAddresses.toString())
            if (u.pingPassthrough != null) put("ping-passthrough", Pumpkin.quote(u.pingPassthrough))
        }
        Pumpkin.configure(file, if (u.pingPassthrough != null) mapOf("" to top) else mapOf("" to top, "ping-passthrough" to PASS.associateWith { (it in u.pass).toString() }))
    }

    fun loadBungee(file: File): ProxyUi {
        if (!file.isFile) return ProxyUi(kind = ProxyKind.Bungee)
        val lines = file.readLines()
        if (lines.none { it.trimEnd() == "servers:" }) return ProxyUi(kind = ProxyKind.Bungee)

        fun unquote(v: String) = v.trim().removeSurrounding("'").removeSurrounding("\"").replace("''", "'")
        fun topVal(key: String): String? =
            lines.firstOrNull { !it.startsWith(" ") && it.trimStart().startsWith("$key:") }?.substringAfter(':')?.let(::unquote)

        // First listener's motd, max_players, priorities
        var motd = ""
        var maxPlayers = ""
        val order = mutableListOf<String>()
        val listStart = lines.indexOfFirst { it.trimEnd() == "listeners:" }
        if (listStart >= 0) {
            var i = listStart + 1
            var inPrio = false
            var prioIndent = 0
            while (i < lines.size && (lines[i].startsWith(" ") || lines[i].startsWith("-") || lines[i].isBlank())) {
                val t = lines[i].trim()
                val indent = lines[i].takeWhile { it == ' ' }.length
                if (inPrio) {
                    if (t.startsWith("-") && indent >= prioIndent) {
                        order += unquote(t.removePrefix("-"))
                        i++; continue
                    } else if (t.isNotEmpty()) {
                        inPrio = false
                    }
                }
                when {
                    t.startsWith("motd:") && motd.isEmpty() -> motd = unquote(t.substringAfter(':'))
                    t.startsWith("max_players:") && maxPlayers.isEmpty() -> maxPlayers = unquote(t.substringAfter(':'))
                    t == "priorities:" -> { inPrio = true; prioIndent = indent }
                }
                i++
            }
        }

        // Top-level `servers:` entries
        val servers = mutableListOf<Pair<String, String>>()
        val srvStart = lines.indexOfFirst { it.trimEnd() == "servers:" }
        if (srvStart >= 0) {
            var i = srvStart + 1
            var current: String? = null
            while (i < lines.size && (lines[i].startsWith(" ") || lines[i].isBlank())) {
                val raw = lines[i]
                val indent = raw.takeWhile { it == ' ' }.length
                val t = raw.trim()
                if (t.isNotEmpty() && !t.startsWith("#")) {
                    if (indent == 2 && t.endsWith(":")) {
                        current = t.removeSuffix(":").trim()
                    } else if (indent >= 4 && t.startsWith("address:") && current != null) {
                        servers += current to unquote(t.substringAfter(':'))
                    }
                }
                i++
            }
        }

        return ProxyUi(
            exists = true,
            kind = ProxyKind.Bungee,
            motd = motd,
            maxPlayers = maxPlayers,
            onlineMode = topVal("online_mode") != "false",
            ipForward = topVal("ip_forward") == "true",
            logAddresses = topVal("log_pings") != "false",
            servers = servers,
            order = order,
        )
    }

    fun saveBungee(file: File, u: ProxyUi) {
        if (!file.isFile) return
        val lines = file.readLines().toMutableList()
        fun setTop(key: String, value: String) {
            val idx = lines.indexOfFirst { !it.startsWith(" ") && it.trimStart().startsWith("$key:") }
            if (idx >= 0) lines[idx] = "$key: $value" else lines += "$key: $value"
        }
        setTop("online_mode", u.onlineMode.toString())
        setTop("ip_forward", u.ipForward.toString())
        setTop("log_pings", u.logAddresses.toString())

        val listStart = lines.indexOfFirst { it.trimEnd() == "listeners:" }
        if (listStart >= 0) {
            val escapedMotd = "'${u.motd.replace("'", "''")}'"
            val max = (u.maxPlayers.toIntOrNull() ?: 100).toString()
            var setMotd = false
            var setMax = false
            var i = listStart + 1
            while (i < lines.size && (lines[i].startsWith(" ") || lines[i].startsWith("-") || lines[i].isBlank())) {
                val trimmed = lines[i].trimStart()
                val indent = lines[i].takeWhile { it == ' ' }
                if (!setMotd && trimmed.startsWith("motd:")) {
                    lines[i] = "${indent}motd: $escapedMotd"; setMotd = true
                } else if (!setMax && trimmed.startsWith("max_players:")) {
                    lines[i] = "${indent}max_players: $max"; setMax = true
                }
                i++
            }
        }
        file.writeText(lines.joinToString("\n", postfix = "\n"))
    }
}

@HiltViewModel
class ProxyViewModel @Inject constructor(
    savedState: SavedStateHandle,
    @ApplicationContext context: Context,
    private val dao: ServerDao,
    private val manager: ServerManager,
) : ViewModel() {
    private val id = savedState.toRoute<ServerRoute>().id
    private val dir = File(context.filesDir, "servers/$id")
    private val _ui = MutableStateFlow(ProxyUi())
    val ui: StateFlow<ProxyUi> = _ui
    private var loaded = ProxyUi()

    init { load() }

    fun load() = viewModelScope.launch {
        val software = dao.get(id)?.software.orEmpty()
        val kind = if (Connector.isBungee(software)) ProxyKind.Bungee else ProxyKind.Velocity
        val read = withContext(Dispatchers.IO) {
            when (kind) {
                ProxyKind.Bungee -> ProxyConfigCodec.loadBungee(File(dir, "config.yml"))
                ProxyKind.Velocity -> ProxyConfigCodec.loadVelocity(File(dir, "velocity.toml"))
            }
        }
        loaded = read
        _ui.value = read
    }

    fun update(f: (ProxyUi) -> ProxyUi) = _ui.update { f(it).copy(saved = false) }
    val changed: Boolean get() = _ui.value.copy(saved = false) != loaded.copy(saved = false)

    fun save() = viewModelScope.launch {
        val u = _ui.value
        withContext(Dispatchers.IO) {
            when (u.kind) {
                ProxyKind.Bungee -> ProxyConfigCodec.saveBungee(File(dir, "config.yml"), u)
                ProxyKind.Velocity -> ProxyConfigCodec.saveVelocity(File(dir, "velocity.toml"), u)
            }
        }
        if (manager.isRunning(id)) manager.markRestartNeeded(id)
        loaded = u
        _ui.update { it.copy(saved = true) }
    }

    companion object {
        val PASS = ProxyConfigCodec.PASS
    }
}

/** A proxy's own "game" tab: what players see in the server list, who may join, where they land. */
@Composable
internal fun ProxyTab(running: Boolean, vm: ProxyViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    if (!ui.exists) {
        Text(stringResource(R.string.proxy_first_start), modifier = Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    Column(Modifier.fillMaxSize().imePadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Grouped(title = stringResource(R.string.proxy_list)) {
                row {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = ui.motd, onValueChange = { v -> vm.update { it.copy(motd = v.take(200)) } }, modifier = Modifier.fillMaxWidth(),
                            label = { Text(stringResource(R.string.game_motd)) }, supportingText = { Text(stringResource(R.string.proxy_motd_help)) },
                        )
                        OutlinedTextField(
                            value = ui.maxPlayers, onValueChange = { v -> vm.update { it.copy(maxPlayers = v.filter(Char::isDigit).take(6)) } }, singleLine = true,
                            label = { Text(stringResource(R.string.proxy_max_players)) }, supportingText = { Text(stringResource(R.string.proxy_max_players_help)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                if (ui.kind == ProxyKind.Velocity) {
                    row {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(stringResource(R.string.proxy_ping), style = MaterialTheme.typography.titleSmall)
                            val single = ui.pingPassthrough
                            if (single != null) {
                                val opts = listOf("DISABLED" to R.string.proxy_ping_off, "DESCRIPTION" to R.string.proxy_ping_description, "MODS" to R.string.proxy_ping_mods, "ALL" to R.string.proxy_ping_all)
                                Choice(opts.map { it.first }, single, { v -> stringResource(opts.first { it.first == v }.second) }) { value ->
                                    vm.update { it.copy(pingPassthrough = value) }
                                }
                            } else {
                                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf("description" to R.string.proxy_ping_description, "favicon" to R.string.proxy_ping_icon, "players" to R.string.proxy_ping_players, "version" to R.string.proxy_ping_version, "modinfo" to R.string.proxy_ping_mods).forEach { (key, label) ->
                                        FilterChip(selected = key in ui.pass, onClick = { vm.update { it.copy(pass = if (key in it.pass) it.pass - key else it.pass + key) } }, label = { Text(stringResource(label)) })
                                    }
                                }
                            }
                            Text(stringResource(R.string.proxy_ping_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            Grouped(title = stringResource(R.string.game_who)) {
                row { GroupSwitch(stringResource(R.string.game_online), stringResource(R.string.game_online_help), ui.onlineMode, icon = Icons.Rounded.VerifiedUser, tone = Tone.Primary) { v -> vm.update { it.copy(onlineMode = v) } } }
                if (ui.kind == ProxyKind.Velocity) {
                    row { GroupSwitch(stringResource(R.string.proxy_force_key), stringResource(R.string.proxy_force_key_help), ui.forceKey, icon = Icons.Rounded.Key, tone = Tone.Secondary) { v -> vm.update { it.copy(forceKey = v) } } }
                    row { GroupSwitch(stringResource(R.string.proxy_kick_existing), stringResource(R.string.proxy_kick_existing_help), ui.kickExisting, icon = Icons.AutoMirrored.Rounded.Logout, tone = Tone.Tertiary) { v -> vm.update { it.copy(kickExisting = v) } } }
                } else {
                    row { GroupSwitch(stringResource(R.string.proxy_ip_forward), stringResource(R.string.proxy_ip_forward_help), ui.ipForward, icon = Icons.Rounded.Hub, tone = Tone.Secondary) { v -> vm.update { it.copy(ipForward = v) } } }
                }
                row { GroupSwitch(stringResource(R.string.proxy_log_addresses), stringResource(R.string.proxy_log_addresses_help), ui.logAddresses, icon = Icons.Rounded.Public, tone = Tone.Secondary) { v -> vm.update { it.copy(logAddresses = v) } } }
            }
            Grouped(title = stringResource(R.string.proxy_servers)) {
                if (ui.servers.isEmpty()) row {
                    Text(stringResource(R.string.proxy_servers_none), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
                }
                ui.servers.forEach { (name, address) ->
                    row {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
                            val place = ui.order.indexOf(name)
                            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                            Text(if (place >= 0) stringResource(R.string.proxy_server_place, address, place + 1) else address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                row {
                    Text(stringResource(R.string.proxy_servers_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
                }
            }
            if (ui.saved) Text(stringResource(if (running) R.string.saved_restart else R.string.saved), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
        if (vm.changed) Button(onClick = vm::save, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) { Text(stringResource(R.string.save)) }
    }
}
