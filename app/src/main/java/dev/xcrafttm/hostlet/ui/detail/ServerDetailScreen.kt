package dev.xcrafttm.hostlet.ui.detail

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
    More(Icons.Rounded.MoreHoriz, R.string.tab_more),
    ;

    companion object {
        /** Tabs the user can put into the bottom bar (Console and More are always there). */
        val pinnable = listOf(Players, Content, Files, Network, Backups, Worlds, Automation, Gameplay)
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
    // The bottom bar: Console, the user's choice (app-wide), More. Everything else lives under More.
    val bar = listOf(Tab.Console) + pinned.mapNotNull { n -> Tab.pinnable.firstOrNull { it.name == n } } + Tab.More
    var menu by remember { mutableStateOf(false) }
    val s = server ?: return
    val running = state == ServerState.Running || state == ServerState.Starting || state == ServerState.Stopping
    val ready = s.installState == InstallState.Ready
    val files: FilesViewModel = hiltViewModel()
    // Back leaves a folder first, then returns to the console, then leaves the server.
    val back = {
        when {
            tab == Tab.Files && files.up() -> Unit
            tab !in bar -> tab = Tab.More
            tab != Tab.Console -> tab = Tab.Console
            else -> onBack()
        }
    }
    BackHandler(enabled = tab != Tab.Console) { tab = if (tab !in bar) Tab.More else Tab.Console }

    // A phone turned sideways on the console: nothing but the console. Tablets keep the layout.
    val config = androidx.compose.ui.platform.LocalConfiguration.current
    val phoneLandscape = config.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE && config.smallestScreenWidthDp < 600
    if (tab == Tab.Console && phoneLandscape) {
        FullscreenConsole(vm, state, s, running, ready)
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(s.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLarge)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).background(stateColor(state, s.installState, sleeping), CircleShape))
                            Spacer(Modifier.width(6.dp))
                            Text(stateLabel(state, s.installState, sleeping), style = MaterialTheme.typography.labelMedium, color = stateColor(state, s.installState, sleeping))
                        }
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
                        } else if (running) {
                            IconButton(onClick = vm::restart, enabled = state == ServerState.Running) { Icon(Icons.Rounded.RestartAlt, stringResource(R.string.restart)) }
                            FilledTonalIconButton(onClick = vm::stop) { Icon(Icons.Rounded.Stop, stringResource(R.string.stop)) }
                        } else {
                            // A sleeping server can be stopped for good or woken by hand.
                            if (sleeping) IconButton(onClick = vm::stop) { Icon(Icons.Rounded.Stop, stringResource(R.string.stop)) }
                            FilledIconButton(onClick = vm::start) { Icon(Icons.Rounded.PlayArrow, stringResource(R.string.start)) }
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
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.server_settings)) }, leadingIcon = { Icon(Icons.Rounded.Tune, null) },
                            onClick = { menu = false; onSettings(s.id) },
                        )
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                bar.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t || (t == Tab.More && tab !in bar), onClick = { tab = t },
                        icon = { Icon(t.icon, null) },
                        label = { Text(stringResource(t.label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                }
            }
        },
    ) { pad ->
        // consumeWindowInsets: the keyboard padding of the tabs must not add to the bottom bar's.
        Box(Modifier.padding(pad).consumeWindowInsets(pad).fillMaxSize()) {
            when (tab) {
                Tab.Console -> ConsoleTab(vm, s, running) { fix -> if (fix == dev.xcrafttm.hostlet.servers.Problem.Fix.Content) tab = Tab.Content else onSettings(s.id) }
                Tab.Players -> PlayersTab(s.proxy)
                Tab.Content -> if (dev.xcrafttm.hostlet.servers.Pumpkin.isPumpkin(s.software)) PumpkinContentTab(running) else ContentTab(running)
                Tab.Files -> FilesTab()
                Tab.Network -> NetworkTab(vm, s, running)
                Tab.Backups -> BackupsTab()
                Tab.Worlds -> WorldsTab(s.proxy)
                Tab.Automation -> AutomationTab(s)
                Tab.Gameplay -> GameplayTab(s.proxy)
                Tab.More -> SettingsTab(vm, s, running, bar, onSettings, onProperties, onBack) { tab = it }
            }
        }
    }
}

// ------------------------------------------------------------------------------------- console

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ConsoleTab(vm: ServerDetailViewModel, s: ServerEntity, running: Boolean, onFix: (dev.xcrafttm.hostlet.servers.Problem.Fix) -> Unit) {
    val console by vm.console.collectAsStateWithLifecycle()
    val install by vm.install.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val usage by vm.usage.collectAsStateWithLifecycle()
    val type by vm.type.collectAsStateWithLifecycle()

    val online by vm.online.collectAsStateWithLifecycle()
    val recent by vm.recent.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    var problemsOnly by rememberSaveable { mutableStateOf(false) }
    var charts by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().imePadding().padding(horizontal = 12.dp)) {
        // One compact line of facts; the console gets the rest of the screen.
        val u = usage
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                buildString {
                    append("${type?.name ?: s.software} ${s.version}")
                    if (u != null && running) {
                        append(" · ").append(stringResource(R.string.cpu_memory, u.first.cpuPercent.toInt(), "${formatMb(u.first.memoryMb)} / ${formatMb(s.memoryMb)}"))
                        append(" · ").append(formatUptime(System.currentTimeMillis() - u.second))
                    } else append(" · ${formatMb(s.memoryMb)}")
                },
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                // The numbers open their history.
                modifier = Modifier.weight(1f).clickable(enabled = running) { charts = true }.padding(horizontal = 4.dp, vertical = 4.dp),
            )
            IconButton(onClick = { filter = if (filter == null) "" else null; problemsOnly = false }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.Search, stringResource(R.string.console_search), Modifier.size(18.dp), tint = if (filter != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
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
            value = cmd, onValueChange = { cmd = it }, enabled = running, singleLine = true,
            placeholder = { Text(stringResource(R.string.command_hint)) },
            leadingIcon = if (recent.isEmpty()) null else {
                {
                    IconButton(onClick = { history = true }, enabled = running) { Icon(Icons.Rounded.History, stringResource(R.string.console_history)) }
                    DropdownMenu(expanded = history, onDismissRequest = { history = false }) {
                        recent.take(12).forEach { c -> DropdownMenuItem(text = { Text(c, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = FontFamily.Monospace) }, onClick = { history = false; put(c) }) }
                    }
                }
            },
            trailingIcon = { FilledIconButton(onClick = submit, enabled = running && cmd.text.isNotBlank()) { Icon(Icons.AutoMirrored.Rounded.Send, stringResource(R.string.send)) } },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { submit() }),
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        )
    }
    if (charts) HistorySheet(vm, s) { charts = false }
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
                    value = cmd, onValueChange = { cmd = it }, enabled = running, singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface, fontFamily = FontFamily.Monospace),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { submit() }),
                    modifier = Modifier.weight(1f).fillMaxHeight()
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape).padding(horizontal = 14.dp),
                    decorationBox = { field ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (cmd.isEmpty()) Text(stringResource(R.string.command_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            field()
                        }
                    },
                )
                IconButton(onClick = submit, enabled = running && cmd.isNotBlank()) { Icon(Icons.AutoMirrored.Rounded.Send, stringResource(R.string.send)) }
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

private fun formatUptime(ms: Long): String {
    val m = ms / 60_000
    return if (m < 60) "$m min" else "${m / 60} h ${m % 60} min"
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
            LazyColumn(contentPadding = PaddingValues(bottom = 88.dp)) {
                items(ui.entries, key = { it.name }) { e ->
                    ListItem(
                        modifier = Modifier.clickable { if (e.directory) vm.enter(e.name) else if (vm.isText(e)) vm.open(e.name) else actions = e },
                        leadingContent = { Icon(if (e.directory) Icons.Rounded.Folder else Icons.AutoMirrored.Rounded.InsertDriveFile, null, tint = if (e.directory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) },
                        headlineContent = { Text(e.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text(if (e.directory) formatTime(e.modified) else "${formatSize(e.size)} · ${formatTime(e.modified)}") },
                        trailingContent = { IconButton(onClick = { actions = e }) { Icon(Icons.Rounded.MoreVert, e.name) } },
                    )
                    HorizontalDivider()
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
                Column {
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
    ui.open?.let { Editor(it, vm) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Editor(file: OpenFile, vm: FilesViewModel) {
    var confirmClose by remember { mutableStateOf(false) }
    val close = { if (file.changed) confirmClose = true else vm.close() }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(file.path.substringAfterLast('/'), maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = FontFamily.Monospace) },
                    navigationIcon = { IconButton(onClick = close) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
                    actions = { IconButton(onClick = vm::save, enabled = file.changed) { Icon(Icons.Rounded.Save, stringResource(R.string.save)) } },
                )
            },
        ) { pad ->
            OutlinedTextField(
                value = file.text, onValueChange = vm::edit,
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                modifier = Modifier.padding(pad).fillMaxSize().imePadding().padding(8.dp),
            )
        }
    }
    if (confirmClose) AlertDialog(
        onDismissRequest = { confirmClose = false },
        title = { Text(stringResource(R.string.files_discard_title)) },
        confirmButton = { TextButton(onClick = { confirmClose = false; vm.close() }) { Text(stringResource(R.string.files_discard)) } },
        dismissButton = { TextButton(onClick = { confirmClose = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

// ------------------------------------------------------------------------------------- players

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlayersTab(proxy: Boolean, vm: PlayersViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf<String?>(null) }
    var add by remember { mutableStateOf(false) }
    if (proxy) {
        Text(stringResource(R.string.players_proxy), modifier = Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            if (!ui.running) Text(stringResource(R.string.players_stopped), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            if (ui.players.isEmpty()) Text(stringResource(R.string.players_empty), modifier = Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            LazyColumn(contentPadding = PaddingValues(bottom = 88.dp)) {
                items(ui.players, key = { it.name }) { p ->
                    ListItem(
                        modifier = Modifier.clickable { selected = p.name },
                        leadingContent = { Box(Modifier.size(12.dp).background(if (p.online) Color(0xFF2E9D4F) else MaterialTheme.colorScheme.outlineVariant, CircleShape)) },
                        headlineContent = { Text(p.name) },
                        supportingContent = {
                            val tags = listOfNotNull(
                                stringResource(if (p.online) R.string.players_online else R.string.players_offline),
                                if (p.op) stringResource(R.string.players_op) else null,
                                if (p.whitelisted) stringResource(R.string.players_whitelisted) else null,
                                if (p.banned) stringResource(R.string.players_banned) else null,
                            )
                            Text(tags.joinToString(" · "), color = if (p.banned) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                        },
                    )
                    HorizontalDivider()
                }
            }
        }
        FloatingActionButton(onClick = { add = true }, modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)) { Icon(Icons.Rounded.Add, stringResource(R.string.players_add)) }
    }
    val player = ui.players.firstOrNull { it.name == selected }
    if (player != null) {
        val run = { c: String -> vm.command(c); selected = null }
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(player.name) },
            text = {
                Column {
                    if (!ui.running) Text(stringResource(R.string.players_stopped), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    TextButton(enabled = ui.running, onClick = { run(if (player.op) "deop ${player.name}" else "op ${player.name}") }) { Text(stringResource(if (player.op) R.string.players_deop else R.string.players_make_op)) }
                    TextButton(enabled = ui.running, onClick = { run(if (player.whitelisted) "whitelist remove ${player.name}" else "whitelist add ${player.name}") }) { Text(stringResource(if (player.whitelisted) R.string.players_unwhitelist else R.string.players_whitelist)) }
                    if (player.online) TextButton(enabled = ui.running, onClick = { run("kick ${player.name}") }) { Text(stringResource(R.string.players_kick)) }
                    TextButton(enabled = ui.running, onClick = { run(if (player.banned) "pardon ${player.name}" else "ban ${player.name}") }) {
                        Text(stringResource(if (player.banned) R.string.players_pardon else R.string.players_ban), color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { selected = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (add) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { add = false },
            title = { Text(stringResource(R.string.players_add)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!ui.running) Text(stringResource(R.string.players_stopped), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    OutlinedTextField(name, { name = it.trim().take(17) }, singleLine = true, label = { Text(stringResource(R.string.players_name)) })
                }
            },
            confirmButton = {
                Row {
                    TextButton(enabled = ui.running && PlayersViewModel.validName(name), onClick = { vm.command("whitelist add $name"); add = false }) { Text(stringResource(R.string.players_whitelist)) }
                    TextButton(enabled = ui.running && PlayersViewModel.validName(name), onClick = { vm.command("op $name"); add = false }) { Text(stringResource(R.string.players_make_op)) }
                }
            },
            dismissButton = { TextButton(onClick = { add = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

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
        LazyColumn {
            items(ui.backups, key = { it.name }) { b ->
                ListItem(
                    modifier = Modifier.clickable { actions = b },
                    leadingContent = { Icon(Icons.Rounded.Backup, null) },
                    headlineContent = { Text(formatTime(b.created)) },
                    supportingContent = { Text(formatSize(b.size)) },
                    trailingContent = { IconButton(onClick = { actions = b }) { Icon(Icons.Rounded.MoreVert, b.name) } },
                )
                HorizontalDivider()
            }
        }
    }
    actions?.let { b ->
        AlertDialog(
            onDismissRequest = { actions = null },
            title = { Text(formatTime(b.created)) },
            text = {
                Column {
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
        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(stringResource(R.string.lan_address), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.lan_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val addresses = remember(running) { vm.lanAddresses() }
                if (addresses.isEmpty()) Text(stringResource(R.string.no_network), style = MaterialTheme.typography.bodyMedium)
                addresses.forEach { ip -> CopyRow(if (s.port == 25565) ip else "$ip:${s.port}") }
            }
        }
        ElevatedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) { GatewayAddress(vm, s, running) } }
        if (vm.bedrockSupported(s) || vm.voiceSupported(s)) {
            ElevatedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { NetworkAddons(vm, s, running) } }
        }
    }
}

/** Bedrock cross-play and voice chat: one switch each, the app does the rest at the next start. */
@Composable
private fun NetworkAddons(vm: ServerDetailViewModel, s: ServerEntity, running: Boolean) {
    val tunnels by vm.gatewayTunnels.collectAsStateWithLifecycle()
    val t = s.gatewayName?.let { tunnels[it] }
    @Composable
    fun toggle(title: Int, help: Int, on: Boolean, set: (Boolean) -> Unit) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = set)) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = on, onCheckedChange = null)
        }
    }
    if (vm.bedrockSupported(s)) {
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
    if (vm.voiceSupported(s)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            toggle(R.string.voice_title, R.string.voice_help, s.voiceChat, vm::setVoiceChat)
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
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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

// ------------------------------------------------------------------------------------ settings

@Composable
private fun SettingsTab(
    vm: ServerDetailViewModel, s: ServerEntity, running: Boolean, bar: List<Tab>,
    onSettings: (Long) -> Unit, onProperties: (Long) -> Unit, onBack: () -> Unit, onMore: (Tab) -> Unit,
) {
    var confirmDelete by remember { mutableStateOf(false) }
    var editBar by remember { mutableStateOf(false) }
    val ready = s.installState == InstallState.Ready
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        // Everything that is not in the bottom bar.
        Tab.pinnable.filter { it !in bar }.forEach { t ->
            ListItem(
                modifier = Modifier.clickable { onMore(t) },
                leadingContent = { Icon(t.icon, null) },
                headlineContent = { Text(stringResource(t.label)) },
            )
        }
        HorizontalDivider()
        ListItem(
            modifier = Modifier.clickable { onSettings(s.id) },
            leadingContent = { Icon(Icons.Rounded.Tune, null) },
            headlineContent = { Text(stringResource(R.string.server_settings)) },
            supportingContent = { Text(stringResource(R.string.settings_startup_help)) },
        )
        if (!s.proxy && !dev.xcrafttm.hostlet.servers.Pumpkin.isPumpkin(s.software)) ListItem(
            modifier = Modifier.clickable(enabled = ready) { onProperties(s.id) },
            leadingContent = { Icon(Icons.Rounded.EditNote, null) },
            headlineContent = { Text("server.properties") },
            supportingContent = { Text(stringResource(R.string.settings_properties_help)) },
        )
        HorizontalDivider()
        val working by vm.working.collectAsStateWithLifecycle()
        val context = androidx.compose.ui.platform.LocalContext.current
        var transferError by remember { mutableStateOf<String?>(null) }
        val copySuffix = stringResource(R.string.copy_suffix)
        ListItem(
            modifier = Modifier.clickable(enabled = ready && !running && !working) {
                vm.exportForSharing({ uri ->
                    val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("application/zip")
                        .putExtra(android.content.Intent.EXTRA_STREAM, uri).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    context.startActivity(android.content.Intent.createChooser(send, null))
                }, { transferError = it })
            },
            leadingContent = { Icon(Icons.Rounded.Upload, null) },
            headlineContent = { Text(stringResource(R.string.transfer_title)) },
            supportingContent = { Text(stringResource(if (running) R.string.transfer_stop_first else R.string.transfer_help)) },
        )
        ListItem(
            modifier = Modifier.clickable(enabled = ready && !running && !working) { vm.duplicate(copySuffix, { onBack() }, { transferError = it }) },
            leadingContent = { Icon(Icons.Rounded.Folder, null) },
            headlineContent = { Text(stringResource(R.string.duplicate_title)) },
            supportingContent = { Text(stringResource(if (running) R.string.transfer_stop_first else R.string.duplicate_help)) },
        )
        var pickVersion by remember { mutableStateOf(false) }
        var leftOver by remember { mutableStateOf<List<String>?>(null) }
        if (!dev.xcrafttm.hostlet.servers.Pumpkin.isPumpkin(s.software)) ListItem(
            modifier = Modifier.clickable(enabled = ready && !running && !working) { vm.loadVersions(); pickVersion = true },
            leadingContent = { Icon(Icons.Rounded.Download, null) },
            headlineContent = { Text(stringResource(R.string.version_change)) },
            supportingContent = { Text(if (running) stringResource(R.string.transfer_stop_first) else stringResource(R.string.version_change_help, s.version)) },
        )
        if (pickVersion) {
            val versions by vm.versions.collectAsStateWithLifecycle()
            AlertDialog(
                onDismissRequest = { pickVersion = false },
                title = { Text(stringResource(R.string.version_change)) },
                text = {
                    Column {
                        Text(stringResource(R.string.version_change_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        val list = versions
                        if (list == null) LinearWavyProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp))
                        else LazyColumn(Modifier.heightIn(max = 360.dp)) {
                            items(list, key = { it.id }) { v ->
                                ListItem(
                                    modifier = Modifier.clickable {
                                        pickVersion = false
                                        vm.changeVersion(v, { leftOver = it }, { transferError = it })
                                    },
                                    headlineContent = { Text(v.id) },
                                    colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                                )
                            }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = { TextButton(onClick = { pickVersion = false }) { Text(stringResource(R.string.cancel)) } },
            )
        }
        leftOver?.let { left ->
            AlertDialog(
                onDismissRequest = { leftOver = null },
                title = { Text(stringResource(R.string.version_changed)) },
                text = { Text(if (left.isEmpty()) stringResource(R.string.version_changed_all) else stringResource(R.string.version_changed_left, left.joinToString("\n"))) },
                confirmButton = { TextButton(onClick = { leftOver = null }) { Text(stringResource(R.string.problem_dismiss)) } },
            )
        }
        if (working) LinearWavyProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp))
        transferError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp)) }
        ListItem(
            modifier = Modifier.clickable(enabled = !running && s.installState != InstallState.Installing) { vm.reinstall() },
            leadingContent = { Icon(Icons.Rounded.Download, null) },
            headlineContent = { Text(stringResource(R.string.reinstall)) },
            supportingContent = { Text(stringResource(R.string.settings_reinstall_help, s.buildName)) },
        )
        ListItem(
            modifier = Modifier.clickable(enabled = s.installState != InstallState.Installing) { confirmDelete = true },
            leadingContent = { Icon(Icons.Rounded.Delete, null, tint = MaterialTheme.colorScheme.error) },
            headlineContent = { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) },
        )
    }
    if (editBar) BarDialog(bar.filter { it in Tab.pinnable }, onSave = { vm.setBarTabs(it.map(Tab::name)); editBar = false }, onDismiss = { editBar = false })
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

/** Chooses and orders the tabs between Console and More (applies to every server). */
@Composable
internal fun BarDialog(current: List<Tab>, onSave: (List<Tab>) -> Unit, onDismiss: () -> Unit) {
    var chosen by remember { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.bar_edit)) },
        text = {
            Column {
                Text(stringResource(R.string.bar_edit_rule, dev.xcrafttm.hostlet.ui.common.UiPrefs.MAX_BAR), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                (chosen + Tab.pinnable.filter { it !in chosen }).forEach { t ->
                    val index = chosen.indexOf(t)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = index >= 0,
                            enabled = index >= 0 || chosen.size < dev.xcrafttm.hostlet.ui.common.UiPrefs.MAX_BAR,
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
        LazyColumn {
            items(ui.worlds, key = { it.name }) { w ->
                ListItem(
                    modifier = Modifier.clickable { actions = w },
                    leadingContent = { Icon(Icons.Rounded.Landscape, null, tint = if (w.active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) },
                    headlineContent = { Text(w.name) },
                    supportingContent = {
                        Text(listOfNotNull(if (w.active) stringResource(R.string.worlds_active) else null, formatSize(w.size), formatTime(w.modified)).joinToString(" · "),
                            color = if (w.active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    },
                    trailingContent = { IconButton(onClick = { actions = w }) { Icon(Icons.Rounded.MoreVert, w.name) } },
                )
                HorizontalDivider()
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
                Column {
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
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.worlds_new_help), style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(name, { name = it.filter { c -> c.isLetterOrDigit() || c in "_-" }.take(40) }, singleLine = true, label = { Text(stringResource(R.string.server_name)) })
                }
            },
            confirmButton = { TextButton(enabled = name.isNotBlank() && ui.worlds.none { it.name == name }, onClick = { vm.activate(name); create = false }) { Text(stringResource(R.string.ok)) } },
            dismissButton = { TextButton(onClick = { create = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
