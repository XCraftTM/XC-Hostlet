package dev.xcrafttm.hostlet.ui.system

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.xcrafttm.hostlet.R
import dev.xcrafttm.hostlet.servers.SystemMonitor
import dev.xcrafttm.hostlet.servers.SystemSnapshot
import dev.xcrafttm.hostlet.ui.common.formatMb
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SystemViewModel @Inject constructor(private val monitor: SystemMonitor, private val dashboard: dev.xcrafttm.hostlet.web.Dashboard) : ViewModel() {
    private val _storage = kotlinx.coroutines.flow.MutableStateFlow<dev.xcrafttm.hostlet.servers.StorageUse?>(null)
    val storage: StateFlow<dev.xcrafttm.hostlet.servers.StorageUse?> = _storage
    fun loadStorage() = viewModelScope.launch { _storage.value = runCatching { monitor.storage() }.getOrNull() }
    fun cleanUp() = viewModelScope.launch { runCatching { monitor.cleanUp() }; loadStorage() }

    val dashboardState = dashboard.state
    fun setDashboard(on: Boolean) = dashboard.setEnabled(on)
    fun refreshDashboard() = dashboard.refreshAddresses()

    val snapshot: StateFlow<SystemSnapshot?> = monitor.snapshots.stateIn(viewModelScope, SharingStarted.WhileSubscribed(2_000), monitor.last)
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1L shl 30 -> "%.1f GB".format(bytes / (1L shl 30).toFloat())
    bytes >= 1L shl 20 -> "%d MB".format(bytes shr 20)
    else -> "%d KB".format(bytes shr 10)
}

/** A bar of [parts] (fraction of the width, colour) on a track. */
@Composable
private fun Bar(parts: List<Pair<Float, Color>>, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
        parts.forEach { (fraction, color) -> if (fraction > 0.001f) Box(Modifier.weight(fraction).fillMaxHeight().background(color)) }
        val rest = 1f - parts.sumOf { it.first.toDouble() }.toFloat()
        if (rest > 0.001f) Spacer(Modifier.weight(rest))
    }
}

@Composable
private fun memoryParts(s: SystemSnapshot): List<Pair<Float, Color>> {
    val total = s.totalMb.coerceAtLeast(1).toFloat()
    return listOf(
        s.serversMb / total to MaterialTheme.colorScheme.primary,
        (s.usedMb - s.serversMb) / total to MaterialTheme.colorScheme.outline,
    )
}

/** The summary on the start page; a tap opens [SystemScreen]. */
@Composable
fun SystemCard(onOpen: () -> Unit, vm: SystemViewModel = hiltViewModel()) {
    val snapshot by vm.snapshot.collectAsStateWithLifecycle()
    val s = snapshot ?: return
    androidx.compose.material3.Surface(onClick = onOpen, color = MaterialTheme.colorScheme.surfaceContainerLow, shape = dev.xcrafttm.hostlet.ui.common.Expressive.Card, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Memory, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.system_title), style = MaterialTheme.typography.titleMedium)
            }
            s.cpuPercent?.let { cpu ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("CPU", Modifier.width(44.dp), style = MaterialTheme.typography.labelLarge)
                    Bar(listOf(cpu / 100f to MaterialTheme.colorScheme.primary), Modifier.weight(1f))
                    Text("${cpu.toInt()} %", Modifier.width(148.dp).padding(start = 12.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("RAM", Modifier.width(44.dp), style = MaterialTheme.typography.labelLarge)
                Bar(memoryParts(s), Modifier.weight(1f))
                Text("${formatMb(s.usedMb)} / ${formatMb(s.totalMb)}", Modifier.width(148.dp).padding(start = 12.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
            Text(
                if (s.servers.isEmpty()) stringResource(R.string.system_free, formatMb(s.availableMb))
                else stringResource(R.string.system_free_servers, formatMb(s.availableMb), formatMb(s.serversMb)),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Legend(color: Color, label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(color, CircleShape))
        Spacer(Modifier.width(10.dp))
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SystemScreen(onBack: () -> Unit, vm: SystemViewModel = hiltViewModel()) {
    val snapshot by vm.snapshot.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.system_title)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
            )
        },
    ) { pad ->
        val s = snapshot ?: return@Scaffold
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            dev.xcrafttm.hostlet.ui.common.HCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val cores = s.cores
                    val cpu = s.cpuPercent
                    Row {
                        Text(stringResource(R.string.system_cpu), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        if (cpu != null) Text("${cpu.toInt()} %", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    if (cores == null || cpu == null) {
                        Text(stringResource(R.string.system_cpu_hidden), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        Bar(listOf(cpu / 100f to MaterialTheme.colorScheme.primary))
                        // One column per core.
                        Row(Modifier.fillMaxWidth().height(96.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            cores.forEach { load ->
                                Box(
                                    Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                    contentAlignment = Alignment.BottomCenter,
                                ) {
                                    Box(Modifier.fillMaxWidth().fillMaxHeight((load / 100f).coerceIn(0.02f, 1f)).background(MaterialTheme.colorScheme.primary))
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            cores.forEachIndexed { i, load ->
                                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("${load.toInt()}%", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                    Text("${i + 1}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                        Text(stringResource(R.string.system_cpu_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            dev.xcrafttm.hostlet.ui.common.HCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row {
                        Text(stringResource(R.string.system_memory), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        Text("${formatMb(s.usedMb)} / ${formatMb(s.totalMb)}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    Bar(memoryParts(s))
                    Legend(MaterialTheme.colorScheme.primary, stringResource(R.string.system_memory_servers), formatMb(s.serversMb))
                    Legend(MaterialTheme.colorScheme.outline, stringResource(R.string.system_memory_other), formatMb(s.usedMb - s.serversMb))
                    Legend(MaterialTheme.colorScheme.surfaceContainerHighest, stringResource(R.string.system_memory_free), formatMb(s.availableMb))
                }
            }
            val storage by vm.storage.collectAsStateWithLifecycle()
            androidx.compose.runtime.LaunchedEffect(Unit) { vm.loadStorage() }
            storage?.let { use ->
                dev.xcrafttm.hostlet.ui.common.HCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row {
                            Text(stringResource(R.string.storage_title), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            Text(stringResource(R.string.system_free, formatBytes(use.freeBytes)), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        }
                        Bar(listOf(((use.totalBytes - use.freeBytes).toFloat() / use.totalBytes.coerceAtLeast(1)).coerceIn(0f, 1f) to MaterialTheme.colorScheme.outline))
                        use.servers.forEach { s ->
                            Row {
                                Text(s.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    formatBytes(s.filesBytes) + if (s.backupBytes > 0) " + " + stringResource(R.string.storage_backups, formatBytes(s.backupBytes)) else "",
                                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (use.clearableBytes > 0) androidx.compose.material3.TextButton(onClick = vm::cleanUp) { Text(stringResource(R.string.storage_clean, formatBytes(use.clearableBytes))) }
                    }
                }
            }
            val web by vm.dashboardState.collectAsStateWithLifecycle()
            androidx.compose.runtime.LaunchedEffect(Unit) { vm.refreshDashboard() }
            dev.xcrafttm.hostlet.ui.common.HCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().toggleable(web.enabled, role = androidx.compose.ui.semantics.Role.Switch, onValueChange = vm::setDashboard)) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.web_title), style = MaterialTheme.typography.titleMedium)
                            Text(stringResource(R.string.web_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.width(12.dp))
                        androidx.compose.material3.Switch(checked = web.enabled, onCheckedChange = null)
                    }
                    if (web.enabled) {
                        if (web.addresses.isEmpty()) Text(stringResource(R.string.no_network), style = MaterialTheme.typography.bodyMedium)
                        web.addresses.forEach { ip -> androidx.compose.foundation.text.selection.SelectionContainer { Text("http://$ip:${web.port}", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary) } }
                        Text(stringResource(R.string.web_code, web.code), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.web_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            dev.xcrafttm.hostlet.ui.common.HCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.system_servers), style = MaterialTheme.typography.titleMedium)
                    if (s.servers.isEmpty()) {
                        Text(stringResource(R.string.system_servers_none), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    s.servers.forEach { u ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row {
                                Text(u.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("CPU ${u.cpuPercent.toInt()} %", style = MaterialTheme.typography.bodyMedium)
                            }
                            Bar(listOf((u.memoryMb / u.limitMb.coerceAtLeast(1).toFloat()).coerceAtMost(1f) to MaterialTheme.colorScheme.primary))
                            Text(
                                stringResource(R.string.system_server_memory, formatMb(u.memoryMb), formatMb(u.limitMb)),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
