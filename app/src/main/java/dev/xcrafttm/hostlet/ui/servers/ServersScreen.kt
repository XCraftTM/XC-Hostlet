package dev.xcrafttm.hostlet.ui.servers

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.xcrafttm.hostlet.R
import dev.xcrafttm.hostlet.data.InstallState
import dev.xcrafttm.hostlet.server.ServerState
import dev.xcrafttm.hostlet.ui.common.BackgroundSetupCard
import dev.xcrafttm.hostlet.ui.common.SoftwareIcon
import dev.xcrafttm.hostlet.ui.common.stateColor
import dev.xcrafttm.hostlet.ui.common.stateLabel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ServersScreen(onCreate: () -> Unit, onOpen: (Long) -> Unit, onConnector: () -> Unit, onSystem: () -> Unit, onAppSettings: () -> Unit, vm: ServersViewModel = hiltViewModel()) {
    val items by vm.items.collectAsStateWithLifecycle()
    val types by vm.types.collectAsStateWithLifecycle()
    val live by vm.live.collectAsStateWithLifecycle()
    val sizes by vm.sizes.collectAsStateWithLifecycle()
    val scroll = TopAppBarDefaults.pinnedScrollBehavior()
    // A long press on a server starts choosing: several can then be moved or deleted at once.
    var chosen by androidx.compose.runtime.saveable.rememberSaveable(stateSaver = androidx.compose.runtime.saveable.listSaver(save = { it.toList() }, restore = { it.toSet() })) { androidx.compose.runtime.mutableStateOf(emptySet<Long>()) }
    var confirmDelete by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val picked = chosen.filter { id -> items.any { it.server.id == id } }.toSet()
    androidx.activity.compose.BackHandler(enabled = picked.isNotEmpty()) { chosen = emptySet() }
    if (confirmDelete) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(androidx.compose.ui.res.pluralStringResource(R.plurals.servers_delete_title, picked.size, picked.size)) },
            text = { Text(items.filter { it.server.id in picked }.joinToString("\n") { it.server.name } + "\n\n" + stringResource(R.string.delete_text)) },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { vm.delete(picked); chosen = emptySet(); confirmDelete = false }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = { if (picked.isNotEmpty()) androidx.compose.material3.TopAppBar(
            title = { Text(androidx.compose.ui.res.pluralStringResource(R.plurals.servers_chosen, picked.size, picked.size)) },
            navigationIcon = { androidx.compose.material3.IconButton(onClick = { chosen = emptySet() }) { Icon(Icons.Rounded.Close, stringResource(R.string.cancel)) } },
            actions = {
                val ids = items.map { it.server.id }
                androidx.compose.material3.IconButton(enabled = ids.firstOrNull() !in picked || !ids.take(picked.size).all { it in picked }, onClick = { vm.move(picked, -1) }) { Icon(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.bar_up)) }
                androidx.compose.material3.IconButton(enabled = !ids.takeLast(picked.size).all { it in picked }, onClick = { vm.move(picked, 1) }) { Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.bar_down)) }
                androidx.compose.material3.IconButton(onClick = { chosen = if (picked.size == ids.size) emptySet() else ids.toSet() }) { Icon(Icons.Rounded.SelectAll, stringResource(R.string.select_all)) }
                androidx.compose.material3.IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Rounded.Delete, stringResource(R.string.delete), tint = MaterialTheme.colorScheme.error) }
            },
        ) else androidx.compose.material3.TopAppBar(title = { Text(stringResource(R.string.servers_title)) }, scrollBehavior = scroll, actions = {
            androidx.compose.material3.IconButton(onClick = onConnector) { Icon(Icons.Rounded.Hub, stringResource(R.string.connector_title)) }
            androidx.compose.material3.IconButton(onClick = onAppSettings) { Icon(Icons.Rounded.Settings, stringResource(R.string.app_settings)) }
        }) },
        floatingActionButton = {
            if (picked.isEmpty()) ExtendedFloatingActionButton(
                onClick = onCreate,
                icon = { Icon(Icons.Rounded.Add, null) },
                text = { Text(stringResource(R.string.new_server)) },
            )
        },
    ) { pad ->
        if (items.isEmpty()) {
            Column(Modifier.padding(pad).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                dev.xcrafttm.hostlet.ui.system.SystemCard(onSystem)
                BackgroundSetupCard()
            }
            Column(
                Modifier.fillMaxSize().padding(pad).padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(Icons.Rounded.Dns, null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(16.dp))
                Text(stringResource(R.string.servers_empty_title), style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.servers_empty_text),
                    style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            androidx.compose.material3.pulltorefresh.PullToRefreshBox(isRefreshing = false, onRefresh = { vm.refresh() }, modifier = Modifier.fillMaxSize().padding(top = pad.calculateTopPadding())) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 0.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // One item for everything above the servers: empty items of their own would each add a gap.
                item(key = "system") {
                  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    dev.xcrafttm.hostlet.ui.system.SystemCard(onSystem)
                    val exit by vm.lastExit.collectAsStateWithLifecycle()
                    exit?.let { (reason, names) ->
                        ElevatedCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp)) {
                                Text(stringResource(R.string.exit_title, names), style = MaterialTheme.typography.titleSmall)
                                Text(stringResource(reason), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                androidx.compose.material3.TextButton(onClick = vm::dismissLastExit) { Text(stringResource(R.string.problem_dismiss)) }
                            }
                        }
                    }
                    BackgroundSetupCard()
                  }
                }
                items(items, key = { it.server.id }) { item ->
                    val id = item.server.id
                    ServerCard(
                        item, types[id.let { item.server.software }], live[id], sizes[id], selected = id in picked, modifier = Modifier.animateItem(),
                        onOpen = { if (picked.isEmpty()) onOpen(id) else chosen = if (id in picked) picked - id else picked + id },
                        onLongPress = { chosen = if (id in picked) picked - id else picked + id }, onStart = { vm.start(item.server.id) }, onStop = { vm.stop(item.server.id) })
                }
            }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ServerCard(
    item: ServerItem,
    type: dev.xcrafttm.hostlet.mcjars.SoftwareType?,
    live: ServerLive?,
    /** Bytes the server's folder takes; null until counted. */
    size: Long?,
    selected: Boolean,
    modifier: Modifier,
    onOpen: () -> Unit,
    onLongPress: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    val s = item.server
    ElevatedCard(
        modifier = modifier.fillMaxWidth().then(if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, androidx.compose.material3.CardDefaults.elevatedShape) else Modifier),
        colors = if (selected) androidx.compose.material3.CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer) else androidx.compose.material3.CardDefaults.elevatedCardColors(),
    ) {
        Column(Modifier.combinedClickable(onClick = onOpen, onLongClick = onLongPress).padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SoftwareIcon(s.software, type, 48.dp)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(s.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${dev.xcrafttm.hostlet.servers.SoftwareCatalog.name(s.software, type)} ${s.version} · ${stringResource(R.string.port)} ${s.port}" +
                            (size?.takeIf { it > 0 }?.let { " · " + dev.xcrafttm.hostlet.servers.ServerSizes.format(it) } ?: ""),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        stateLabel(item.state, s.installState, item.sleeping),
                        style = MaterialTheme.typography.labelLarge, color = stateColor(item.state, s.installState, item.sleeping),
                    )
                }
                if (s.installState == InstallState.Ready) {
                    val running = item.state == ServerState.Running || item.state == ServerState.Starting
                    Box {
                        if (running || item.state == ServerState.Stopping || item.sleeping) {
                            FilledTonalIconButton(onClick = onStop, enabled = item.state != ServerState.Stopping) {
                                Icon(Icons.Rounded.Stop, stringResource(R.string.stop))
                            }
                        } else {
                            FilledIconButton(onClick = onStart) { Icon(Icons.Rounded.PlayArrow, stringResource(R.string.start)) }
                        }
                    }
                }
            }
            if (live != null) LiveDetails(s, live)
            item.install?.let { p ->
                Spacer(Modifier.height(12.dp))
                if (p.fraction != null) LinearWavyProgressIndicator(progress = { p.fraction }, modifier = Modifier.fillMaxWidth())
                else LinearWavyProgressIndicator(Modifier.fillMaxWidth())
            }
        }
    }
}

/** A label like "JAVA" in front of an address; a tap copies the address. */
@Composable
private fun AddressRow(label: String, address: String, color: androidx.compose.ui.graphics.Color) {
    val clipboard = androidx.compose.ui.platform.LocalClipboard.current
    val scope = rememberCoroutineScope()
    Row(
        Modifier.fillMaxWidth().clickable { scope.launch { clipboard.setClipEntry(androidx.compose.ui.platform.ClipEntry(android.content.ClipData.newPlainText("address", address))) } }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label, style = MaterialTheme.typography.labelSmall, color = color,
            modifier = Modifier.width(74.dp).padding(end = 10.dp).border(1.dp, color.copy(alpha = 0.5f), androidx.compose.foundation.shape.RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
            textAlign = TextAlign.Center, maxLines = 1,
        )
        Text(address, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(Icons.Rounded.ContentCopy, stringResource(R.string.copied), Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    Column(modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.shapes.medium).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium)
    }
}

/** The part of a running server's card that answers "where do friends join, who is on, how is it doing". */
@Composable
private fun LiveDetails(s: dev.xcrafttm.hostlet.data.ServerEntity, live: ServerLive) {
    val context = androidx.compose.ui.platform.LocalContext.current
    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.medium).padding(horizontal = 12.dp, vertical = 4.dp)) {
            live.java?.let { AddressRow(if (live.public) "JAVA" else stringResource(R.string.card_wifi), it, MaterialTheme.colorScheme.tertiary) }
            if (live.bedrockHost != null && live.bedrockPort != null) {
                AddressRow("BEDROCK", if (live.bedrockPort == 19132) live.bedrockHost else "${live.bedrockHost} · Port ${live.bedrockPort}", MaterialTheme.colorScheme.primary)
            }
            if (live.java == null) Text(stringResource(R.string.no_network), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 6.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (live.players.isEmpty()) stringResource(R.string.card_nobody) else stringResource(R.string.card_online, live.players.size, live.players.sorted().joinToString(", ")),
                Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (live.players.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
            live.java?.let { address ->
                val invite = stringResource(R.string.invite_text, s.name, address, s.version) +
                    if (live.public && live.bedrockHost != null && live.bedrockPort != null) "\n" + stringResource(R.string.invite_bedrock, live.bedrockHost, live.bedrockPort) else ""
                androidx.compose.material3.IconButton(onClick = {
                    context.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, invite), null))
                }) { Icon(Icons.Rounded.Share, stringResource(R.string.invite_share)) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat("CPU", live.cpuPercent?.let { "$it %" } ?: "–", Modifier.weight(1f))
            Stat("RAM", live.memoryMb?.let { dev.xcrafttm.hostlet.ui.common.formatMb(it) } ?: "–", Modifier.weight(1f))
            Stat(stringResource(R.string.card_uptime), dev.xcrafttm.hostlet.ui.common.formatUptime(System.currentTimeMillis() - live.startedAt, seconds = false), Modifier.weight(1f))
        }
    }
}
