package dev.xcrafttm.hostlet.ui.servers

import androidx.compose.animation.animateContentSize
import dev.xcrafttm.hostlet.ui.common.jelly
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.rounded.Group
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
    // The tall title folds into a bar that stays; the short bar of a sideways phone never leaves
    // (a bar that scrolls away would let the cards run under the status bar).
    val scroll = if (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 520) TopAppBarDefaults.pinnedScrollBehavior() else TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val arrivals = dev.xcrafttm.hostlet.ui.common.rememberArrivals()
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
        ) else if (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 520) androidx.compose.material3.TopAppBar(
            // A phone held sideways has no height to spare for the tall title.
            title = { Text(stringResource(R.string.servers_title)) }, scrollBehavior = scroll,
            actions = {
                androidx.compose.material3.IconButton(onClick = onConnector) { Icon(Icons.Rounded.Hub, stringResource(R.string.connector_title)) }
                androidx.compose.material3.IconButton(onClick = onAppSettings) { Icon(Icons.Rounded.Settings, stringResource(R.string.app_settings)) }
            },
        ) else androidx.compose.material3.LargeFlexibleTopAppBar(
            title = { Text(stringResource(R.string.servers_title)) },
            subtitle = {
                val on = items.count { it.state != ServerState.Stopped && it.state != ServerState.Crashed || it.sleeping }
                if (items.isNotEmpty()) Text(if (on == 0) stringResource(R.string.servers_none_active) else stringResource(R.string.servers_active, on, items.size))
            },
            scrollBehavior = scroll, actions = {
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
            androidx.compose.material3.pulltorefresh.PullToRefreshBox(isRefreshing = false, onRefresh = { vm.refresh() }, modifier = Modifier.fillMaxSize().padding(pad)) { // top and bottom: the list ends above the system's navigation buttons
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
                        dev.xcrafttm.hostlet.ui.common.HCard(Modifier.fillMaxWidth()) {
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
                        item, types[id.let { item.server.software }], live[id], sizes[id], selected = id in picked,
                        modifier = Modifier.animateItem(placementSpec = dev.xcrafttm.hostlet.ui.common.softSpring()).then(with(dev.xcrafttm.hostlet.ui.common.Motion) { Modifier.arrive(items.indexOf(item), arrivals, id) }),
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
    val running = item.state == ServerState.Running || item.state == ServerState.Starting
    // A server that is on carries the screen's one strong colour; everything else stays quiet.
    val container by androidx.compose.animation.animateColorAsState(
        when {
            selected -> MaterialTheme.colorScheme.secondaryContainer
            item.state == ServerState.Crashed || s.installState == InstallState.Failed -> MaterialTheme.colorScheme.errorContainer
            running -> MaterialTheme.colorScheme.primaryContainer
            item.sleeping -> MaterialTheme.colorScheme.tertiaryContainer
            else -> MaterialTheme.colorScheme.surfaceContainer
        },
        MaterialTheme.motionScheme.defaultEffectsSpec(), label = "card",
    )
    val content = androidx.compose.material3.contentColorFor(container).takeIf { it != androidx.compose.ui.graphics.Color.Unspecified } ?: MaterialTheme.colorScheme.onSurface
    androidx.compose.material3.Surface(
        color = container, contentColor = content, shape = dev.xcrafttm.hostlet.ui.common.Expressive.Card,
        modifier = modifier.fillMaxWidth().jelly(0.98f).then(if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, dev.xcrafttm.hostlet.ui.common.Expressive.Card) else Modifier),
    ) {
        Column(Modifier.combinedClickable(onClick = onOpen, onLongClick = onLongPress).padding(18.dp).animateContentSize(dev.xcrafttm.hostlet.ui.common.softSpring())) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SoftwareIcon(s.software, type, 56.dp)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(s.name, style = MaterialTheme.typography.titleLargeEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${dev.xcrafttm.hostlet.servers.SoftwareCatalog.name(s.software, type)} ${s.version}" +
                            (size?.takeIf { it > 0 }?.let { " · " + dev.xcrafttm.hostlet.servers.ServerSizes.format(it) } ?: ""),
                        style = MaterialTheme.typography.bodyMedium, color = content.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    // On a coloured card the pill takes the card's own text colour: a second colour would fight it.
                    dev.xcrafttm.hostlet.ui.common.StatePill(stateLabel(item.state, s.installState, item.sleeping), if (container == MaterialTheme.colorScheme.surfaceContainer) stateColor(item.state, s.installState, item.sleeping) else content)
                }
                if (s.installState == InstallState.Ready) {
                    Spacer(Modifier.width(8.dp))
                    dev.xcrafttm.hostlet.ui.common.PowerButton(
                        on = item.state == ServerState.Running || item.sleeping, busy = item.state == ServerState.Starting || item.state == ServerState.Stopping,
                        onStart = onStart, onStop = onStop, startLabel = stringResource(R.string.start), stopLabel = stringResource(R.string.stop),
                    )
                }
            }
            // The live block grows out of the card when the server comes up.
            androidx.compose.animation.AnimatedVisibility(
                visible = live != null,
                enter = androidx.compose.animation.expandVertically(dev.xcrafttm.hostlet.ui.common.softSpring()) + androidx.compose.animation.fadeIn(),
                exit = androidx.compose.animation.shrinkVertically() + androidx.compose.animation.fadeOut(),
            ) { live?.let { LiveDetails(s, it) } }
            item.install?.let { p ->
                Spacer(Modifier.height(14.dp))
                if (p.fraction != null) LinearWavyProgressIndicator(progress = { p.fraction }, modifier = Modifier.fillMaxWidth())
                else LinearWavyProgressIndicator(Modifier.fillMaxWidth())
            }
        }
    }
}

/** A label like "JAVA" in front of an address; a tap copies the address. */
@Composable
private fun AddressRow(label: String, address: String, shape: androidx.compose.ui.graphics.Shape) {
    val clipboard = androidx.compose.ui.platform.LocalClipboard.current
    val scope = rememberCoroutineScope()
    Row(
        Modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.55f))
            .clickable { scope.launch { clipboard.setClipEntry(androidx.compose.ui.platform.ClipEntry(android.content.ClipData.newPlainText("address", address))) } }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.background(MaterialTheme.colorScheme.primary, androidx.compose.foundation.shape.CircleShape).padding(horizontal = 8.dp, vertical = 2.dp), maxLines = 1,
        )
        Spacer(Modifier.width(12.dp))
        Text(address, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(Icons.Rounded.ContentCopy, stringResource(R.string.copied), Modifier.size(18.dp))
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Stat(label: String, value: String, shape: androidx.compose.ui.graphics.Shape, modifier: Modifier) {
    Column(modifier.clip(shape).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.55f)).padding(horizontal = 14.dp, vertical = 10.dp)) {
        Text(value, style = MaterialTheme.typography.titleLargeEmphasized, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

/** The part of a running server's card that answers "where do friends join, who is on, how is it doing". */
@Composable
private fun LiveDetails(s: dev.xcrafttm.hostlet.data.ServerEntity, live: ServerLive) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val x = dev.xcrafttm.hostlet.ui.common.Expressive
    Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(x.Gap)) {
        // Addresses, players and numbers are one block made of parts: round outside, square where they meet.
        val bedrock = live.bedrockHost != null && live.bedrockPort != null
        val rows = (if (live.java != null) 1 else 0) + (if (bedrock) 1 else 0) + 2
        var row = 0
        live.java?.let { AddressRow(if (live.public) "JAVA" else stringResource(R.string.card_wifi), it, x.segment(row++, rows)) }
        if (bedrock) AddressRow("BEDROCK", if (live.bedrockPort == 19132) live.bedrockHost!! else "${live.bedrockHost} · Port ${live.bedrockPort}", x.segment(row++, rows))
        Row(
            Modifier.fillMaxWidth().clip(x.segment(row++, rows)).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.55f)).padding(start = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Group, null, Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Text(
                when {
                    live.java == null -> stringResource(R.string.no_network)
                    live.players.isEmpty() -> stringResource(R.string.card_nobody)
                    else -> stringResource(R.string.card_online, live.players.size, live.players.sorted().joinToString(", "))
                },
                Modifier.weight(1f).padding(vertical = 12.dp), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            live.java?.let { address ->
                val invite = stringResource(R.string.invite_text, s.name, address, s.version) +
                    if (live.public && bedrock) "\n" + stringResource(R.string.invite_bedrock, live.bedrockHost!!, live.bedrockPort!!) else ""
                androidx.compose.material3.IconButton(onClick = {
                    context.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, invite), null))
                }) { Icon(Icons.Rounded.Share, stringResource(R.string.invite_share)) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(x.Gap)) {
            fun r(bottomStart: androidx.compose.ui.unit.Dp, bottomEnd: androidx.compose.ui.unit.Dp) = androidx.compose.foundation.shape.RoundedCornerShape(topStart = x.Inner, topEnd = x.Inner, bottomStart = bottomStart, bottomEnd = bottomEnd)
            Stat("CPU", live.cpuPercent?.let { "$it %" } ?: "–", r(20.dp, x.Inner), Modifier.weight(1f))
            Stat("RAM", live.memoryMb?.let { dev.xcrafttm.hostlet.ui.common.formatMb(it) } ?: "–", r(x.Inner, x.Inner), Modifier.weight(1f))
            Stat(stringResource(R.string.card_uptime), dev.xcrafttm.hostlet.ui.common.formatUptime(System.currentTimeMillis() - live.startedAt, seconds = false), r(x.Inner, 20.dp), Modifier.weight(1f))
        }
    }
}
