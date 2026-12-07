package dev.xcrafttm.hostlet.ui.detail

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.ui.graphics.vector.ImageVector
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.xcrafttm.hostlet.R
import dev.xcrafttm.hostlet.data.InstallState
import dev.xcrafttm.hostlet.data.ServerEntity
import dev.xcrafttm.hostlet.server.ServerState
import dev.xcrafttm.hostlet.servers.InstallProgress
import dev.xcrafttm.hostlet.tunnel.ClaimStep
import dev.xcrafttm.hostlet.tunnel.Gateway
import dev.xcrafttm.hostlet.tunnel.GatewayConfig
import dev.xcrafttm.hostlet.ui.common.ansiLine
import dev.xcrafttm.hostlet.ui.common.formatMb
import dev.xcrafttm.hostlet.ui.common.stateColor
import dev.xcrafttm.hostlet.ui.common.stateLabel
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

private enum class Tab(val icon: ImageVector, val label: Int) {
    Console(Icons.Rounded.Terminal, R.string.console),
    Files(Icons.Rounded.Folder, R.string.tab_files),
    Backups(Icons.Rounded.Backup, R.string.tab_backups),
    Network(Icons.Rounded.Public, R.string.tab_network),
    Settings(Icons.Rounded.Settings, R.string.tab_settings),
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
    var tab by rememberSaveable { mutableStateOf(Tab.Console) }
    var menu by remember { mutableStateOf(false) }
    val s = server ?: return
    val running = state == ServerState.Running || state == ServerState.Starting || state == ServerState.Stopping
    val ready = s.installState == InstallState.Ready

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(s.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLarge)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).background(stateColor(state, s.installState), CircleShape))
                            Spacer(Modifier.width(6.dp))
                            Text(stateLabel(state, s.installState), style = MaterialTheme.typography.labelMedium, color = stateColor(state, s.installState))
                        }
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
                actions = {
                    if (ready) {
                        if (running) {
                            IconButton(onClick = vm::restart, enabled = state == ServerState.Running) { Icon(Icons.Rounded.RestartAlt, stringResource(R.string.restart)) }
                            FilledTonalIconButton(onClick = vm::stop, enabled = state != ServerState.Stopping) { Icon(Icons.Rounded.Stop, stringResource(R.string.stop)) }
                        } else {
                            FilledIconButton(onClick = vm::start) { Icon(Icons.Rounded.PlayArrow, stringResource(R.string.start)) }
                        }
                    }
                    IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, null) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.kill)) }, leadingIcon = { Icon(Icons.Rounded.Stop, null) },
                            enabled = running, onClick = { menu = false; vm.kill() },
                        )
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t, onClick = { tab = t },
                        icon = { Icon(t.icon, null) },
                        label = { Text(stringResource(t.label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (tab) {
                Tab.Console -> ConsoleTab(vm, s, running)
                Tab.Files -> FilesTab()
                Tab.Backups -> BackupsTab()
                Tab.Network -> NetworkTab(vm, s, running)
                Tab.Settings -> SettingsTab(vm, s, running, onSettings, onProperties, onBack)
            }
        }
    }
}

// ------------------------------------------------------------------------------------- console

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ConsoleTab(vm: ServerDetailViewModel, s: ServerEntity, running: Boolean) {
    val console by vm.console.collectAsStateWithLifecycle()
    val install by vm.install.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val usage by vm.usage.collectAsStateWithLifecycle()
    val type by vm.type.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize().imePadding().padding(horizontal = 12.dp)) {
        // One compact line of facts; the console gets the rest of the screen.
        val u = usage
        Text(
            buildString {
                append("${type?.name ?: s.software} ${s.version}")
                if (u != null && running) {
                    append(" · ").append(stringResource(R.string.cpu_memory, u.first.cpuPercent.toInt(), "${formatMb(u.first.memoryMb)} / ${formatMb(s.memoryMb)}"))
                    append(" · ").append(formatUptime(System.currentTimeMillis() - u.second))
                } else append(" · ${formatMb(s.memoryMb)}")
            },
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
        )
        install?.let { InstallBar(it) }
        if (s.installState == InstallState.Failed) {
            Text(s.installError ?: "", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            Button(onClick = vm::reinstall) { Text(stringResource(R.string.retry)) }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(4.dp)) }

        val list = rememberLazyListState()
        // Follow the output unless the user scrolled up to read.
        val atEnd = !list.canScrollForward
        LaunchedEffect(console.size) { if (console.isNotEmpty() && (atEnd || list.firstVisibleItemIndex == 0)) list.scrollToItem(console.lastIndex) }
        Box(
            Modifier.weight(1f).fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.shapes.large)
                .padding(10.dp),
        ) {
            if (console.isEmpty()) {
                Text(stringResource(R.string.console_empty), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LazyColumn(state = list, modifier = Modifier.fillMaxSize()) {
                itemsIndexed(console) { _, line -> Text(ansiLine(line), fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 14.sp) }
            }
        }
        var cmd by remember { mutableStateOf("") }
        val submit = { if (cmd.isNotBlank()) { vm.send(cmd.trim()); cmd = "" } }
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
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::import) }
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
        ElevatedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) { PublicAddress(vm, s.playitTunnelId, running) } }
    }
}

@Composable
private fun GatewayAddress(vm: ServerDetailViewModel, s: ServerEntity, running: Boolean) {
    val config by vm.gatewayConfig.collectAsStateWithLifecycle()
    val tunnels by vm.gatewayTunnels.collectAsStateWithLifecycle()
    var edit by remember { mutableStateOf(false) }
    var name by remember(s.gatewayName) { mutableStateOf(s.gatewayName ?: Gateway.cleanName(s.name)) }
    val on = s.gatewayName != null
    val domain = config.host

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().toggleable(on, enabled = on || Gateway.validName(name), role = Role.Switch) { v ->
                vm.setGatewayName(if (v) name else null)
            },
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.gateway_title), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.gateway_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = on, onCheckedChange = null, enabled = on || Gateway.validName(name))
        }
        if (!on) {
            OutlinedTextField(
                value = name, onValueChange = { name = it.lowercase().filter { c -> c in 'a'..'z' || c in '0'..'9' || c == '-' }.take(32) },
                singleLine = true, label = { Text(stringResource(R.string.gateway_name)) },
                suffix = { Text(".$domain") },
                isError = !Gateway.validName(name),
                supportingText = if (!Gateway.validName(name)) ({ Text(stringResource(R.string.gateway_name_rules)) }) else null,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            val t = tunnels[s.gatewayName]
            when {
                t?.error != null && !t.connected -> Text(
                    when (t.error) {
                        "name_taken" -> stringResource(R.string.gateway_name_taken)
                        "bad_access" -> stringResource(R.string.gateway_bad_access)
                        else -> t.error.orEmpty()
                    },
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall,
                )
                t?.address != null && t.connected -> {
                    CopyRow(t.address.orEmpty())
                    Text(stringResource(R.string.gateway_players, t.players), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                !running -> Text("${s.gatewayName}.$domain · " + stringResource(R.string.public_starts_with_server), style = MaterialTheme.typography.bodySmall)
                else -> Text(stringResource(R.string.gateway_connecting), style = MaterialTheme.typography.bodySmall)
            }
        }
        TextButton(onClick = { edit = true }) { Text(stringResource(R.string.gateway_settings, "${config.host}:${config.controlPort}")) }
    }
    if (edit) {
        var host by remember { mutableStateOf(config.host) }
        var port by remember { mutableStateOf(config.controlPort.toString()) }
        var access by remember { mutableStateOf(config.accessCode) }
        AlertDialog(
            onDismissRequest = { edit = false },
            title = { Text(stringResource(R.string.gateway_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(host, { host = it.trim() }, singleLine = true, label = { Text(stringResource(R.string.gateway_host)) })
                    OutlinedTextField(port, { port = it.filter(Char::isDigit).take(5) }, singleLine = true, label = { Text(stringResource(R.string.port)) })
                    OutlinedTextField(access, { access = it }, singleLine = true, label = { Text(stringResource(R.string.gateway_access)) })
                }
            },
            confirmButton = { TextButton(enabled = host.isNotBlank() && port.toIntOrNull() in 1..65535, onClick = { vm.setGatewayConfig(GatewayConfig(host, port.toInt(), access)); edit = false }) { Text(stringResource(R.string.save)) } },
            dismissButton = { TextButton(onClick = { edit = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun PublicAddress(vm: ServerDetailViewModel, tunnelId: String?, running: Boolean) {
    val linked by vm.playitLinked.collectAsStateWithLifecycle()
    val agent by vm.playitState.collectAsStateWithLifecycle()
    val busy by vm.publicBusy.collectAsStateWithLifecycle()
    val error by vm.publicError.collectAsStateWithLifecycle()
    val claim by vm.claim.collectAsStateWithLifecycle()
    val public = tunnelId != null

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().toggleable(public, enabled = !busy, role = Role.Switch) { on ->
                if (on && !linked) vm.linkPlayit() else vm.setPublic(on)
            },
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.playit_title), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.public_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = public, onCheckedChange = null, enabled = !busy)
        }
        if (public) {
            val tunnel = agent.tunnels.firstOrNull { it.id == tunnelId }
            when {
                tunnel?.disabled != null -> Text(stringResource(R.string.public_disabled, tunnel.disabled.orEmpty()), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                tunnel != null && tunnel.address.isNotBlank() -> CopyRow(tunnel.address)
                !running -> Text(stringResource(R.string.public_starts_with_server), style = MaterialTheme.typography.bodySmall)
                agent.error != null && !agent.connected -> Text(agent.error ?: "", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                else -> Text(stringResource(R.string.public_waiting), style = MaterialTheme.typography.bodySmall)
            }
            agent.notices.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary) }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        if (linked) TextButton(onClick = vm::unlinkPlayit, enabled = !public) { Text(stringResource(R.string.playit_unlink)) }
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

// ------------------------------------------------------------------------------------ settings

@Composable
private fun SettingsTab(
    vm: ServerDetailViewModel, s: ServerEntity, running: Boolean,
    onSettings: (Long) -> Unit, onProperties: (Long) -> Unit, onBack: () -> Unit,
) {
    var confirmDelete by remember { mutableStateOf(false) }
    val ready = s.installState == InstallState.Ready
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ListItem(
            modifier = Modifier.clickable { onSettings(s.id) },
            leadingContent = { Icon(Icons.Rounded.Tune, null) },
            headlineContent = { Text(stringResource(R.string.server_settings)) },
            supportingContent = { Text(stringResource(R.string.settings_startup_help)) },
        )
        if (!s.proxy) ListItem(
            modifier = Modifier.clickable(enabled = ready) { onProperties(s.id) },
            leadingContent = { Icon(Icons.Rounded.EditNote, null) },
            headlineContent = { Text("server.properties") },
            supportingContent = { Text(stringResource(R.string.settings_properties_help)) },
        )
        ListItem(
            modifier = Modifier.toggleable(s.autoRestart, role = Role.Switch, onValueChange = vm::setAutoRestart),
            leadingContent = { Icon(Icons.Rounded.RestartAlt, null) },
            headlineContent = { Text(stringResource(R.string.auto_restart)) },
            trailingContent = { Switch(checked = s.autoRestart, onCheckedChange = null) },
        )
        HorizontalDivider()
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
