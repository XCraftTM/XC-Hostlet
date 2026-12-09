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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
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
import dev.xcrafttm.hostlet.servers.Pumpkin
import dev.xcrafttm.hostlet.ServerRoute
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

/** The settings of `velocity.toml` people change most. */
data class ProxyUi(
    /** False until the proxy has started once and written its config. */
    val exists: Boolean = false,
    val motd: String = "", val maxPlayers: String = "", val onlineMode: Boolean = true, val forceKey: Boolean = true,
    val kickExisting: Boolean = false, val logAddresses: Boolean = true,
    /** Older Velocity: one setting (DISABLED, DESCRIPTION, MODS, ALL). Null when the config has the section instead. */
    val pingPassthrough: String? = null,
    /** Newer Velocity: what the server list takes from the servers behind the proxy, part by part. */
    val pass: Set<String> = emptySet(),
    /** The servers behind the proxy (name to address) and the order players are sent to them. */
    val servers: List<Pair<String, String>> = emptyList(), val order: List<String> = emptyList(),
    val saved: Boolean = false,
)

@HiltViewModel
class ProxyViewModel @Inject constructor(savedState: SavedStateHandle, @ApplicationContext context: Context) : ViewModel() {
    private val file = File(context.filesDir, "servers/${savedState.toRoute<ServerRoute>().id}/velocity.toml")
    private val _ui = MutableStateFlow(ProxyUi())
    val ui: StateFlow<ProxyUi> = _ui
    private var loaded = ProxyUi()

    init { load() }

    fun load() = viewModelScope.launch {
        val read = withContext(Dispatchers.IO) {
            if (!file.isFile) return@withContext ProxyUi()
            fun top(key: String) = Pumpkin.read(file, "", key)
            // "[servers]" holds name = "address" lines and the order as try = ["a", "b"].
            val lines = file.readLines()
            val start = lines.indexOfFirst { it.trim() == "[servers]" }
            val section = if (start < 0) emptyList() else lines.drop(start + 1).takeWhile { !it.trimStart().startsWith("[") || it.contains('=') }
            val servers = section.map { it.trim() }.filter { '=' in it && !it.startsWith("#") && !it.startsWith("try") }
                .map { it.substringBefore('=').trim().trim('"') to it.substringAfter('=').trim().trim('"') }
            val order = Regex("\"([^\"]+)\"").findAll(section.joinToString(" ").substringAfter("try", "").substringBefore("]")).map { it.groupValues[1] }.toList()
            ProxyUi(
                exists = true, motd = top("motd").orEmpty(), maxPlayers = top("show-max-players").orEmpty(),
                onlineMode = top("online-mode") != "false", forceKey = top("force-key-authentication") != "false",
                kickExisting = top("kick-existing-players") == "true", logAddresses = top("enable-player-address-logging") != "false",
                // The section replaced the single setting; a config has one or the other.
                pingPassthrough = if (lines.any { it.trim() == "[ping-passthrough]" }) null else top("ping-passthrough")?.uppercase() ?: "DISABLED",
                pass = PASS.filter { Pumpkin.read(file, "ping-passthrough", it) == "true" }.toSet(),
                servers = servers, order = order,
            )
        }
        loaded = read
        _ui.value = read
    }

    fun update(f: (ProxyUi) -> ProxyUi) = _ui.update { f(it).copy(saved = false) }
    val changed: Boolean get() = _ui.value.copy(saved = false) != loaded.copy(saved = false)

    fun save() = viewModelScope.launch {
        val u = _ui.value
        withContext(Dispatchers.IO) {
            val top = buildMap {
                put("motd", Pumpkin.quote(u.motd)); put("show-max-players", (u.maxPlayers.toIntOrNull() ?: 500).toString())
                put("online-mode", u.onlineMode.toString()); put("force-key-authentication", u.forceKey.toString())
                put("kick-existing-players", u.kickExisting.toString()); put("enable-player-address-logging", u.logAddresses.toString())
                if (u.pingPassthrough != null) put("ping-passthrough", Pumpkin.quote(u.pingPassthrough))
            }
            Pumpkin.configure(file, if (u.pingPassthrough != null) mapOf("" to top) else mapOf("" to top, "ping-passthrough" to PASS.associateWith { (it in u.pass).toString() }))
        }
        loaded = u
        _ui.update { it.copy(saved = true) }
    }

    companion object {
        /** The parts of the newer `[ping-passthrough]` section. */
        val PASS = listOf("description", "favicon", "players", "version", "modinfo")
    }
}

@Composable
private fun Toggle(title: Int, help: Int, on: Boolean, set: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = set).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = on, onCheckedChange = null)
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
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            dev.xcrafttm.hostlet.ui.common.HCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.proxy_list), style = MaterialTheme.typography.titleSmall)
                    OutlinedTextField(
                        value = ui.motd, onValueChange = { v -> vm.update { it.copy(motd = v.take(200)) } }, modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.game_motd)) }, supportingText = { Text(stringResource(R.string.proxy_motd_help)) },
                    )
                    OutlinedTextField(
                        value = ui.maxPlayers, onValueChange = { v -> vm.update { it.copy(maxPlayers = v.filter(Char::isDigit).take(6)) } }, singleLine = true,
                        label = { Text(stringResource(R.string.proxy_max_players)) }, supportingText = { Text(stringResource(R.string.proxy_max_players_help)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(),
                    )
                    Text(stringResource(R.string.proxy_ping), style = MaterialTheme.typography.titleSmall)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val single = ui.pingPassthrough
                        if (single != null) {
                            listOf("DISABLED" to R.string.proxy_ping_off, "DESCRIPTION" to R.string.proxy_ping_description, "MODS" to R.string.proxy_ping_mods, "ALL" to R.string.proxy_ping_all).forEach { (value, label) ->
                                FilterChip(selected = single == value, onClick = { vm.update { it.copy(pingPassthrough = value) } }, label = { Text(stringResource(label)) })
                            }
                        } else {
                            listOf("description" to R.string.proxy_ping_description, "favicon" to R.string.proxy_ping_icon, "players" to R.string.proxy_ping_players, "version" to R.string.proxy_ping_version, "modinfo" to R.string.proxy_ping_mods).forEach { (key, label) ->
                                FilterChip(selected = key in ui.pass, onClick = { vm.update { it.copy(pass = if (key in it.pass) it.pass - key else it.pass + key) } }, label = { Text(stringResource(label)) })
                            }
                        }
                    }
                    Text(stringResource(R.string.proxy_ping_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            dev.xcrafttm.hostlet.ui.common.HCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text(stringResource(R.string.game_who), style = MaterialTheme.typography.titleSmall)
                    Toggle(R.string.game_online, R.string.game_online_help, ui.onlineMode) { v -> vm.update { it.copy(onlineMode = v) } }
                    Toggle(R.string.proxy_force_key, R.string.proxy_force_key_help, ui.forceKey) { v -> vm.update { it.copy(forceKey = v) } }
                    Toggle(R.string.proxy_kick_existing, R.string.proxy_kick_existing_help, ui.kickExisting) { v -> vm.update { it.copy(kickExisting = v) } }
                    Toggle(R.string.proxy_log_addresses, R.string.proxy_log_addresses_help, ui.logAddresses) { v -> vm.update { it.copy(logAddresses = v) } }
                }
            }
            dev.xcrafttm.hostlet.ui.common.HCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.proxy_servers), style = MaterialTheme.typography.titleSmall)
                    if (ui.servers.isEmpty()) Text(stringResource(R.string.proxy_servers_none), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    ui.servers.forEach { (name, address) ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                            val place = ui.order.indexOf(name)
                            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            Text(if (place >= 0) stringResource(R.string.proxy_server_place, address, place + 1) else address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Text(stringResource(R.string.proxy_servers_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (ui.saved) Text(stringResource(if (running) R.string.saved_restart else R.string.saved), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
        if (vm.changed) Button(onClick = vm::save, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) { Text(stringResource(R.string.save)) }
    }
}
