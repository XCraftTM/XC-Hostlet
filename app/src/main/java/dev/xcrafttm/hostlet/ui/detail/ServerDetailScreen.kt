package dev.xcrafttm.hostlet.ui.detail

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.xcrafttm.hostlet.R
import dev.xcrafttm.hostlet.data.InstallState
import dev.xcrafttm.hostlet.server.ServerState
import dev.xcrafttm.hostlet.servers.InstallProgress
import dev.xcrafttm.hostlet.tunnel.ClaimStep
import dev.xcrafttm.hostlet.ui.common.SoftwareIcon
import dev.xcrafttm.hostlet.ui.common.ansiLine
import dev.xcrafttm.hostlet.ui.common.formatMb
import dev.xcrafttm.hostlet.ui.common.stateColor
import dev.xcrafttm.hostlet.ui.common.stateLabel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ServerDetailScreen(
    onBack: () -> Unit,
    onSettings: (Long) -> Unit,
    onProperties: (Long) -> Unit,
    vm: ServerDetailViewModel = hiltViewModel(),
) {
    val server by vm.server.collectAsStateWithLifecycle()
    val state by vm.state.collectAsStateWithLifecycle()
    val console by vm.console.collectAsStateWithLifecycle()
    val install by vm.install.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val type by vm.type.collectAsStateWithLifecycle()
    val usage by vm.usage.collectAsStateWithLifecycle()
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val s = server ?: return
    val running = state == ServerState.Running || state == ServerState.Starting || state == ServerState.Stopping

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(s.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
                actions = {
                    IconButton(onClick = { onSettings(s.id) }) { Icon(Icons.Rounded.Tune, stringResource(R.string.server_settings)) }
                    IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, null) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (!s.proxy) DropdownMenuItem(
                            text = { Text("server.properties") }, leadingIcon = { Icon(Icons.Rounded.EditNote, null) },
                            enabled = s.installState == InstallState.Ready,
                            onClick = { menu = false; onProperties(s.id) },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.reinstall)) }, leadingIcon = { Icon(Icons.Rounded.Download, null) },
                            enabled = !running && s.installState != InstallState.Installing,
                            onClick = { menu = false; vm.reinstall() },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.kill)) }, leadingIcon = { Icon(Icons.Rounded.Stop, null) },
                            enabled = running, onClick = { menu = false; vm.kill() },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.delete)) }, leadingIcon = { Icon(Icons.Rounded.Delete, null) },
                            enabled = s.installState != InstallState.Installing,
                            onClick = { menu = false; confirmDelete = true },
                        )
                    }
                },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().imePadding().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SoftwareIcon(s.software, type, 48.dp)
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text("${type?.name ?: s.software} ${s.version} · ${s.buildName}", style = MaterialTheme.typography.titleSmall)
                            Text(stateLabel(state, s.installState), style = MaterialTheme.typography.labelLarge, color = stateColor(state, s.installState))
                            val u = usage
                            Text(
                                if (u != null && running) {
                                    stringResource(R.string.cpu_memory, u.first.cpuPercent.toInt(), "${formatMb(u.first.memoryMb)} / ${formatMb(s.memoryMb)}") +
                                        " · " + stringResource(R.string.uptime, formatUptime(System.currentTimeMillis() - u.second))
                                } else formatMb(s.memoryMb),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    install?.let { InstallBar(it) }
                    if (s.installState == InstallState.Failed) {
                        Text(s.installError ?: "", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        Button(onClick = vm::reinstall) { Text(stringResource(R.string.retry)) }
                    }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    if (s.installState == InstallState.Ready) {
                        Addresses(vm.lanAddresses(), s.port)
                        PublicAddress(vm, s.playitTunnelId, running)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().toggleable(s.autoRestart, role = Role.Switch, onValueChange = vm::setAutoRestart),
                        ) {
                            Text(stringResource(R.string.auto_restart), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            Switch(checked = s.autoRestart, onCheckedChange = null)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                            ToggleButton(checked = running, onCheckedChange = { if (it) vm.start() else vm.stop() }, enabled = state != ServerState.Stopping, modifier = Modifier.weight(1f)) {
                                Icon(if (running) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, null)
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(if (running) R.string.stop else R.string.start))
                            }
                            ToggleButton(checked = false, onCheckedChange = { vm.restart() }, enabled = state == ServerState.Running, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Rounded.RestartAlt, null)
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.restart))
                            }
                        }
                    }
                }
            }
            Console(console, running, Modifier.weight(1f), vm::send)
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.delete_title, s.name)) },
            text = { Text(stringResource(R.string.delete_text)) },
            confirmButton = { TextButton(onClick = { confirmDelete = false; vm.delete(); onBack() }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

private fun formatUptime(ms: Long): String {
    val m = ms / 60_000
    return if (m < 60) "${m} min" else "${m / 60} h ${m % 60} min"
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun InstallBar(p: InstallProgress) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            stringResource(
                when (p.phase) {
                    InstallProgress.Phase.Java -> R.string.install_java
                    InstallProgress.Phase.Files -> R.string.install_files
                    InstallProgress.Phase.Configure -> R.string.install_configure
                },
            ) + if (p.message.isNotBlank()) " · ${p.message}" else "",
            style = MaterialTheme.typography.bodySmall,
        )
        if (p.fraction != null) LinearWavyProgressIndicator(progress = { p.fraction }, modifier = Modifier.fillMaxWidth())
        else LinearWavyProgressIndicator(Modifier.fillMaxWidth())
    }
}

@Composable
private fun Addresses(addresses: List<String>, port: Int) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    Column {
        Text(stringResource(R.string.lan_address), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (addresses.isEmpty()) Text(stringResource(R.string.no_network), style = MaterialTheme.typography.bodyMedium)
        addresses.forEach { ip ->
            val text = if (port == 25565) ip else "$ip:$port"
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.clickable { scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("address", text))) } },
            ) {
                Text(text, style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace)
                Spacer(Modifier.width(8.dp))
                Icon(Icons.Rounded.ContentCopy, stringResource(R.string.copied), Modifier.padding(2.dp), tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun PublicAddress(vm: ServerDetailViewModel, tunnelId: String?, running: Boolean) {
    val linked by vm.playitLinked.collectAsStateWithLifecycle()
    val agent by vm.playitState.collectAsStateWithLifecycle()
    val busy by vm.publicBusy.collectAsStateWithLifecycle()
    val error by vm.publicError.collectAsStateWithLifecycle()
    val claim by vm.claim.collectAsStateWithLifecycle()
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val public = tunnelId != null

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().toggleable(public, enabled = !busy, role = Role.Switch) { on ->
                if (on && !linked) vm.linkPlayit() else vm.setPublic(on)
            },
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.public_title), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.public_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = public, onCheckedChange = null, enabled = !busy)
        }
        if (public) {
            val tunnel = agent.tunnels.firstOrNull { it.id == tunnelId }
            when {
                tunnel?.disabled != null -> Text(stringResource(R.string.public_disabled, tunnel.disabled.orEmpty()), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                tunnel != null && tunnel.address.isNotBlank() -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable { scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("address", tunnel.address))) } },
                ) {
                    Text(tunnel.address, style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace)
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.Rounded.ContentCopy, stringResource(R.string.copied), tint = MaterialTheme.colorScheme.primary)
                }
                !running -> Text(stringResource(R.string.public_starts_with_server), style = MaterialTheme.typography.bodySmall)
                agent.error != null && !agent.connected -> Text(agent.error ?: "", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                else -> Text(stringResource(R.string.public_waiting), style = MaterialTheme.typography.bodySmall)
            }
            agent.notices.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary) }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    }

    claim?.let { step -> ClaimDialog(step, onCancel = vm::cancelClaim) }
}

@Composable
private fun ClaimDialog(step: ClaimStep, onCancel: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.playit_link_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (step) {
                    is ClaimStep.Open -> {
                        Text(stringResource(R.string.playit_link_text))
                        Text(stringResource(R.string.playit_code, step.code), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.titleMedium)
                        if (step.visited) Text(stringResource(R.string.playit_waiting_accept), style = MaterialTheme.typography.bodySmall)
                    }
                    ClaimStep.Done -> Text(stringResource(R.string.playit_linked))
                    is ClaimStep.Failed -> Text(stringResource(R.string.playit_failed, step.reason), color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            when (step) {
                is ClaimStep.Open -> Button(onClick = {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(step.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }) { Text(stringResource(R.string.playit_open)) }
                else -> TextButton(onClick = onCancel) { Text(stringResource(R.string.ok)) }
            }
        },
        dismissButton = { if (step is ClaimStep.Open) TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun Console(lines: List<String>, running: Boolean, modifier: Modifier, send: (String) -> Unit) {
    Column(modifier.fillMaxWidth().navigationBarsPadding()) {
        val list = rememberLazyListState()
        LaunchedEffect(lines.size) { if (lines.isNotEmpty()) list.scrollToItem(lines.lastIndex) }
        Box(
            Modifier.weight(1f).fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.shapes.large)
                .padding(10.dp),
        ) {
            if (lines.isEmpty()) {
                Text(stringResource(R.string.console_empty), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LazyColumn(state = list) {
                itemsIndexed(lines) { _, line ->
                    Text(ansiLine(line), fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 14.sp)
                }
            }
        }
        var cmd by remember { mutableStateOf("") }
        val submit = { if (cmd.isNotBlank()) { send(cmd.trim()); cmd = "" } }
        OutlinedTextField(
            value = cmd, onValueChange = { cmd = it }, enabled = running, singleLine = true,
            placeholder = { Text(stringResource(R.string.command_hint)) },
            trailingIcon = { FilledIconButton(onClick = submit, enabled = running && cmd.isNotBlank()) { Icon(Icons.AutoMirrored.Rounded.Send, stringResource(R.string.send)) } },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { submit() }),
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        )
    }
}
