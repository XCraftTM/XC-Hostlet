package dev.xcrafttm.hostlet.spike

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import dev.xcrafttm.hostlet.server.JvmFlagPreset
import dev.xcrafttm.hostlet.server.ServerState

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SpikeScreen(vm: SpikeViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val state by vm.server.state.collectAsStateWithLifecycle()
    val console by vm.server.console.collectAsStateWithLifecycle()
    val running = state != ServerState.Stopped && state != ServerState.Crashed

    Scaffold(topBar = { TopAppBar(title = { Text("XC Hostlet · Runtime test") }) }) { pad ->
        Column(
            Modifier.padding(pad).padding(horizontal = 16.dp).fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                listOf("PAPER", "VANILLA", "FABRIC", "PURPUR").forEach { s ->
                    ToggleButton(checked = ui.software == s, onCheckedChange = { vm.setSoftware(s) }, enabled = !running) {
                        Text(s.lowercase().replaceFirstChar { it.uppercase() })
                    }
                }
            }
            OutlinedTextField(
                value = ui.version, onValueChange = vm::setVersion, enabled = !running,
                label = { Text("Version (empty = newest release)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            Text("RAM: ${ui.memoryMb} MB", style = MaterialTheme.typography.labelLarge)
            Slider(
                value = ui.memoryMb.toFloat(), onValueChange = { vm.setMemory((it / 256).toInt() * 256) },
                valueRange = 512f..4096f, enabled = !running,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                JvmFlagPreset.entries.forEach { p ->
                    ToggleButton(checked = ui.preset == p, onCheckedChange = { vm.setPreset(p) }, enabled = !running) { Text(p.label) }
                }
            }
            OutlinedTextField(
                value = ui.customFlags, onValueChange = vm::setCustomFlags, enabled = !running, singleLine = true,
                label = { Text("Custom JVM flags") }, modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = ui.serverArgs, onValueChange = vm::setServerArgs, enabled = !running, singleLine = true,
                    label = { Text("Server arguments") }, modifier = Modifier.weight(2f),
                )
                OutlinedTextField(
                    value = ui.stopCommand, onValueChange = vm::setStopCommand, singleLine = true,
                    label = { Text("Stop (^C = SIGINT)") }, modifier = Modifier.weight(1f),
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.toggleable(value = ui.eula, enabled = !running, role = Role.Checkbox, onValueChange = vm::setEula),
            ) {
                Checkbox(checked = ui.eula, onCheckedChange = null, enabled = !running)
                Text("I accept the Minecraft EULA (aka.ms/MinecraftEULA)", style = MaterialTheme.typography.bodyMedium)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(onClick = vm::install, enabled = ui.busy == null && !running) { Text("Install") }
                Button(onClick = vm::start, enabled = ui.busy == null && !running && ui.installed != null && ui.eula) { Text("Start") }
                FilledTonalButton(onClick = vm::stop, enabled = running) { Text("Stop") }
                OutlinedButton(onClick = vm::netCheck, enabled = ui.busy == null && ui.installed != null) { Text("Net check") }
                if (ui.busy != null || state == ServerState.Starting || state == ServerState.Stopping) LoadingIndicator()
            }
            Text(
                buildString {
                    append("State: $state")
                    ui.installed?.let { append(" · $it · Java ${ui.javaMajor}") }
                    if (vm.lanAddresses.isNotEmpty()) append("\nLAN: ${vm.lanAddresses.joinToString { "$it:25565" }}")
                    ui.busy?.let { append("\n$it") }
                },
                style = MaterialTheme.typography.bodySmall,
            )
            if (ui.netChecks.isNotEmpty()) {
                Text(
                    "Net check: ${ui.netChecks.count { it.ok }}/${ui.netChecks.size} OK" +
                        ui.netChecks.filter { !it.ok }.joinToString("") { "\n✗ ${it.name} ${it.host} ${it.detail}" },
                    style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, fontSize = 10.sp, lineHeight = 12.sp,
                )
            }
            ui.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }

            val list = rememberLazyListState()
            LaunchedEffect(console.size) { if (console.isNotEmpty()) list.scrollToItem(console.lastIndex) }
            LazyColumn(
                state = list,
                modifier = Modifier.weight(1f).fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(16.dp))
                    .padding(8.dp),
            ) {
                items(console) { Text(it, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 13.sp) }
            }
            var cmd by remember { mutableStateOf("") }
            OutlinedTextField(
                value = cmd, onValueChange = { cmd = it }, enabled = running, singleLine = true,
                label = { Text("Command") }, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { if (cmd.isNotBlank()) { vm.send(cmd); cmd = "" } }),
            )
        }
    }
}
