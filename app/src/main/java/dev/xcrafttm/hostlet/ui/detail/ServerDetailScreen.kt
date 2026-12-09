package dev.xcrafttm.hostlet.ui.detail

import dev.xcrafttm.hostlet.ui.common.segmentOf
import dev.xcrafttm.hostlet.ui.common.popIn
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.togetherWith
import android.content.ClipData
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Landscape
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material3.Surface
import androidx.compose.ui.draw.clip
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import dev.xcrafttm.hostlet.ui.common.formatUptime
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.xcrafttm.hostlet.R
import dev.xcrafttm.hostlet.data.InstallState
import dev.xcrafttm.hostlet.data.ServerEntity
import dev.xcrafttm.hostlet.server.ServerState
import dev.xcrafttm.hostlet.servers.InstallProgress
import dev.xcrafttm.hostlet.tunnel.Gateway
import dev.xcrafttm.hostlet.tunnel.GatewayConfig
import dev.xcrafttm.hostlet.ui.common.ansiLine
import dev.xcrafttm.hostlet.ui.common.formatMb
import dev.xcrafttm.hostlet.ui.common.stateColor
import dev.xcrafttm.hostlet.ui.common.stateLabel
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

internal enum class Tab(val icon: ImageVector, val label: Int) {
    Console(Icons.Rounded.Terminal, R.string.console),
    Players(Icons.Rounded.Group, R.string.tab_players),
    Content(Icons.Rounded.Extension, R.string.tab_content),
    Files(Icons.Rounded.Folder, R.string.tab_files),
    Network(Icons.Rounded.Public, R.string.tab_network),
    Backups(Icons.Rounded.Backup, R.string.tab_backups),
    Worlds(Icons.Rounded.Landscape, R.string.tab_worlds),
    Automation(Icons.Rounded.Schedule, R.string.tab_automation),
    Gameplay(Icons.Rounded.SportsEsports, R.string.tab_gameplay),
    Map(Icons.Rounded.Map, R.string.map_title),
    /** Resources over time and what the players did. */
    Stats(Icons.Rounded.BarChart, R.string.tab_stats),
    /** Apps only: start command, dependencies, environment, runtime. */
    Startup(Icons.Rounded.Tune, R.string.tab_startup),
    ;

    companion object {
        /** Tabs the user can put into the bottom bar next to the console: what players touch first, then the technical parts. */
        val pinnable = listOf(Players, Content, Files, Worlds, Map, Gameplay, Stats, Network, Automation, Backups)
        /** What an app (Node.js, Python) has instead: no players, worlds or plugins. */
        val forApps = listOf(Startup, Files, Stats, Backups)
        /** A proxy has no players of its own, no worlds and no map; its "game" tab holds its own settings. */
        val forProxies = listOf(Content, Files, Gameplay, Stats, Network, Automation, Backups)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServerDetailScreen(
    onBack: () -> Unit,
    onSettings: (Long) -> Unit,
    onProperties: (Long) -> Unit,
    vm: ServerDetailViewModel = hiltViewModel(),
) {
    val server by vm.server.collectAsStateWithLifecycle()
    val state by vm.state.collectAsStateWithLifecycle()
    val sleeping by vm.sleeping.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(Tab.Console) }
    val pinned by vm.barTabs.collectAsStateWithLifecycle()
    val worlds: WorldsViewModel = hiltViewModel()
    val mapOn by worlds.map.collectAsStateWithLifecycle()
    // Areas of a feature that is switched off do not exist.
    val isApp = server?.software?.let(dev.xcrafttm.hostlet.servers.Apps::isApp) == true
    val isProxy = server?.proxy == true
    val areas = if (isApp) Tab.forApps else if (isProxy) Tab.forProxies else Tab.pinnable.filter { it != Tab.Map || mapOn }
    // The bottom bar: Console and the user's choice (app-wide). The rest is in the menu at the top right.
    val bar = listOf(Tab.Console) + if (isApp) areas else pinned.mapNotNull { n -> areas.firstOrNull { it.name == n } }
    LaunchedEffect(isProxy, isApp) { if (tab != Tab.Console && tab !in areas) tab = Tab.Console }
    val manage = remember { ManageState() }
    var mapFull by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(mapOn) { if (!mapOn && tab == Tab.Map) tab = Tab.Console }
    var menu by remember { mutableStateOf(false) }
    val s = server ?: return
    val running = state == ServerState.Running || state == ServerState.Starting || state == ServerState.Stopping
    val ready = s.installState == InstallState.Ready
    val files: FilesViewModel = hiltViewModel()
    // Back leaves a folder first, then returns to the console, then leaves the server.
    val back = {
        when {
            tab == Tab.Files && files.up() -> Unit
            mapFull -> mapFull = false
            tab != Tab.Console -> tab = Tab.Console
            else -> onBack()
        }
    }
    BackHandler(enabled = tab != Tab.Console) { if (mapFull) mapFull = false else tab = Tab.Console }

    // A phone turned sideways on the console: nothing but the console. Tablets keep the layout.
    val config = androidx.compose.ui.platform.LocalConfiguration.current
    val phoneLandscape = config.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE && config.smallestScreenWidthDp < 600
    if (tab == Tab.Console && phoneLandscape) {
        FullscreenConsole(vm, state, s, running, ready)
        return
    }
    // The map can have the whole screen: by its button, or by turning a phone sideways.
    val full = tab == Tab.Map && (mapFull || phoneLandscape)
    // Wide screens (tablets, a phone held sideways) have room at the side, not below: the tabs go into a rail.
    val rail = config.screenWidthDp >= 600

    Scaffold(
        topBar = {
            if (!full) TopAppBar(
                title = {
                    Column {
                        Text(s.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLarge)
                        // The state changes colour and slides: the one thing on this bar that is alive.
                        androidx.compose.animation.AnimatedContent(
                            targetState = stateLabel(state, s.installState, sleeping) to stateColor(state, s.installState, sleeping), label = "state",
                            transitionSpec = { (androidx.compose.animation.slideInVertically(dev.xcrafttm.hostlet.ui.common.jellySpring(androidx.compose.ui.unit.IntOffset(1, 1))) { it } + androidx.compose.animation.fadeIn()) togetherWith (androidx.compose.animation.slideOutVertically { -it } + androidx.compose.animation.fadeOut()) },
                        ) { (label, color) -> dev.xcrafttm.hostlet.ui.common.StatePill(label, color) }
                    }
                },
                navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
                actions = {
                    if (ready) {
                        if (state == ServerState.Stopping) {
                            // Stop was pressed and the server takes its time: the same place now ends it by force.
                            FilledTonalIconButton(onClick = vm::kill, colors = androidx.compose.material3.IconButtonDefaults.filledTonalIconButtonColors(containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer)) {
                                Icon(Icons.Rounded.Close, stringResource(R.string.kill))
                            }
                        } else {
                            if (state == ServerState.Running) IconButton(onClick = vm::restart) { Icon(Icons.Rounded.RestartAlt, stringResource(R.string.restart)) }
                            // A sleeping server can be stopped for good or woken by hand.
                            if (sleeping) IconButton(onClick = vm::stop) { Icon(Icons.Rounded.Stop, stringResource(R.string.stop)) }
                            dev.xcrafttm.hostlet.ui.common.PowerButton(
                                on = state == ServerState.Running, busy = state == ServerState.Starting, onStart = vm::start, onStop = vm::stop,
                                size = 48.dp, strong = true, startLabel = stringResource(R.string.start), stopLabel = stringResource(R.string.stop),
                            )
                            Spacer(Modifier.width(4.dp))
                        }
                    }
                    val context = androidx.compose.ui.platform.LocalContext.current
                    val clipboard = LocalClipboard.current
                    val scope = rememberCoroutineScope()
                    val tunnels by vm.gatewayTunnels.collectAsStateWithLifecycle()
                    // Where players join right now: the public address, else the one in the Wi-Fi.
                    val address = s.gatewayName?.let { tunnels[it] }?.takeIf { it.connected }?.address
                        ?: remember(running) { vm.lanAddresses() }.firstOrNull()?.let { if (s.port == 25565) it else "$it:${s.port}" }
                    IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.quick_actions)) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (address != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.quick_copy_address)) }, leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) },
                                onClick = { menu = false; scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("address", address))) } },
                            )
                            val invite = stringResource(R.string.invite_text, s.name, address, s.version)
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.invite_share)) }, leadingIcon = { Icon(Icons.Rounded.Share, null) },
                                onClick = {
                                    menu = false
                                    context.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, invite), null))
                                },
                            )
                        }
                        if (ready) DropdownMenuItem(
                            text = { Text(stringResource(R.string.quick_backup)) }, leadingIcon = { Icon(Icons.Rounded.Backup, null) },
                            onClick = { menu = false; vm.backupNow() },
                        )
                        if (state == ServerState.Running && !s.proxy) DropdownMenuItem(
                            text = { Text(stringResource(R.string.quick_sleep)) }, leadingIcon = { Icon(Icons.Rounded.Schedule, null) },
                            onClick = { menu = false; vm.sleepNow() },
                        )
                        ManageItems(manage, vm, s, running, areas.filter { it !in bar }, onSettings, onProperties, onBack, { tab = it }) { menu = false }
                    }
                },
            )
        },
        bottomBar = {
            if (!full && !rail) ScrollingBar(bar, selected = tab) { tab = it }
        },
    ) { pad ->
      Row(Modifier.padding(pad).consumeWindowInsets(pad).fillMaxSize()) {
        if (rail && !full) ScrollingRail(bar, selected = tab) { tab = it }
        // consumeWindowInsets: the keyboard padding of the tabs must not add to the bottom bar's.
        androidx.compose.animation.AnimatedContent(
            targetState = tab, modifier = Modifier.weight(1f).fillMaxSize(), label = "tab",
            transitionSpec = {
                (androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(160)) + androidx.compose.animation.scaleIn(dev.xcrafttm.hostlet.ui.common.softSpring(), initialScale = 0.96f)) togetherWith
                    androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(90))
            },
        ) { shown ->
            when (shown) {
                Tab.Console -> ConsoleTab(vm, s, running, { tab = Tab.Stats }) { fix -> if (fix == dev.xcrafttm.hostlet.servers.Problem.Fix.Content) tab = Tab.Content else onSettings(s.id) }
                Tab.Players -> PlayersTab(s.proxy)
                Tab.Content -> if (dev.xcrafttm.hostlet.servers.Pumpkin.isPumpkin(s.software)) PumpkinContentTab(running) else ContentTab(running)
                Tab.Files -> FilesTab()
                Tab.Network -> NetworkTab(vm, s, running)
                Tab.Backups -> BackupsTab()
                Tab.Worlds -> WorldsTab(s.proxy)
                Tab.Map -> MapTab(s.proxy, state == ServerState.Running, full, phoneLandscape, onFull = { mapFull = !mapFull })
                Tab.Automation -> AutomationTab(s)
                Tab.Gameplay -> if (s.proxy) ProxyTab(running) else GameplayTab(false)
                Tab.Startup -> StartupTab(vm, s, running)
                Tab.Stats -> StatsTab(s)
            }
        }
      }
    }
    ManageDialogs(manage, vm, worlds, s, running, bar, onBack)
}

// ------------------------------------------------------------------------------------- console

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ConsoleTab(vm: ServerDetailViewModel, s: ServerEntity, running: Boolean, onStats: () -> Unit, onFix: (dev.xcrafttm.hostlet.servers.Problem.Fix) -> Unit) {
    val console by vm.console.collectAsStateWithLifecycle()
    val install by vm.install.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val usage by vm.usage.collectAsStateWithLifecycle()
    val type by vm.type.collectAsStateWithLifecycle()
    val size by vm.size.collectAsStateWithLifecycle()

    val online by vm.online.collectAsStateWithLifecycle()
    val recent by vm.recent.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    var problemsOnly by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().imePadding().padding(horizontal = 12.dp)) {
        // A button with the short facts; it opens cards with the numbers and their course.
        val u = usage
        var stats by rememberSaveable { mutableStateOf(false) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).padding(vertical = 2.dp).clip(MaterialTheme.shapes.small).clickable { stats = !stats }.padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (stats) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, stringResource(R.string.stats_toggle), Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(4.dp))
                Text(
                    buildString {
                        append("${dev.xcrafttm.hostlet.servers.SoftwareCatalog.name(s.software, type)} ${s.version}")
                        // The cards say the rest; closed, the two numbers people look for.
                        if (!stats && u != null && running) append(" · ").append(stringResource(R.string.cpu_memory, u.first.cpuPercent.toInt(), formatMb(u.first.memoryMb)))
                    },
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = { filter = if (filter == null) "" else null; problemsOnly = false }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.Search, stringResource(R.string.console_search), Modifier.size(18.dp), tint = if (filter != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        // While the keyboard is open the console needs the room; the cards come back with it gone.
        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
        val typing = androidx.compose.foundation.layout.WindowInsets.isImeVisible
        androidx.compose.animation.AnimatedVisibility(stats && !typing) { StatCards(vm, s, running, onStats) }
        filter?.let { query ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                OutlinedTextField(
                    value = query, onValueChange = { filter = it }, singleLine = true, modifier = Modifier.weight(1f),
                    placeholder = { Text(stringResource(R.string.console_search)) }, textStyle = MaterialTheme.typography.bodyMedium,
                )
                androidx.compose.material3.FilterChip(selected = problemsOnly, onClick = { problemsOnly = !problemsOnly }, label = { Text(stringResource(R.string.console_problems)) })
            }
        }
        install?.let { InstallBar(it) }
        if (s.installState == InstallState.Failed) {
            Text(s.installError ?: "", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            Button(onClick = vm::reinstall) { Text(stringResource(R.string.retry)) }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(4.dp)) }

        // A known problem in the output, in plain words and with the place to fix it.
        var dismissed by rememberSaveable { mutableStateOf<String?>(null) }
        val problem = remember(console) { dev.xcrafttm.hostlet.servers.Diagnosis.find(console) }?.takeIf { it.line != dismissed }
        problem?.let { p ->
            androidx.compose.material3.Surface(color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                Column(Modifier.padding(start = 12.dp, top = 8.dp, end = 4.dp)) {
                    Text(stringResource(p.text, p.detail), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                    Row {
                        p.fix?.let { fix -> TextButton(onClick = { onFix(fix) }) { Text(stringResource(if (fix == dev.xcrafttm.hostlet.servers.Problem.Fix.Content) R.string.problem_open_content else R.string.problem_open_settings)) } }
                        TextButton(onClick = { dismissed = p.line }) { Text(stringResource(R.string.problem_dismiss)) }
                    }
                }
            }
        }

        var sent by remember { mutableStateOf(0) }
        val shown = remember(console, filter, problemsOnly) {
            val q = filter?.trim().orEmpty()
            if (q.isEmpty() && !problemsOnly) console
            else console.filter { line -> (q.isEmpty() || line.contains(q, ignoreCase = true)) && (!problemsOnly || PROBLEM.containsMatchIn(line)) }
        }
        ConsoleOutput(shown, Modifier.weight(1f).fillMaxWidth(), MaterialTheme.shapes.large, sent)
        var cmd by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue("")) }
        fun put(text: String) { cmd = androidx.compose.ui.text.input.TextFieldValue(text, androidx.compose.ui.text.TextRange(text.length)) }
        val submit = { if (cmd.text.isNotBlank()) { vm.send(cmd.text.trim()); put(""); sent++ } }
        // Completions for what is being typed: commands first, then their arguments and players.
        val suggestions = remember(cmd.text, online) { if (running) Suggest.complete(cmd.text, online) else emptyList() }
        if (suggestions.isNotEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                suggestions.forEach { (label, full) -> androidx.compose.material3.SuggestionChip(onClick = { put(full) }, label = { Text(label) }) }
            }
        }
        var history by remember { mutableStateOf(false) }
        OutlinedTextField(
            value = cmd, onValueChange = { cmd = it }, enabled = (running || dev.xcrafttm.hostlet.servers.Apps.isApp(s.software)), singleLine = true,
            placeholder = { Text(stringResource(if (!running && dev.xcrafttm.hostlet.servers.Apps.isApp(s.software)) R.string.command_hint_app else R.string.command_hint)) },
            leadingIcon = if (recent.isEmpty()) null else {
                {
                    IconButton(onClick = { history = true }, enabled = (running || dev.xcrafttm.hostlet.servers.Apps.isApp(s.software))) { Icon(Icons.Rounded.History, stringResource(R.string.console_history)) }
                    DropdownMenu(expanded = history, onDismissRequest = { history = false }) {
                        recent.take(12).forEach { c -> DropdownMenuItem(text = { Text(c, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = FontFamily.Monospace) }, onClick = { history = false; put(c) }) }
                    }
                }
            },
            trailingIcon = { FilledIconButton(onClick = submit, enabled = (running || dev.xcrafttm.hostlet.servers.Apps.isApp(s.software)) && cmd.text.isNotBlank()) { Icon(Icons.AutoMirrored.Rounded.Send, stringResource(R.string.send)) } },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { submit() }),
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        )
    }
}

private val PROBLEM = Regex("""WARN|ERROR|SEVERE|FATAL|Exception|\tat """)

@Composable
private fun ConsoleOutput(console: List<String>, modifier: Modifier, shape: androidx.compose.ui.graphics.Shape, sent: Int = 0) {
    val list = rememberLazyListState()
    // Follow the output unless the user scrolled up to read; scrolling back down or sending a
    // command follows again.
    var follow by remember { mutableStateOf(true) }
    LaunchedEffect(list) {
        androidx.compose.runtime.snapshotFlow { list.isScrollInProgress to list.canScrollForward }
            .collect { (scrolling, more) -> if (scrolling) follow = !more else if (!more) follow = true }
    }
    LaunchedEffect(sent) { follow = true }
    // Keyed on the list itself (its size stops growing once the buffer is full) and on the height
    // (the keyboard opening must not leave the newest lines hidden).
    val height = list.layoutInfo.viewportSize.height
    LaunchedEffect(console, height, follow) { if (follow && console.isNotEmpty()) list.scrollToItem(console.lastIndex) }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest, shape).padding(10.dp)) {
        if (console.isEmpty()) {
            Text(stringResource(R.string.console_empty), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LazyColumn(state = list, modifier = Modifier.fillMaxSize()) {
            itemsIndexed(console) { _, line -> Text(ansiLine(line), fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 14.sp) }
        }
    }
}

/**
 * The console alone on the whole screen (system bars hidden). One slim row at the bottom holds
 * the command line and the start/stop/restart buttons, so nothing covers the output.
 */
@Composable
private fun FullscreenConsole(vm: ServerDetailViewModel, state: ServerState, s: ServerEntity, running: Boolean, ready: Boolean) {
    val console by vm.console.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.DisposableEffect(view) {
        var ctx = view.context
        while (ctx is android.content.ContextWrapper && ctx !is android.app.Activity) ctx = ctx.baseContext
        val bars = (ctx as? android.app.Activity)?.window?.let { androidx.core.view.WindowCompat.getInsetsController(it, view) }
        bars?.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars?.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        onDispose { bars?.show(androidx.core.view.WindowInsetsCompat.Type.systemBars()) }
    }
    androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier.fillMaxSize()
                .windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.safeDrawing)
                .padding(horizontal = 6.dp, vertical = 4.dp),
        ) {
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            var sent by remember { mutableStateOf(0) }
            ConsoleOutput(console, Modifier.weight(1f).fillMaxWidth(), MaterialTheme.shapes.medium, sent)
            Row(Modifier.fillMaxWidth().padding(top = 4.dp).height(40.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.padding(horizontal = 6.dp).size(8.dp).background(stateColor(state, s.installState), CircleShape))
                var cmd by remember { mutableStateOf("") }
                val submit = { if (cmd.isNotBlank()) { vm.send(cmd.trim()); cmd = ""; sent++ } }
                androidx.compose.foundation.text.BasicTextField(
                    value = cmd, onValueChange = { cmd = it }, enabled = (running || dev.xcrafttm.hostlet.servers.Apps.isApp(s.software)), singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface, fontFamily = FontFamily.Monospace),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { submit() }),
                    modifier = Modifier.weight(1f).fillMaxHeight()
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape).padding(horizontal = 14.dp),
                    decorationBox = { field ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (cmd.isEmpty()) Text(stringResource(if (!running && dev.xcrafttm.hostlet.servers.Apps.isApp(s.software)) R.string.command_hint_app else R.string.command_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            field()
                        }
                    },
                )
                IconButton(onClick = submit, enabled = (running || dev.xcrafttm.hostlet.servers.Apps.isApp(s.software)) && cmd.isNotBlank()) { Icon(Icons.AutoMirrored.Rounded.Send, stringResource(R.string.send)) }
                if (ready) {
                    if (running) {
                        IconButton(onClick = vm::restart, enabled = state == ServerState.Running) { Icon(Icons.Rounded.RestartAlt, stringResource(R.string.restart)) }
                        IconButton(onClick = vm::stop, enabled = state != ServerState.Stopping) { Icon(Icons.Rounded.Stop, stringResource(R.string.stop), tint = MaterialTheme.colorScheme.error) }
                    } else {
                        IconButton(onClick = vm::start) { Icon(Icons.Rounded.PlayArrow, stringResource(R.string.start), tint = MaterialTheme.colorScheme.primary) }
                    }
                }
            }
        }
    }
}


@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun InstallBar(p: InstallProgress) {
    Column(Modifier.padding(4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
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

// --------------------------------------------------------------------------------------- files

private fun formatSize(bytes: Long): String = when {
    bytes >= 1 shl 30 -> "%.1f GB".format(bytes / (1 shl 30).toFloat())
    bytes >= 1 shl 20 -> "%.1f MB".format(bytes / (1 shl 20).toFloat())
    bytes >= 1 shl 10 -> "%d KB".format(bytes shr 10)
    else -> "$bytes B"
}

private fun formatTime(ms: Long): String = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(ms))

@Composable
private fun FilesTab(vm: FilesViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    var add by remember { mutableStateOf(false) }
    var nameDialog by remember { mutableStateOf<Pair<String, String?>?>(null) } // kind to old name
    var actions by remember { mutableStateOf<FileEntry?>(null) }
    var confirmDelete by remember { mutableStateOf<String?>(null) }
    var exporting by remember { mutableStateOf<String?>(null) }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> if (uris.isNotEmpty()) vm.import(uris) }
    val folderImporter = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> uri?.let(vm::importFolder) }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val name = exporting; exporting = null
        if (uri != null && name != null) vm.export(name, uri)
    }
    BackHandler(enabled = ui.path.isNotEmpty() && ui.open == null) { vm.up() }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            // Breadcrumbs
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { vm.goTo("") }) { Text("/") }
                var acc = ""
                ui.path.split('/').filter { it.isNotEmpty() }.forEach { part ->
                    acc = if (acc.isEmpty()) part else "$acc/$part"
                    val target = acc
                    Text("›", color = MaterialTheme.colorScheme.outline)
                    TextButton(onClick = { vm.goTo(target) }) { Text(part) }
                }
            }
            if (ui.busy) LinearWavyProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp))
            ui.message?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp)) }
            if (ui.entries.isEmpty()) {
                Text(stringResource(R.string.files_empty), modifier = Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val arrived1 = dev.xcrafttm.hostlet.ui.common.rememberArrivals()
            LazyColumn(contentPadding = PaddingValues(top = 4.dp, bottom = 88.dp), verticalArrangement = Arrangement.spacedBy(dev.xcrafttm.hostlet.ui.common.Expressive.Gap)) {
                itemsIndexed(ui.entries, key = { _, e -> e.name }) { index, e ->
                    ListItem(
                        colors = dev.xcrafttm.hostlet.ui.common.segmentItemColors(),
                        modifier = Modifier.animateItem().popIn(index, arrived1, e.name).segmentOf(index, ui.entries.size).clickable { if (e.directory) vm.enter(e.name) else if (vm.isText(e)) vm.open(e.name) else actions = e },
                        leadingContent = { Icon(if (e.directory) Icons.Rounded.Folder else Icons.AutoMirrored.Rounded.InsertDriveFile, null, tint = if (e.directory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) },
                        headlineContent = { Text(e.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text(if (e.directory) formatTime(e.modified) else "${formatSize(e.size)} · ${formatTime(e.modified)}") },
                        trailingContent = { IconButton(onClick = { actions = e }) { Icon(Icons.Rounded.MoreVert, e.name) } },
                    )
                }
            }
        }
        Box(Modifier.align(Alignment.BottomEnd).padding(16.dp)) {
            FloatingActionButton(onClick = { add = true }) { Icon(Icons.Rounded.Add, stringResource(R.string.files_add)) }
            DropdownMenu(expanded = add, onDismissRequest = { add = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.files_new_folder)) }, leadingIcon = { Icon(Icons.Rounded.Folder, null) }, onClick = { add = false; nameDialog = "folder" to null })
                DropdownMenuItem(text = { Text(stringResource(R.string.files_new_file)) }, leadingIcon = { Icon(Icons.AutoMirrored.Rounded.InsertDriveFile, null) }, onClick = { add = false; nameDialog = "file" to null })
                DropdownMenuItem(text = { Text(stringResource(R.string.files_import)) }, leadingIcon = { Icon(Icons.Rounded.Upload, null) }, onClick = { add = false; importer.launch(arrayOf("*/*")) })
                DropdownMenuItem(text = { Text(stringResource(R.string.files_import_folder)) }, leadingIcon = { Icon(Icons.Rounded.Folder, null) }, onClick = { add = false; folderImporter.launch(null) })
            }
        }
    }

    actions?.let { e ->
        AlertDialog(
            onDismissRequest = { actions = null },
            title = { Text(e.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                    if (!e.directory) TextButton(onClick = { actions = null; vm.open(e.name) }, enabled = e.size <= 1024 * 1024) { Icon(Icons.Rounded.EditNote, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.files_edit)) }
                    TextButton(onClick = { actions = null; nameDialog = "rename" to e.name }) { Icon(Icons.Rounded.Tune, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.files_rename)) }
                    if (!e.directory) TextButton(onClick = { actions = null; exporting = e.name; exporter.launch(e.name) }) { Icon(Icons.Rounded.Download, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.files_export)) }
                    TextButton(onClick = { actions = null; confirmDelete = e.name }) { Icon(Icons.Rounded.Delete, null, tint = MaterialTheme.colorScheme.error); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = { TextButton(onClick = { actions = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    nameDialog?.let { (kind, old) ->
        var name by remember { mutableStateOf(old ?: "") }
        AlertDialog(
            onDismissRequest = { nameDialog = null },
            title = { Text(stringResource(when (kind) { "folder" -> R.string.files_new_folder; "file" -> R.string.files_new_file; else -> R.string.files_rename })) },
            text = { OutlinedTextField(value = name, onValueChange = { name = it.replace("/", "") }, singleLine = true, label = { Text(stringResource(R.string.server_name)) }) },
            confirmButton = {
                TextButton(enabled = name.isNotBlank() && name != old, onClick = {
                    when (kind) { "folder" -> vm.createFolder(name.trim()); "file" -> vm.createFile(name.trim()); else -> vm.rename(old!!, name.trim()) }
                    nameDialog = null
                }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { nameDialog = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    confirmDelete?.let { name ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text(stringResource(R.string.delete_title, name)) },
            text = { Text(stringResource(R.string.files_delete_text)) },
            confirmButton = { TextButton(onClick = { vm.delete(name); confirmDelete = null }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    ui.open?.let { EditorDialog(it, vm) }
}

// ------------------------------------------------------------------------------------- players

// ------------------------------------------------------------------------------------- backups

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BackupsTab(vm: BackupsViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    var actions by remember { mutableStateOf<Backup?>(null) }
    var confirm by remember { mutableStateOf<Pair<String, Backup>?>(null) }
    var exporting by remember { mutableStateOf<String?>(null) }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val name = exporting; exporting = null
        if (uri != null && name != null) vm.export(name, uri)
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.backups_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(onClick = vm::create, enabled = ui.busy == null, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.Backup, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.backups_create))
        }
        val copyTo by vm.copyTo.collectAsStateWithLifecycle()
        val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> uri?.let(vm::setCopyTo) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.backups_folder), style = MaterialTheme.typography.titleSmall)
                Text(
                    if (copyTo == null) stringResource(R.string.backups_folder_help) else stringResource(R.string.backups_folder_set, remember(copyTo) { vm.copyToName().orEmpty() }),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (copyTo != null) TextButton(onClick = { vm.setCopyTo(null) }) { Text(stringResource(R.string.backups_folder_off)) }
            TextButton(onClick = { folderPicker.launch(null) }) { Text(stringResource(if (copyTo == null) R.string.backups_folder_pick else R.string.backups_folder_change)) }
        }
        if (ui.busy != null) LinearWavyProgressIndicator(Modifier.fillMaxWidth())
        ui.message?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        if (ui.backups.isEmpty() && ui.busy == null) Text(stringResource(R.string.backups_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
        val arrived2 = dev.xcrafttm.hostlet.ui.common.rememberArrivals()
        LazyColumn(verticalArrangement = Arrangement.spacedBy(dev.xcrafttm.hostlet.ui.common.Expressive.Gap)) {
            itemsIndexed(ui.backups, key = { _, b -> b.name }) { index, b ->
                ListItem(
                    colors = dev.xcrafttm.hostlet.ui.common.segmentItemColors(),
                        modifier = Modifier.animateItem().popIn(index, arrived2, b.name).segmentOf(index, ui.backups.size).clickable { actions = b },
                    leadingContent = { Icon(Icons.Rounded.Backup, null) },
                    headlineContent = { Text(formatTime(b.created)) },
                    supportingContent = { Text(formatSize(b.size)) },
                    trailingContent = { IconButton(onClick = { actions = b }) { Icon(Icons.Rounded.MoreVert, b.name) } },
                )
            }
        }
    }
    actions?.let { b ->
        AlertDialog(
            onDismissRequest = { actions = null },
            title = { Text(formatTime(b.created)) },
            text = {
                Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                    TextButton(onClick = { actions = null; confirm = "restore" to b }) { Icon(Icons.Rounded.RestartAlt, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.backups_restore)) }
                    TextButton(onClick = { actions = null; exporting = b.name; exporter.launch(b.name) }) { Icon(Icons.Rounded.Download, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.files_export)) }
                    TextButton(onClick = { actions = null; confirm = "delete" to b }) { Icon(Icons.Rounded.Delete, null, tint = MaterialTheme.colorScheme.error); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = { TextButton(onClick = { actions = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    confirm?.let { (kind, b) ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(stringResource(if (kind == "restore") R.string.backups_restore else R.string.delete)) },
            text = { Text(stringResource(if (kind == "restore") R.string.backups_restore_text else R.string.backups_delete_text, formatTime(b.created))) },
            confirmButton = { TextButton(onClick = { if (kind == "restore") vm.restore(b.name) else vm.delete(b.name); confirm = null }) { Text(stringResource(R.string.ok)) } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

// ------------------------------------------------------------------------------------- network

@Composable
private fun CopyRow(text: String) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable { scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("address", text))) } }.padding(vertical = 6.dp),
    ) {
        Text(text, style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f))
        Icon(Icons.Rounded.ContentCopy, stringResource(R.string.copied), tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun NetworkTab(vm: ServerDetailViewModel, s: ServerEntity, running: Boolean) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        dev.xcrafttm.hostlet.ui.common.HCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(stringResource(R.string.lan_address), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.lan_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val addresses = remember(running) { vm.lanAddresses() }
                if (addresses.isEmpty()) Text(stringResource(R.string.no_network), style = MaterialTheme.typography.bodyMedium)
                addresses.forEach { ip -> CopyRow(if (s.port == 25565) ip else "$ip:${s.port}") }
            }
        }
        dev.xcrafttm.hostlet.ui.common.HCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) { GatewayAddress(vm, s, running) } }
        // Bedrock and voice chat are switched in the features sheet; their addresses belong here.
        if ((s.bedrock && vm.bedrockSupported(s)) || (s.voiceChat && vm.voiceSupported(s))) {
            dev.xcrafttm.hostlet.ui.common.HCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { NetworkAddons(vm, s, running, switches = false) } }
        }
    }
}

/** Bedrock cross-play and voice chat: one switch each, the app does the rest at the next start. */
@Composable
private fun NetworkAddons(vm: ServerDetailViewModel, s: ServerEntity, running: Boolean, switches: Boolean = true) {
    val tunnels by vm.gatewayTunnels.collectAsStateWithLifecycle()
    val t = s.gatewayName?.let { tunnels[it] }
    @Composable
    fun toggle(title: Int, help: Int, on: Boolean, set: (Boolean) -> Unit) {
        if (!switches) { Text(stringResource(title), style = MaterialTheme.typography.titleSmall); return }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = set)) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = on, onCheckedChange = null)
        }
    }
    if (vm.bedrockSupported(s) && (switches || s.bedrock)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            toggle(R.string.bedrock_title, if (vm.bedrockBuiltIn(s)) R.string.bedrock_help_builtin else R.string.bedrock_help, s.bedrock, vm::setBedrock)
            if (s.bedrock) {
                val public = t?.bedrockPort
                when {
                    !running -> Text(stringResource(R.string.addon_next_start), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    public != null && t.host != null -> {
                        CopyRow(t.host.orEmpty())
                        Text(stringResource(if (public == 19132) R.string.bedrock_port_default else R.string.bedrock_port, public), style = MaterialTheme.typography.bodyMedium)
                    }
                    else -> {
                        remember(running) { vm.lanAddresses() }.firstOrNull()?.let { CopyRow(it) }
                        Text(stringResource(R.string.bedrock_port, vm.bedrockPort(s)), style = MaterialTheme.typography.bodyMedium)
                        Text(stringResource(R.string.bedrock_lan_only), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
    if (vm.voiceSupported(s) && (switches || s.voiceChat)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            toggle(R.string.voice_title, if (s.proxy) R.string.voice_help_proxy else R.string.voice_help, s.voiceChat, vm::setVoiceChat)
            if (s.voiceChat) {
                Text(
                    stringResource(if (!running) R.string.addon_next_start else if (t?.forwards?.containsKey(Gateway.VOICE) == true) R.string.voice_public else R.string.voice_lan),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // One switch: the address comes from the server's name and can be changed afterwards.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().toggleable(on, role = Role.Switch) { v -> vm.setGatewayName(if (v) suggested else null) },
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.gateway_title), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.gateway_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = on, onCheckedChange = null)
        }
        if (on) {
            val address = t?.address ?: "${s.gatewayName}.${config.host}"
            CopyRow(address)
            when {
                t?.error != null && !t.connected -> Text(gatewayError(t.error.orEmpty()), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                t?.connected == true -> Text(stringResource(R.string.gateway_online, t.players), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                !running -> Text(stringResource(R.string.gateway_when_running), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> Text(stringResource(R.string.gateway_connecting), style = MaterialTheme.typography.bodySmall)
            }
            val context = androidx.compose.ui.platform.LocalContext.current
            val bedrockPort = t?.bedrockPort
            val invite = stringResource(R.string.invite_text, s.name, address, s.version) +
                if (bedrockPort != null && s.bedrock) "\n" + stringResource(R.string.invite_bedrock, t.host.orEmpty(), bedrockPort) else ""
            Row {
                TextButton(onClick = {
                    context.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, invite), null))
                }) { Text(stringResource(R.string.invite_share)) }
                TextButton(onClick = { rename = true }) { Text(stringResource(R.string.gateway_change)) }
                TextButton(onClick = { advanced = true }) { Text(stringResource(R.string.advanced)) }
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
                Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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

// ------------------------------------------------------------------------------------- manage

/** What the menu at the top right has open: its dialogs outlive the menu itself. */
internal class ManageState {
    var features by mutableStateOf(false)
    var rename by mutableStateOf(false)
    var editBar by mutableStateOf(false)
    var pickVersion by mutableStateOf(false)
    var pickPumpkin by mutableStateOf(false)
    var confirmDelete by mutableStateOf(false)
    var leftOver by mutableStateOf<List<String>?>(null)
    var error by mutableStateOf<String?>(null)
    /** An action waiting for a "yes": what it is called, what it does, and the action itself. */
    var confirm by mutableStateOf<Triple<String, String, () -> Unit>?>(null)
}

/** The server's own entries of the menu at the top right: features, settings, managing, deleting. */
@Composable
private fun ManageItems(
    m: ManageState, vm: ServerDetailViewModel, s: ServerEntity, running: Boolean, hidden: List<Tab>,
    onSettings: (Long) -> Unit, onProperties: (Long) -> Unit, onBack: () -> Unit, onOpen: (Tab) -> Unit, close: () -> Unit,
) {
    val ready = s.installState == InstallState.Ready
    val working by vm.working.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    val copySuffix = stringResource(R.string.copy_suffix)
    val pumpkin = dev.xcrafttm.hostlet.servers.Pumpkin.isPumpkin(s.software)
    @Composable
    fun item(label: String, icon: ImageVector, enabled: Boolean = true, danger: Boolean = false, onClick: () -> Unit) = DropdownMenuItem(
        text = { Text(label, color = if (danger) MaterialTheme.colorScheme.error else Color.Unspecified) },
        leadingIcon = { Icon(icon, null, tint = if (danger) MaterialTheme.colorScheme.error else androidx.compose.material3.LocalContentColor.current) },
        enabled = enabled, onClick = { close(); onClick() },
    )
    // Areas that are not in the bottom bar stay reachable here.
    if (hidden.isNotEmpty()) {
        HorizontalDivider()
        hidden.forEach { t -> item(stringResource(t.label), t.icon) { onOpen(t) } }
    }
    HorizontalDivider()
    val app = dev.xcrafttm.hostlet.servers.Apps.isApp(s.software)
    if (!app) item(stringResource(R.string.features_title), Icons.Rounded.Extension) { m.features = true }
    item(stringResource(R.string.server_settings), Icons.Rounded.Tune) { onSettings(s.id) }
    if (!s.proxy && !pumpkin && !app) item("server.properties", Icons.Rounded.EditNote, enabled = ready) { onProperties(s.id) }
    if (!app) item(stringResource(R.string.bar_edit), Icons.Rounded.Edit) { m.editBar = true }
    HorizontalDivider()
    item(stringResource(R.string.rename), Icons.Rounded.Edit) { m.rename = true }
    // These copy or replace the server's files, which must not change meanwhile.
    val idle = ready && !running && !working
    // Each of these first says what it does and asks.
    val transferTitle = stringResource(R.string.transfer_title); val transferText = stringResource(R.string.transfer_help)
    item(transferTitle, Icons.Rounded.Upload, enabled = idle) {
        m.confirm = Triple(transferTitle, transferText) {
            vm.exportForSharing({ uri ->
                val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("application/zip")
                    .putExtra(android.content.Intent.EXTRA_STREAM, uri).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                context.startActivity(android.content.Intent.createChooser(send, null))
            }, { m.error = it })
        }
    }
    val duplicateTitle = stringResource(R.string.duplicate_title); val duplicateText = stringResource(R.string.duplicate_confirm, s.name)
    item(duplicateTitle, Icons.Rounded.Folder, enabled = idle) { m.confirm = Triple(duplicateTitle, duplicateText) { vm.duplicate(copySuffix, { onBack() }, { m.error = it }) } }
    if (app) Unit
    else if (!pumpkin) item(stringResource(R.string.version_change), Icons.Rounded.Download, enabled = idle) { vm.loadVersions(); m.pickVersion = true }
    else item(stringResource(R.string.pumpkin_version), Icons.Rounded.Download, enabled = idle) { vm.loadPumpkinBuilds(); m.pickPumpkin = true }
    val reinstallTitle = stringResource(if (app) R.string.app_update_runtime else R.string.reinstall)
    val reinstallText = if (app) stringResource(R.string.app_update_runtime_confirm, dev.xcrafttm.hostlet.servers.Apps.name(s.software)) else stringResource(R.string.reinstall_confirm, s.buildName)
    item(reinstallTitle, Icons.Rounded.Download, enabled = !running && s.installState != InstallState.Installing) { m.confirm = Triple(reinstallTitle, reinstallText) { vm.reinstall() } }
    if (running) Text(stringResource(R.string.transfer_stop_first), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp).widthIn(max = 220.dp))
    HorizontalDivider()
    item(stringResource(R.string.delete), Icons.Rounded.Delete, enabled = s.installState != InstallState.Installing, danger = true) { m.confirmDelete = true }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ManageDialogs(m: ManageState, vm: ServerDetailViewModel, worlds: WorldsViewModel, s: ServerEntity, running: Boolean, bar: List<Tab>, onBack: () -> Unit) {
    if (m.features) {
        ModalBottomSheet(onDismissRequest = { m.features = false }) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(stringResource(R.string.features_title), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.features_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                NetworkAddons(vm, s, running)
                if (vm.viaSupported(s)) {
                    val via by vm.via.collectAsStateWithLifecycle()
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().toggleable(via, role = Role.Switch, onValueChange = { vm.setVia(it) })) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.via_title), style = MaterialTheme.typography.titleSmall)
                            Text(stringResource(R.string.via_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (via) Text(stringResource(R.string.addon_next_start), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = via, onCheckedChange = null)
                    }
                }
                if (worlds.mapSupported) {
                    val on by worlds.map.collectAsStateWithLifecycle()
                    val ui by worlds.ui.collectAsStateWithLifecycle()
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = { worlds.setMap(it) })) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.map_title), style = MaterialTheme.typography.titleSmall)
                            Text(stringResource(R.string.map_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (ui.changed && running) Text(stringResource(R.string.map_restart), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        }
                        Switch(checked = on, onCheckedChange = null)
                    }
                }
                if (!vm.bedrockSupported(s) && !vm.voiceSupported(s) && !worlds.mapSupported && !vm.viaSupported(s)) Text(stringResource(R.string.features_none), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (m.rename) {
        var name by remember { mutableStateOf(s.name) }
        AlertDialog(
            onDismissRequest = { m.rename = false },
            title = { Text(stringResource(R.string.rename)) },
            text = { OutlinedTextField(name, { name = it.take(40) }, singleLine = true) },
            confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { vm.rename(name.trim()); m.rename = false }) { Text(stringResource(R.string.save)) } },
            dismissButton = { TextButton(onClick = { m.rename = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (m.pickVersion) SwitchDialog(vm, s, onDismiss = { m.pickVersion = false }, onLeftOver = { m.leftOver = it }, onError = { m.error = it })
    if (m.pickPumpkin) {
        val builds by vm.pumpkinBuilds.collectAsStateWithLifecycle()
        AlertDialog(
            onDismissRequest = { m.pickPumpkin = false },
            title = { Text(stringResource(R.string.pumpkin_version)) },
            text = {
                Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                    Text(stringResource(R.string.pumpkin_version_note, s.buildName.ifBlank { "–" }), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val list = builds
                    if (list == null) LinearWavyProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp))
                    else if (list.isEmpty()) Text(stringResource(R.string.pumpkin_version_none), modifier = Modifier.padding(top = 12.dp))
                    else LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        items(list, key = { it.tag }) { b ->
                            ListItem(
                                modifier = Modifier.clickable { m.pickPumpkin = false; vm.setPumpkinBuild(b) },
                                headlineContent = { Text(b.tag) },
                                supportingContent = { Text(listOfNotNull(stringResource(if (b.stable) R.string.pumpkin_stable else R.string.pumpkin_dev), b.published, formatSize(b.size)).joinToString(" · ")) },
                                trailingContent = { if (b.tag == s.buildName) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary) },
                                colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                            )
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { m.pickPumpkin = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    m.leftOver?.let { left ->
        AlertDialog(
            onDismissRequest = { m.leftOver = null },
            title = { Text(stringResource(R.string.version_changed)) },
            text = { Text(if (left.isEmpty()) stringResource(R.string.version_changed_all) else stringResource(R.string.version_changed_left, left.joinToString("\n"))) },
            confirmButton = { TextButton(onClick = { m.leftOver = null }) { Text(stringResource(R.string.problem_dismiss)) } },
        )
    }
    m.error?.let { e ->
        AlertDialog(onDismissRequest = { m.error = null }, text = { Text(e) }, confirmButton = { TextButton(onClick = { m.error = null }) { Text(stringResource(R.string.problem_dismiss)) } })
    }
    m.confirm?.let { (title, text, run) ->
        AlertDialog(
            onDismissRequest = { m.confirm = null },
            title = { Text("$title?") }, text = { Text(text) },
            confirmButton = { TextButton(onClick = { m.confirm = null; run() }) { Text(title) } },
            dismissButton = { TextButton(onClick = { m.confirm = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    val copy by vm.copy.collectAsStateWithLifecycle()
    copy?.let { c ->
        // Not dismissable by a tap beside it: only "Cancel" stops the copy.
        AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.duplicate_running)) },
            text = {
                Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val fraction = if (c.totalBytes > 0) (c.bytes.toFloat() / c.totalBytes).coerceIn(0f, 1f) else 0f
                    LinearWavyProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                    Text("${(fraction * 100).toInt()} % · ${formatSize(c.bytes)} / ${formatSize(c.totalBytes)}", style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.duplicate_files, c.files, c.totalFiles), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val seconds = (System.currentTimeMillis() - c.startedAt) / 1000.0
                    if (seconds >= 1 && c.bytes > 0) {
                        val speed = c.bytes / seconds
                        val left = ((c.totalBytes - c.bytes) / speed).toLong()
                        Text(stringResource(R.string.duplicate_speed, formatSize(speed.toLong()), if (left >= 60) "${left / 60} min ${left % 60} s" else "$left s"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
            confirmButton = { TextButton(onClick = vm::cancelDuplicate) { Text(stringResource(R.string.cancel)) } },
        )
    }
    // Exporting and changing the version take a while.
    val working by vm.working.collectAsStateWithLifecycle()
    if (working) androidx.compose.ui.window.Dialog(onDismissRequest = {}) {
        Surface(shape = MaterialTheme.shapes.large) { Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { Text(stringResource(R.string.working)); LinearWavyProgressIndicator(Modifier.fillMaxWidth()) } }
    }
    if (m.editBar) BarDialog(bar.filter { it in Tab.pinnable }, onSave = { vm.setBarTabs(it.map(Tab::name)); m.editBar = false }, onDismiss = { m.editBar = false })
    if (m.confirmDelete) {
        AlertDialog(
            onDismissRequest = { m.confirmDelete = false },
            title = { Text(stringResource(R.string.delete_title, s.name)) },
            text = { Text(stringResource(R.string.delete_text)) },
            confirmButton = { TextButton(onClick = { m.confirmDelete = false; vm.delete(); onBack() }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { m.confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/**
 * The bottom bar. Up to five tabs share the width; with more the bar scrolls sideways and the
 * last visible tab is cut in half, so it is obvious that there is more.
 */
@Composable
private fun ScrollingBar(tabs: List<Tab>, selected: Tab, onSelect: (Tab) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().navigationBarsPadding()) {
            val width = if (tabs.size <= 5) maxWidth / tabs.size else maxWidth / 5.5f
            val scroll = rememberScrollState()
            val step = with(LocalDensity.current) { width.roundToPx() }
            val view = with(LocalDensity.current) { maxWidth.roundToPx() }
            // The chosen tab is brought into view (it may have been opened from the More list).
            LaunchedEffect(selected, tabs) {
                val i = tabs.indexOf(selected)
                if (i >= 0) {
                    val start = i * step
                    if (start < scroll.value) scroll.animateScrollTo(start) else if (start + step > scroll.value + view) scroll.animateScrollTo(start + step - view)
                }
            }
            Row(Modifier.horizontalScroll(scroll)) {
                tabs.forEach { t ->
                    val on = t == selected
                    Column(
                        Modifier.width(width).clickable(interactionSource = null, indication = null) { onSelect(t) }.padding(top = 8.dp, bottom = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        TabPill(t.icon, on)
                        Text(
                            stringResource(t.label), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall,
                            color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 3.dp, start = 2.dp, end = 2.dp),
                        )
                    }
                }
            }
        }
    }
}

/** A tab's icon; the chosen one sits in a pill that widens with a spring, and the icon hops. */
@Composable
private fun TabPill(icon: ImageVector, on: Boolean) {
    val width by androidx.compose.animation.core.animateDpAsState(if (on) 64.dp else 40.dp, dev.xcrafttm.hostlet.ui.common.jellySpring(), label = "pill")
    val tint by androidx.compose.animation.animateColorAsState(if (on) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent, label = "pillColor")
    val scale by androidx.compose.animation.core.animateFloatAsState(if (on) 1.12f else 1f, dev.xcrafttm.hostlet.ui.common.jellySpring(), label = "hop")
    Box(Modifier.width(width).height(32.dp).clip(androidx.compose.foundation.shape.CircleShape).background(tint), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(22.dp).graphicsLayer { scaleX = scale; scaleY = scale }, tint = if (on) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The same tabs as [ScrollingBar], down the side of a wide screen; scrolls when there are more than fit. */
@Composable
private fun ScrollingRail(tabs: List<Tab>, selected: Tab, onSelect: (Tab) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxHeight()) {
        Column(Modifier.width(84.dp).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            tabs.forEach { t ->
                val on = t == selected
                Column(
                    Modifier.fillMaxWidth().clickable(interactionSource = null, indication = null) { onSelect(t) }.padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    TabPill(t.icon, on)
                    Text(
                        stringResource(t.label), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall,
                        color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 3.dp, start = 2.dp, end = 2.dp),
                    )
                }
            }
        }
    }
}

/** Chooses and orders the tabs between Console and More (applies to every server). */
@Composable
internal fun BarDialog(current: List<Tab>, onSave: (List<Tab>) -> Unit, onDismiss: () -> Unit) {
    var chosen by remember { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.bar_edit)) },
        text = {
            Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                Text(stringResource(R.string.bar_edit_rule), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                (chosen + Tab.pinnable.filter { it !in chosen }).forEach { t ->
                    val index = chosen.indexOf(t)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = index >= 0,
                            onCheckedChange = { on -> chosen = if (on) chosen + t else chosen - t },
                        )
                        Icon(t.icon, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(t.label), modifier = Modifier.weight(1f))
                        if (index >= 0) {
                            IconButton(enabled = index > 0, onClick = { chosen = chosen.toMutableList().apply { add(index - 1, removeAt(index)) } }) { Icon(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.bar_up)) }
                            IconButton(enabled = index < chosen.lastIndex, onClick = { chosen = chosen.toMutableList().apply { add(index + 1, removeAt(index)) } }) { Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.bar_down)) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(chosen) }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

// -------------------------------------------------------------------------------------- worlds

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WorldsTab(proxy: Boolean, vm: WorldsViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    var actions by remember { mutableStateOf<World?>(null) }
    var confirmDelete by remember { mutableStateOf<World?>(null) }
    var create by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf<World?>(null) }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::import) }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val w = exporting; exporting = null
        if (uri != null && w != null) vm.export(w, uri)
    }
    if (proxy) {
        Text(stringResource(R.string.worlds_proxy), modifier = Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { create = true }, enabled = !ui.busy) { Icon(Icons.Rounded.Add, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.worlds_new)) }
            Button(onClick = { importer.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) }, enabled = !ui.busy) { Icon(Icons.Rounded.Upload, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.worlds_import)) }
        }
        if (ui.busy) LinearWavyProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp))
        if (ui.changed) Text(stringResource(R.string.worlds_restart), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary, modifier = Modifier.padding(horizontal = 16.dp))
        ui.message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp)) }
        if (ui.worlds.isEmpty()) Text(stringResource(R.string.worlds_empty), modifier = Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        val arrived3 = dev.xcrafttm.hostlet.ui.common.rememberArrivals()
        LazyColumn(verticalArrangement = Arrangement.spacedBy(dev.xcrafttm.hostlet.ui.common.Expressive.Gap)) {
            itemsIndexed(ui.worlds, key = { _, w -> w.name }) { index, w ->
                ListItem(
                    colors = dev.xcrafttm.hostlet.ui.common.segmentItemColors(),
                        modifier = Modifier.animateItem().popIn(index, arrived3, w.name).segmentOf(index, ui.worlds.size).clickable { actions = w },
                    leadingContent = { Icon(Icons.Rounded.Landscape, null, tint = if (w.active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) },
                    headlineContent = { Text(w.name) },
                    supportingContent = {
                        Text(listOfNotNull(if (w.active) stringResource(R.string.worlds_active) else null, formatSize(w.size), formatTime(w.modified)).joinToString(" · "),
                            color = if (w.active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    },
                    trailingContent = { IconButton(onClick = { actions = w }) { Icon(Icons.Rounded.MoreVert, w.name) } },
                )
            }
            item(key = "pregen") {
                var radius by rememberSaveable { mutableStateOf(1000) }
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.pregen_title), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.pregen_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(500, 1000, 2000, 3000).forEach { r -> androidx.compose.material3.FilterChip(selected = radius == r, onClick = { radius = r }, label = { Text(stringResource(R.string.pregen_radius, r)) }) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { vm.pregenerate(radius) }, enabled = !ui.busy) { Text(stringResource(R.string.pregen_go)) }
                        TextButton(onClick = vm::cancelPregeneration, enabled = !ui.busy && vm.running) { Text(stringResource(R.string.cancel)) }
                    }
                    ui.pregen?.let { Text(stringResource(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary) }
                }
            }
        }
    }
    actions?.let { w ->
        AlertDialog(
            onDismissRequest = { actions = null },
            title = { Text(w.name) },
            text = {
                Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                    if (!w.active) TextButton(onClick = { vm.activate(w.name); actions = null }) { Icon(Icons.Rounded.PlayArrow, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.worlds_activate)) }
                    TextButton(onClick = { actions = null; exporting = w; exporter.launch("${w.name}.zip") }) { Icon(Icons.Rounded.Download, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.files_export)) }
                    TextButton(onClick = { actions = null; confirmDelete = w }) { Icon(Icons.Rounded.Delete, null, tint = MaterialTheme.colorScheme.error); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = { TextButton(onClick = { actions = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    confirmDelete?.let { w ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text(stringResource(R.string.delete_title, w.name)) },
            text = { Text(stringResource(R.string.worlds_delete_text)) },
            confirmButton = { TextButton(onClick = { vm.delete(w); confirmDelete = null }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (create) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { create = false },
            title = { Text(stringResource(R.string.worlds_new)) },
            text = {
                Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.worlds_new_help), style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(name, { name = it.filter { c -> c.isLetterOrDigit() || c in "_-" }.take(40) }, singleLine = true, label = { Text(stringResource(R.string.server_name)) })
                }
            },
            confirmButton = { TextButton(enabled = name.isNotBlank() && ui.worlds.none { it.name == name }, onClick = { vm.activate(name); create = false }) { Text(stringResource(R.string.ok)) } },
            dismissButton = { TextButton(onClick = { create = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}


// -------------------------------------------------------------------------------------- startup

/** An app's start: its command with suggestions, dependencies, environment and runtime. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun StartupTab(vm: ServerDetailViewModel, s: ServerEntity, running: Boolean) {
    val apps = dev.xcrafttm.hostlet.servers.Apps
    val presets = remember(s.id, running) { vm.appPresets() }
    var command by rememberSaveable(s.id) { mutableStateOf(s.serverArgs) }
    var env by rememberSaveable(s.id) { mutableStateOf(s.appEnv) }
    val envError = env.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.firstOrNull { it.indexOf('=') <= 0 || !apps.validEnvName(it.substringBefore('=').trim()) }
    val changed = command.trim() != s.serverArgs || env.trim() != s.appEnv
    val mono = androidx.compose.ui.text.font.FontFamily.Monospace
    Column(Modifier.fillMaxSize().imePadding()) {
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        dev.xcrafttm.hostlet.ui.common.HCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.app_command), style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = command, onValueChange = { command = it.take(300) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(presets.firstOrNull()?.command.orEmpty(), fontFamily = mono) }, textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = mono),
                )
                // What fits the files that are there now: a tap fills the field.
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    presets.forEach { p -> androidx.compose.material3.FilterChip(selected = command.trim() == p.command, onClick = { command = p.command }, label = { Text(p.command, fontFamily = mono) }) }
                }
                presets.firstOrNull { it.command == command.trim() && it.note.isNotBlank() }?.let {
                    Text(stringResource(R.string.app_script_runs, it.note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = mono)
                }
            }
        }
        dev.xcrafttm.hostlet.ui.common.HCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().toggleable(s.appInstall, role = Role.Switch, onValueChange = { vm.setAppInstall(it) })) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.app_install), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(if (s.software.uppercase() == apps.NODE) R.string.app_install_node else R.string.app_install_python), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = s.appInstall, onCheckedChange = null)
                }
                TextButton(enabled = !running, onClick = { vm.forgetDependencies() }) { Text(stringResource(R.string.app_install_again)) }
            }
        }
        dev.xcrafttm.hostlet.ui.common.HCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.app_env), style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = env, onValueChange = { env = it.take(4000) }, minLines = 3, maxLines = 10, modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("TOKEN=…", fontFamily = mono) }, isError = envError != null,
                    supportingText = { Text(envError?.let { stringResource(R.string.app_env_error, it.take(30)) } ?: stringResource(R.string.app_env_help)) },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = mono),
                )
            }
        }
        if (running) Text(stringResource(R.string.app_restart_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val channels = apps.channels(s.software)
        dev.xcrafttm.hostlet.ui.common.HCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${apps.name(s.software)} ${s.version}", style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.app_runtime_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (channels.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    channels.forEach { c -> androidx.compose.material3.FilterChip(selected = apps.runtimePackage(s) == c.pkg, enabled = !running, onClick = { vm.setAppRuntime(c.pkg, c.label) }, label = { Text(c.label) }) }
                }
            }
        }
    }
    // Always in reach, also with the keyboard open: unsaved changes are easy to miss otherwise.
    if (changed) Button(enabled = envError == null, onClick = { vm.saveApp(command.trim(), env.trim()) }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) { Text(stringResource(R.string.save)) }
    }
}

/**
 * Changes what a server runs: another software (Paper to Purpur, to Fabric, ...), another
 * Minecraft version, or both, and whether its data stays or it starts over. A full page, because
 * it is three decisions with consequences, each explained where it is made.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwitchDialog(vm: ServerDetailViewModel, s: ServerEntity, onDismiss: () -> Unit, onLeftOver: (List<String>) -> Unit, onError: (String) -> Unit) {
    val choices by vm.softwareChoices.collectAsStateWithLifecycle()
    val versions by vm.versions.collectAsStateWithLifecycle()
    var software by rememberSaveable { mutableStateOf(s.software) }
    var version by remember { mutableStateOf<dev.xcrafttm.hostlet.mcjars.Version?>(null) }
    var wipe by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.loadSoftware() }
    LaunchedEffect(software) { version = null; vm.loadVersionsOf(software) }
    val types = choices.orEmpty().toMap()
    fun name(id: String) = dev.xcrafttm.hostlet.servers.SoftwareCatalog.name(id, types[id])
    val changed = software != s.software || (version != null && version?.id != s.version) || wipe
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.version_change), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = { IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, stringResource(R.string.cancel)) } },
                )
            },
            bottomBar = {
                Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                    androidx.compose.material3.Button(
                        enabled = version != null && changed,
                        onClick = { val v = version ?: return@Button; onDismiss(); vm.switchSoftware(software, v, wipe, onLeftOver, onError) },
                        colors = if (wipe) androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError) else androidx.compose.material3.ButtonDefaults.buttonColors(),
                        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp).height(52.dp),
                    ) { Text(if (version == null) stringResource(R.string.switch_apply) else stringResource(R.string.switch_apply) + ": ${name(software)} ${version?.id}") }
                }
            },
        ) { pad ->
            Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Text(stringResource(R.string.version_change_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

                // ---- which software
                val list = choices
                if (list == null) LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                else dev.xcrafttm.hostlet.ui.common.Grouped(title = stringResource(R.string.switch_software)) {
                    list.forEach { (id, type) ->
                        row(onClick = { software = id }) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                dev.xcrafttm.hostlet.ui.common.SoftwareIcon(id, type, 40.dp)
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(type.name, style = MaterialTheme.typography.titleMedium)
                                    if (id == s.software) Text(stringResource(R.string.switch_current), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                }
                                androidx.compose.material3.RadioButton(selected = software == id, onClick = { software = id })
                            }
                        }
                    }
                }
                if (software != s.software && vm.softwareKind(software) != vm.softwareKind(s.software)) {
                    Text(
                        stringResource(R.string.switch_other_kind, name(software), name(s.software)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.tertiaryContainer, dev.xcrafttm.hostlet.ui.common.Expressive.segment(0, 1)).padding(14.dp),
                    )
                }

                // ---- which version
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.switch_version), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 6.dp))
                    val all = versions
                    when {
                        all == null -> LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                        all.isEmpty() -> Text(stringResource(R.string.switch_no_versions), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        else -> androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            all.take(40).forEach { v ->
                                androidx.compose.material3.FilterChip(
                                    selected = version?.id == v.id, onClick = { version = v },
                                    label = { Text(if (v.id == s.version && software == s.software) "${v.id} · ${stringResource(R.string.switch_current)}" else v.id) },
                                )
                            }
                        }
                    }
                }

                // ---- what happens to the data
                dev.xcrafttm.hostlet.ui.common.Grouped(title = stringResource(R.string.switch_data)) {
                    row(onClick = { wipe = false }) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.switch_keep), style = MaterialTheme.typography.titleMedium)
                                Text(stringResource(R.string.switch_keep_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            androidx.compose.material3.RadioButton(selected = !wipe, onClick = { wipe = false })
                        }
                    }
                    row(onClick = { wipe = true }) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.switch_wipe), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.error)
                                Text(stringResource(R.string.switch_wipe_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            androidx.compose.material3.RadioButton(selected = wipe, onClick = { wipe = true })
                        }
                    }
                }
            }
        }
    }
}
