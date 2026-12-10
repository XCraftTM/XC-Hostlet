package dev.xcrafttm.hostlet.ui.detail

import android.content.ClipData
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.xcrafttm.hostlet.R
import dev.xcrafttm.hostlet.data.ServerEntity
import dev.xcrafttm.hostlet.servers.Apps
import dev.xcrafttm.hostlet.tunnel.Gateway
import dev.xcrafttm.hostlet.tunnel.GatewayConfig
import dev.xcrafttm.hostlet.ui.common.GroupRow
import dev.xcrafttm.hostlet.ui.common.GroupScope
import dev.xcrafttm.hostlet.ui.common.GroupSwitch
import dev.xcrafttm.hostlet.ui.common.Grouped
import dev.xcrafttm.hostlet.ui.common.IconBadge
import dev.xcrafttm.hostlet.ui.common.StatePill
import dev.xcrafttm.hostlet.ui.common.Tone
import kotlinx.coroutines.launch

@Composable
private fun CopyRow(text: String, modifier: Modifier = Modifier) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth().clickable { scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("address", text))) } }.padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Text(text, style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f))
        Icon(Icons.Rounded.ContentCopy, stringResource(R.string.copied), tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
internal fun NetworkTab(vm: ServerDetailViewModel, s: ServerEntity, running: Boolean, onFeatures: () -> Unit = {}) {
    val addresses = remember(running) { vm.lanAddresses() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Grouped(title = stringResource(R.string.lan_address)) {
            if (addresses.isEmpty()) row {
                Text(stringResource(R.string.no_network), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
            } else {
                addresses.forEach { ip ->
                    row { CopyRow(if (s.port == 25565) ip else "$ip:${s.port}") }
                }
            }
            row {
                Text(stringResource(R.string.lan_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
            }
        }
        GatewayAddress(vm, s, running)
        // Features sheet shortcut + active Bedrock / Voice Chat connection info.
        if (!Apps.isApp(s.software)) {
            Grouped(title = stringResource(R.string.features_title)) {
                row(onClick = onFeatures) {
                    GroupRow(
                        Icons.Rounded.Extension,
                        stringResource(R.string.network_features_manage),
                        stringResource(R.string.network_features_help),
                        tone = Tone.Tertiary,
                        trailing = { Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                    )
                }
                if ((s.bedrock && vm.bedrockSupported(s)) || (s.voiceChat && vm.voiceSupported(s))) {
                    networkAddonRows(vm, s, running, switches = false)
                }
            }
        }
    }
}

/** Bedrock cross-play and voice chat rows inside a [Grouped] block. */
internal fun GroupScope.networkAddonRows(
    vm: ServerDetailViewModel,
    s: ServerEntity,
    running: Boolean,
    switches: Boolean = true,
) {
    if (vm.bedrockSupported(s) && (switches || s.bedrock)) {
        row {
            val tunnels by vm.gatewayTunnels.collectAsStateWithLifecycle()
            val t = s.gatewayName?.let { tunnels[it] }
            Column {
                if (switches) {
                    GroupSwitch(
                        stringResource(R.string.bedrock_title),
                        stringResource(if (vm.bedrockBuiltIn(s)) R.string.bedrock_help_builtin else R.string.bedrock_help),
                        s.bedrock, icon = Icons.Rounded.Devices, tone = Tone.Tertiary, onCheckedChange = vm::setBedrock,
                    )
                } else {
                    Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Rounded.Devices, tone = Tone.Tertiary, size = 32.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(R.string.bedrock_title), style = MaterialTheme.typography.titleSmall)
                    }
                }
                if (s.bedrock) {
                    val public = t?.bedrockPort
                    when {
                        !running -> Text(stringResource(R.string.addon_next_start), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp))
                        public != null && t.host != null -> {
                            CopyRow(t.host.orEmpty())
                            Text(stringResource(if (public == 19132) R.string.bedrock_port_default else R.string.bedrock_port, public), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp))
                        }
                        else -> {
                            remember(running) { vm.lanAddresses() }.firstOrNull()?.let { CopyRow(it) }
                            Text(stringResource(R.string.bedrock_port, vm.bedrockPort(s)), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 16.dp))
                            Text(stringResource(R.string.bedrock_lan_only), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 14.dp))
                        }
                    }
                }
            }
        }
    }
    if (vm.voiceSupported(s) && (switches || s.voiceChat)) {
        row {
            val tunnels by vm.gatewayTunnels.collectAsStateWithLifecycle()
            val t = s.gatewayName?.let { tunnels[it] }
            Column {
                if (switches) {
                    GroupSwitch(
                        stringResource(R.string.voice_title),
                        stringResource(if (s.proxy) R.string.voice_help_proxy else R.string.voice_help),
                        s.voiceChat, icon = Icons.Rounded.Mic, tone = Tone.Tertiary, onCheckedChange = vm::setVoiceChat,
                    )
                } else {
                    Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Rounded.Mic, tone = Tone.Tertiary, size = 32.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(R.string.voice_title), style = MaterialTheme.typography.titleSmall)
                    }
                }
                if (s.voiceChat) {
                    Text(
                        stringResource(if (!running) R.string.addon_next_start else if (t?.forwards?.containsKey(Gateway.VOICE) == true) R.string.voice_public else R.string.voice_lan),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun GatewayAddress(vm: ServerDetailViewModel, s: ServerEntity, running: Boolean) {
    val config by vm.gatewayConfig.collectAsStateWithLifecycle()
    val tunnels by vm.gatewayTunnels.collectAsStateWithLifecycle()
    var advanced by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf(false) }
    val on = s.gatewayName != null
    val suggested = remember(s.name, s.id) { Gateway.cleanName(s.name).let { if (Gateway.validName(it)) it else "server-${s.id}" } }
    val t = s.gatewayName?.let { tunnels[it] }

    Grouped(title = stringResource(R.string.network_internet)) {
        // One switch: the address comes from the server's name and can be changed afterwards.
        row {
            GroupSwitch(
                stringResource(R.string.gateway_title), stringResource(R.string.gateway_help), on,
                icon = Icons.Rounded.Public, tone = Tone.Primary,
            ) { v -> vm.setGatewayName(if (v) suggested else null) }
        }
        if (on) {
            val address = t?.address ?: "${s.gatewayName}.${config.host}"
            row {
                Column {
                    CopyRow(address)
                    Box(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
                        when {
                            t?.error != null && !t.connected -> Text(gatewayError(t.error.orEmpty()), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                            t?.connected == true -> StatePill(stringResource(R.string.gateway_online, t.players), MaterialTheme.colorScheme.primary)
                            !running -> Text(stringResource(R.string.gateway_when_running), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            else -> Text(stringResource(R.string.gateway_connecting), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            row {
                val context = LocalContext.current
                val bedrockPort = t?.bedrockPort
                val invite = stringResource(R.string.invite_text, s.name, address, s.version) +
                    if (bedrockPort != null && s.bedrock) "\n" + stringResource(R.string.invite_bedrock, t.host.orEmpty(), bedrockPort) else ""
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp)) {
                    TextButton(onClick = {
                        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, invite), null))
                    }) { Text(stringResource(R.string.invite_share)) }
                    TextButton(onClick = { rename = true }) { Text(stringResource(R.string.gateway_change)) }
                    TextButton(onClick = { advanced = true }) { Text(stringResource(R.string.advanced)) }
                }
            }
        }
    }
    if (rename) {
        var name by remember { mutableStateOf(s.gatewayName ?: suggested) }
        AlertDialog(
            onDismissRequest = { rename = false },
            title = { Text(stringResource(R.string.gateway_change)) },
            text = {
                OutlinedTextField(
                    value = name, onValueChange = { name = it.lowercase().filter { c -> c in 'a'..'z' || c in '0'..'9' || c == '-' }.take(32) },
                    singleLine = true, suffix = { Text(".${config.host}", maxLines = 1) },
                    isError = !Gateway.validName(name), supportingText = { Text(stringResource(R.string.gateway_name_rules)) },
                )
            },
            confirmButton = { TextButton(enabled = Gateway.validName(name), onClick = { vm.setGatewayName(name); rename = false }) { Text(stringResource(R.string.save)) } },
            dismissButton = { TextButton(onClick = { rename = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (advanced) {
        var host by remember { mutableStateOf(config.host) }
        var port by remember { mutableStateOf(config.controlPort.toString()) }
        var dev by remember { mutableStateOf(config.devCode) }
        AlertDialog(
            onDismissRequest = { advanced = false },
            title = { Text(stringResource(R.string.gateway_settings_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(host, { host = it.trim() }, singleLine = true, label = { Text(stringResource(R.string.gateway_host)) })
                    OutlinedTextField(port, { port = it.filter(Char::isDigit).take(5) }, singleLine = true, label = { Text(stringResource(R.string.port)) })
                    OutlinedTextField(dev, { dev = it }, singleLine = true, label = { Text(stringResource(R.string.gateway_dev_code)) })
                }
            },
            confirmButton = { TextButton(enabled = host.isNotBlank() && port.toIntOrNull() in 1..65535, onClick = { vm.setGatewayConfig(GatewayConfig(host, port.toInt(), dev)); advanced = false }) { Text(stringResource(R.string.save)) } },
            dismissButton = { TextButton(onClick = { advanced = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun gatewayError(code: String): String = when {
    code == "name_taken" -> stringResource(R.string.gateway_name_taken)
    code == "attest_required" || code.startsWith("attest_failed") -> stringResource(R.string.gateway_attest_failed)
    else -> code
}
