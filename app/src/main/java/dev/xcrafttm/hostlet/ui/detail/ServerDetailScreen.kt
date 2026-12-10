package dev.xcrafttm.hostlet.ui.detail

import android.content.ClipData
import android.content.Intent
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Landscape
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.xcrafttm.hostlet.R
import dev.xcrafttm.hostlet.data.InstallState
import dev.xcrafttm.hostlet.server.ServerState
import dev.xcrafttm.hostlet.servers.Apps
import dev.xcrafttm.hostlet.servers.Problem
import dev.xcrafttm.hostlet.servers.Pumpkin
import dev.xcrafttm.hostlet.ui.common.PowerButton
import dev.xcrafttm.hostlet.ui.common.StatePill
import dev.xcrafttm.hostlet.ui.common.jellySpring
import dev.xcrafttm.hostlet.ui.common.softSpring
import dev.xcrafttm.hostlet.ui.common.stateColor
import dev.xcrafttm.hostlet.ui.common.stateLabel
import kotlinx.coroutines.launch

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
        /** A limbo has no worlds, plugins or gameplay settings — just files, stats, network and backups. */
        val forLimbos = listOf(Files, Stats, Network, Automation, Backups)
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
    val restartNeeded by vm.restartNeeded.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(Tab.Console) }
    val pinned by vm.barTabs.collectAsStateWithLifecycle()
    val worlds: WorldsViewModel = hiltViewModel()
    val mapOn by worlds.map.collectAsStateWithLifecycle()
    // Areas of a feature that is switched off do not exist.
    val isApp = server?.software?.let(Apps::isApp) == true
    val isProxy = server?.proxy == true
    val isLimbo = server?.software?.let { dev.xcrafttm.hostlet.mcjars.Software.isLimbo(it) } == true
    val areas = when {
        isApp -> Tab.forApps
        isLimbo -> Tab.forLimbos
        isProxy -> Tab.forProxies
        else -> Tab.pinnable.filter { it != Tab.Map || mapOn }
    }
    // The bottom bar: Console and the user's choice (app-wide). The rest is in the menu at the top right.
    val bar = listOf(Tab.Console) + if (isApp) areas else pinned.mapNotNull { n -> areas.firstOrNull { it.name == n } }
    LaunchedEffect(isProxy, isApp, isLimbo) { if (tab != Tab.Console && tab !in areas) tab = Tab.Console }
    val manage = remember { ManageState() }
    var mapFull by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(mapOn) { if (!mapOn && tab == Tab.Map) tab = Tab.Console }
    var menu by remember { mutableStateOf(false) }
    val s = server ?: return
    val running = state == ServerState.Running || state == ServerState.Starting || state == ServerState.Stopping
    val ready = s.installState == InstallState.Ready
    val files: FilesViewModel = hiltViewModel()
    val filesUi by files.ui.collectAsStateWithLifecycle()
    LaunchedEffect(tab) { if (tab == Tab.Files) files.refresh() }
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
    val config = LocalConfiguration.current
    val phoneLandscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE && config.smallestScreenWidthDp < 600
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
                        AnimatedContent(
                            targetState = stateLabel(state, s.installState, sleeping) to stateColor(state, s.installState, sleeping), label = "state",
                            transitionSpec = { (slideInVertically(jellySpring(IntOffset(1, 1))) { it } + fadeIn()) togetherWith (slideOutVertically { -it } + fadeOut()) },
                        ) { (label, color) -> StatePill(label, color) }
                    }
                },
                navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
                actions = {
                    if (ready) {
                        if (state == ServerState.Stopping) {
                            // Stop was pressed and the server takes its time: the same place now ends it by force.
                            FilledTonalIconButton(onClick = vm::kill, colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer)) {
                                Icon(Icons.Rounded.Close, stringResource(R.string.kill))
                            }
                        } else {
                            if (state == ServerState.Running) IconButton(onClick = vm::restart) { Icon(Icons.Rounded.RestartAlt, stringResource(R.string.restart)) }
                            // A sleeping server can be stopped for good or woken by hand.
                            if (sleeping) IconButton(onClick = vm::stop) { Icon(Icons.Rounded.Stop, stringResource(R.string.stop)) }
                            PowerButton(
                                on = state == ServerState.Running, busy = state == ServerState.Starting, onStart = vm::start, onStop = vm::stop,
                                size = 48.dp, strong = true, startLabel = stringResource(R.string.start), stopLabel = stringResource(R.string.stop),
                            )
                            Spacer(Modifier.width(4.dp))
                        }
                    }
                    val context = LocalContext.current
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
                                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, invite), null))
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
        Column(Modifier.padding(pad).consumeWindowInsets(pad).fillMaxSize()) {
            androidx.compose.animation.AnimatedVisibility(visible = state == ServerState.Running && restartNeeded && !full) {
                Surface(color = MaterialTheme.colorScheme.tertiaryContainer, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.RestartAlt, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onTertiaryContainer)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            stringResource(R.string.restart_banner_text),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = vm::restart) { Text(stringResource(R.string.restart)) }
                        IconButton(onClick = vm::dismissRestartBanner) {
                            Icon(Icons.Rounded.Close, stringResource(R.string.close), Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onTertiaryContainer)
                        }
                    }
                }
            }
            Row(Modifier.weight(1f).fillMaxWidth()) {
                if (rail && !full) ScrollingRail(bar, selected = tab) { tab = it }
                // consumeWindowInsets: the keyboard padding of the tabs must not add to the bottom bar's.
                AnimatedContent(
                    targetState = tab, modifier = Modifier.weight(1f).fillMaxSize(), label = "tab",
                    transitionSpec = {
                        (fadeIn(tween(160)) + scaleIn(softSpring(), initialScale = 0.96f)) togetherWith
                            fadeOut(tween(90))
                    },
                ) { shown ->
                    when (shown) {
                        Tab.Console -> ConsoleTab(vm, s, running, { tab = Tab.Stats }) { fix -> if (fix == Problem.Fix.Content) tab = Tab.Content else onSettings(s.id) }
                        Tab.Players -> PlayersTab(s.proxy)
                        Tab.Content -> if (Pumpkin.isPumpkin(s.software)) PumpkinContentTab(running) else ContentTab(running, onOpenConfig = { files.openPath(it) })
                        Tab.Files -> FilesTab()
                        Tab.Network -> NetworkTab(vm, s, running) { manage.features = true }
                        Tab.Backups -> BackupsTab()
                        Tab.Worlds -> WorldsTab(s.proxy)
                        Tab.Map -> MapTab(s.proxy, state == ServerState.Running, full, phoneLandscape, onFull = { mapFull = !mapFull })
                        Tab.Automation -> AutomationTab(s)
                        Tab.Gameplay -> if (s.proxy) ProxyTab(running) else GameplayTab(false, onProperties = if (!Pumpkin.isPumpkin(s.software)) ({ onProperties(s.id) }) else null)
                        Tab.Startup -> StartupTab(vm, s, running)
                        Tab.Stats -> StatsTab(s)
                    }
                }
            }
        }
    }
    if (tab != Tab.Files) filesUi.open?.let { EditorDialog(it, files) }
    ManageDialogs(manage, vm, worlds, s, running, bar, onBack)
}

/**
 * The bottom bar. Up to five tabs share the width; with more the bar scrolls sideways and the
 * last visible tab is cut in half, so it is obvious that there is more.
 */
@Composable
private fun ScrollingBar(tabs: List<Tab>, selected: Tab, onSelect: (Tab) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        BoxWithConstraints(Modifier.fillMaxWidth().navigationBarsPadding()) {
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
    val width by animateDpAsState(if (on) 64.dp else 40.dp, jellySpring(), label = "pill")
    val tint by animateColorAsState(if (on) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent, label = "pillColor")
    val scale by animateFloatAsState(if (on) 1.12f else 1f, jellySpring(), label = "hop")
    Box(Modifier.width(width).height(32.dp).clip(CircleShape).background(tint), contentAlignment = Alignment.Center) {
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
