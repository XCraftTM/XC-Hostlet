package dev.xcrafttm.hostlet.ui.detail

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.xcrafttm.hostlet.R
import dev.xcrafttm.hostlet.data.InstallState
import dev.xcrafttm.hostlet.data.ServerEntity
import dev.xcrafttm.hostlet.server.ServerState
import dev.xcrafttm.hostlet.servers.Apps
import dev.xcrafttm.hostlet.servers.Diagnosis
import dev.xcrafttm.hostlet.servers.InstallProgress
import dev.xcrafttm.hostlet.servers.Problem
import dev.xcrafttm.hostlet.servers.SoftwareCatalog
import dev.xcrafttm.hostlet.ui.common.ansiLine
import dev.xcrafttm.hostlet.ui.common.formatMb
import dev.xcrafttm.hostlet.ui.common.stateColor

private val PROBLEM = Regex("""WARN|ERROR|SEVERE|FATAL|Exception|\tat """)

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun ConsoleTab(
    vm: ServerDetailViewModel,
    s: ServerEntity,
    running: Boolean,
    onStats: () -> Unit,
    onFix: (Problem.Fix) -> Unit,
) {
    val console by vm.console.collectAsStateWithLifecycle()
    val install by vm.install.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val usage by vm.usage.collectAsStateWithLifecycle()
    val type by vm.type.collectAsStateWithLifecycle()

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
                        append("${SoftwareCatalog.name(s.software, type)} ${s.version}")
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
        val typing = WindowInsets.isImeVisible
        AnimatedVisibility(stats && !typing) { StatCards(vm, s, running, onStats) }
        filter?.let { query ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                OutlinedTextField(
                    value = query, onValueChange = { filter = it }, singleLine = true, modifier = Modifier.weight(1f),
                    placeholder = { Text(stringResource(R.string.console_search)) }, textStyle = MaterialTheme.typography.bodyMedium,
                )
                FilterChip(selected = problemsOnly, onClick = { problemsOnly = !problemsOnly }, label = { Text(stringResource(R.string.console_problems)) })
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
        val problem = remember(console) { Diagnosis.find(console) }?.takeIf { it.line != dismissed }
        problem?.let { p ->
            Surface(color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                Column(Modifier.padding(start = 12.dp, top = 8.dp, end = 4.dp)) {
                    Text(stringResource(p.text, p.detail), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                    Row {
                        p.fix?.let { fix -> TextButton(onClick = { onFix(fix) }) { Text(stringResource(if (fix == Problem.Fix.Content) R.string.problem_open_content else R.string.problem_open_settings)) } }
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
        var cmd by remember { mutableStateOf(TextFieldValue("")) }
        fun put(text: String) { cmd = TextFieldValue(text, TextRange(text.length)) }
        val submit = { if (cmd.text.isNotBlank()) { vm.send(cmd.text.trim()); put(""); sent++ } }
        // Completions for what is being typed: commands first, then their arguments and players.
        val suggestions = remember(cmd.text, online) { if (running) Suggest.complete(cmd.text, online) else emptyList() }
        if (suggestions.isNotEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                suggestions.forEach { (label, full) -> SuggestionChip(onClick = { put(full) }, label = { Text(label) }) }
            }
        }
        var history by remember { mutableStateOf(false) }
        val isApp = Apps.isApp(s.software)
        OutlinedTextField(
            value = cmd, onValueChange = { cmd = it }, enabled = running || isApp, singleLine = true,
            placeholder = { Text(stringResource(if (!running && isApp) R.string.command_hint_app else R.string.command_hint)) },
            leadingIcon = if (recent.isEmpty()) null else {
                {
                    IconButton(onClick = { history = true }, enabled = running || isApp) { Icon(Icons.Rounded.History, stringResource(R.string.console_history)) }
                    DropdownMenu(expanded = history, onDismissRequest = { history = false }) {
                        recent.take(12).forEach { c -> DropdownMenuItem(text = { Text(c, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = FontFamily.Monospace) }, onClick = { history = false; put(c) }) }
                    }
                }
            },
            trailingIcon = { FilledIconButton(onClick = submit, enabled = (running || isApp) && cmd.text.isNotBlank()) { Icon(Icons.AutoMirrored.Rounded.Send, stringResource(R.string.send)) } },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { submit() }),
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        )
    }
}

@Composable
private fun ConsoleOutput(console: List<String>, modifier: Modifier, shape: Shape, sent: Int = 0) {
    val list = rememberLazyListState()
    // Follow the output unless the user scrolled up to read; scrolling back down or sending a
    // command follows again.
    var follow by remember { mutableStateOf(true) }
    LaunchedEffect(list) {
        snapshotFlow { list.isScrollInProgress to list.canScrollForward }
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
internal fun FullscreenConsole(vm: ServerDetailViewModel, state: ServerState, s: ServerEntity, running: Boolean, ready: Boolean) {
    val console by vm.console.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val view = LocalView.current
    DisposableEffect(view) {
        var ctx = view.context
        while (ctx is android.content.ContextWrapper && ctx !is android.app.Activity) ctx = ctx.baseContext
        val bars = (ctx as? android.app.Activity)?.window?.let { WindowCompat.getInsetsController(it, view) }
        bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { bars?.show(WindowInsetsCompat.Type.systemBars()) }
    }
    val isApp = Apps.isApp(s.software)
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier.fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 6.dp, vertical = 4.dp),
        ) {
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            var sent by remember { mutableStateOf(0) }
            ConsoleOutput(console, Modifier.weight(1f).fillMaxWidth(), MaterialTheme.shapes.medium, sent)
            Row(Modifier.fillMaxWidth().padding(top = 4.dp).height(40.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.padding(horizontal = 6.dp).size(8.dp).background(stateColor(state, s.installState), CircleShape))
                var cmd by remember { mutableStateOf("") }
                val submit = { if (cmd.isNotBlank()) { vm.send(cmd.trim()); cmd = ""; sent++ } }
                BasicTextField(
                    value = cmd, onValueChange = { cmd = it }, enabled = running || isApp, singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface, fontFamily = FontFamily.Monospace),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { submit() }),
                    modifier = Modifier.weight(1f).fillMaxHeight()
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape).padding(horizontal = 14.dp),
                    decorationBox = { field ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (cmd.isEmpty()) Text(stringResource(if (!running && isApp) R.string.command_hint_app else R.string.command_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            field()
                        }
                    },
                )
                IconButton(onClick = submit, enabled = (running || isApp) && cmd.isNotBlank()) { Icon(Icons.AutoMirrored.Rounded.Send, stringResource(R.string.send)) }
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
