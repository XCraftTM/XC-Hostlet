package dev.xcrafttm.hostlet.ui.detail

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.xcrafttm.hostlet.R
import dev.xcrafttm.hostlet.data.InstallState
import dev.xcrafttm.hostlet.data.ServerEntity
import dev.xcrafttm.hostlet.mcjars.Version
import dev.xcrafttm.hostlet.servers.Apps
import dev.xcrafttm.hostlet.servers.Pumpkin
import dev.xcrafttm.hostlet.servers.SoftwareCatalog
import dev.xcrafttm.hostlet.ui.common.Expressive
import dev.xcrafttm.hostlet.ui.common.GroupSwitch
import dev.xcrafttm.hostlet.ui.common.Grouped
import dev.xcrafttm.hostlet.ui.common.SoftwareIcon
import dev.xcrafttm.hostlet.ui.common.Tone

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
internal fun ManageItems(
    m: ManageState,
    vm: ServerDetailViewModel,
    s: ServerEntity,
    running: Boolean,
    hidden: List<Tab>,
    onSettings: (Long) -> Unit,
    onProperties: (Long) -> Unit,
    onBack: () -> Unit,
    onOpen: (Tab) -> Unit,
    close: () -> Unit,
) {
    val ready = s.installState == InstallState.Ready
    val working by vm.working.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val copySuffix = stringResource(R.string.copy_suffix)
    val pumpkin = Pumpkin.isPumpkin(s.software)
    @Composable
    fun item(label: String, icon: ImageVector, enabled: Boolean = true, danger: Boolean = false, onClick: () -> Unit) = DropdownMenuItem(
        text = { Text(label, color = if (danger) MaterialTheme.colorScheme.error else Color.Unspecified) },
        leadingIcon = { Icon(icon, null, tint = if (danger) MaterialTheme.colorScheme.error else LocalContentColor.current) },
        enabled = enabled, onClick = { close(); onClick() },
    )
    // Areas that are not in the bottom bar stay reachable here.
    if (hidden.isNotEmpty()) {
        HorizontalDivider()
        hidden.forEach { t -> item(stringResource(t.label), t.icon) { onOpen(t) } }
    }
    HorizontalDivider()
    val app = Apps.isApp(s.software)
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
                val send = Intent(Intent.ACTION_SEND).setType("application/zip")
                    .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                context.startActivity(Intent.createChooser(send, null))
            }, { m.error = it })
        }
    }
    val duplicateTitle = stringResource(R.string.duplicate_title); val duplicateText = stringResource(R.string.duplicate_confirm, s.name)
    item(duplicateTitle, Icons.Rounded.Folder, enabled = idle) { m.confirm = Triple(duplicateTitle, duplicateText) { vm.duplicate(copySuffix, { onBack() }, { m.error = it }) } }
    if (app) Unit
    else if (!pumpkin) item(stringResource(R.string.version_change), Icons.Rounded.Download, enabled = idle) { vm.loadVersions(); m.pickVersion = true }
    else item(stringResource(R.string.pumpkin_version), Icons.Rounded.Download, enabled = idle) { vm.loadPumpkinBuilds(); m.pickPumpkin = true }
    val reinstallTitle = stringResource(if (app) R.string.app_update_runtime else R.string.reinstall)
    val reinstallText = if (app) stringResource(R.string.app_update_runtime_confirm, Apps.name(s.software)) else stringResource(R.string.reinstall_confirm, s.buildName)
    item(reinstallTitle, Icons.Rounded.Download, enabled = !running && s.installState != InstallState.Installing) { m.confirm = Triple(reinstallTitle, reinstallText) { vm.reinstall() } }
    if (running) Text(stringResource(R.string.transfer_stop_first), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp).widthIn(max = 220.dp))
    HorizontalDivider()
    item(stringResource(R.string.delete), Icons.Rounded.Delete, enabled = s.installState != InstallState.Installing, danger = true) { m.confirmDelete = true }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ManageDialogs(m: ManageState, vm: ServerDetailViewModel, worlds: WorldsViewModel, s: ServerEntity, running: Boolean, bar: List<Tab>, onBack: () -> Unit) {
    if (m.features) {
        ModalBottomSheet(onDismissRequest = { m.features = false }) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(stringResource(R.string.features_title), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.features_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val any = vm.bedrockSupported(s) || vm.voiceSupported(s) || vm.viaSupported(s) || worlds.mapSupported
                if (!any) {
                    Text(stringResource(R.string.features_none), color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Grouped {
                        networkAddonRows(vm, s, running, switches = true)
                        if (vm.viaSupported(s)) row {
                            val via by vm.via.collectAsStateWithLifecycle()
                            Column {
                                GroupSwitch(stringResource(R.string.via_title), stringResource(R.string.via_help), via, icon = Icons.Rounded.SwapHoriz, tone = Tone.Secondary, onCheckedChange = vm::setVia)
                                if (via) Text(stringResource(R.string.addon_next_start), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp))
                            }
                        }
                        if (worlds.mapSupported) row {
                            val on by worlds.map.collectAsStateWithLifecycle()
                            val ui by worlds.ui.collectAsStateWithLifecycle()
                            Column {
                                GroupSwitch(stringResource(R.string.map_title), stringResource(R.string.map_help), on, icon = Icons.Rounded.Map, tone = Tone.Primary, onCheckedChange = worlds::setMap)
                                if (ui.changed && running) Text(stringResource(R.string.map_restart), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp))
                            }
                        }
                    }
                }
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
                Column(Modifier.verticalScroll(rememberScrollState())) {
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
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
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
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
    if (working) Dialog(onDismissRequest = {}) {
        Surface(shape = Expressive.Card) { Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { Text(stringResource(R.string.working)); LinearWavyProgressIndicator(Modifier.fillMaxWidth()) } }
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

/** Chooses and orders the tabs between Console and More (applies to every server). */
@Composable
internal fun BarDialog(current: List<Tab>, onSave: (List<Tab>) -> Unit, onDismiss: () -> Unit) {
    var chosen by remember { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.bar_edit)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.bar_edit_rule), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Grouped {
                    (chosen + Tab.pinnable.filter { it !in chosen }).forEach { t ->
                        val index = chosen.indexOf(t)
                        row(onClick = { chosen = if (index < 0) chosen + t else chosen - t }) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = index >= 0,
                                    onCheckedChange = { on -> chosen = if (on) chosen + t else chosen - t },
                                )
                                Icon(t.icon, null, Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(t.label), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                if (index >= 0) {
                                    IconButton(enabled = index > 0, onClick = { chosen = chosen.toMutableList().apply { add(index - 1, removeAt(index)) } }) { Icon(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.bar_up)) }
                                    IconButton(enabled = index < chosen.lastIndex, onClick = { chosen = chosen.toMutableList().apply { add(index + 1, removeAt(index)) } }) { Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.bar_down)) }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(chosen) }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/**
 * Changes what a server runs: another software (Paper to Purpur, to Fabric, ...), another
 * Minecraft version, or both, and whether its data stays or it starts over. A full page, because
 * it is three decisions with consequences, each explained where it is made.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
private fun SwitchDialog(vm: ServerDetailViewModel, s: ServerEntity, onDismiss: () -> Unit, onLeftOver: (List<String>) -> Unit, onError: (String) -> Unit) {
    val choices by vm.softwareChoices.collectAsStateWithLifecycle()
    val versions by vm.versions.collectAsStateWithLifecycle()
    var software by rememberSaveable { mutableStateOf(s.software) }
    var version by remember { mutableStateOf<Version?>(null) }
    var wipe by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.loadSoftware() }
    LaunchedEffect(software) { version = null; vm.loadVersionsOf(software) }
    val types = choices.orEmpty().toMap()
    fun name(id: String) = SoftwareCatalog.name(id, types[id])
    val changed = software != s.software || (version != null && version?.id != s.version) || wipe
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.version_change), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = { IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, stringResource(R.string.cancel)) } },
                )
            },
            bottomBar = {
                Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                    Button(
                        enabled = version != null && changed,
                        onClick = { val v = version ?: return@Button; onDismiss(); vm.switchSoftware(software, v, wipe, onLeftOver, onError) },
                        colors = if (wipe) ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError) else ButtonDefaults.buttonColors(),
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
                else Grouped(title = stringResource(R.string.switch_software)) {
                    list.forEach { (id, type) ->
                        row(onClick = { software = id }) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                SoftwareIcon(id, type, 40.dp)
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(type.name, style = MaterialTheme.typography.titleMedium)
                                    if (id == s.software) Text(stringResource(R.string.switch_current), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                }
                                RadioButton(selected = software == id, onClick = { software = id })
                            }
                        }
                    }
                }
                if (software != s.software && vm.softwareKind(software) != vm.softwareKind(s.software)) {
                    Text(
                        stringResource(R.string.switch_other_kind, name(software), name(s.software)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.tertiaryContainer, Expressive.segment(0, 1)).padding(14.dp),
                    )
                }

                // ---- which version
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.switch_version), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 6.dp))
                    val all = versions
                    when {
                        all == null -> LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                        all.isEmpty() -> Text(stringResource(R.string.switch_no_versions), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        else -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            all.take(40).forEach { v ->
                                FilterChip(
                                    selected = version?.id == v.id, onClick = { version = v },
                                    label = { Text(if (v.id == s.version && software == s.software) "${v.id} · ${stringResource(R.string.switch_current)}" else v.id) },
                                )
                            }
                        }
                    }
                }

                // ---- what happens to the data
                Grouped(title = stringResource(R.string.switch_data)) {
                    row(onClick = { wipe = false }) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.switch_keep), style = MaterialTheme.typography.titleMedium)
                                Text(stringResource(R.string.switch_keep_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            RadioButton(selected = !wipe, onClick = { wipe = false })
                        }
                    }
                    row(onClick = { wipe = true }) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.switch_wipe), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.error)
                                Text(stringResource(R.string.switch_wipe_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            RadioButton(selected = wipe, onClick = { wipe = true })
                        }
                    }
                }
            }
        }
    }
}
