package dev.xcrafttm.hostlet.ui.detail

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Landscape
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.xcrafttm.hostlet.R
import dev.xcrafttm.hostlet.ui.common.Choice
import dev.xcrafttm.hostlet.ui.common.Expressive
import dev.xcrafttm.hostlet.ui.common.Grouped
import dev.xcrafttm.hostlet.ui.common.popIn
import dev.xcrafttm.hostlet.ui.common.rememberArrivals
import dev.xcrafttm.hostlet.ui.common.segmentItemColors
import dev.xcrafttm.hostlet.ui.common.segmentOf

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun WorldsTab(proxy: Boolean, vm: WorldsViewModel = hiltViewModel()) {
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
        val arrivals = rememberArrivals()
        LazyColumn(verticalArrangement = Arrangement.spacedBy(Expressive.Gap)) {
            itemsIndexed(ui.worlds, key = { _, w -> w.name }) { index, w ->
                ListItem(
                    colors = segmentItemColors(),
                    modifier = Modifier.animateItem().popIn(index, arrivals, w.name).segmentOf(index, ui.worlds.size).clickable { actions = w },
                    leadingContent = { Icon(Icons.Rounded.Landscape, null, tint = if (w.active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) },
                    headlineContent = { Text(w.name) },
                    supportingContent = {
                        Text(
                            listOfNotNull(if (w.active) stringResource(R.string.worlds_active) else null, formatSize(w.size), formatTime(w.modified)).joinToString(" · "),
                            color = if (w.active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    trailingContent = { IconButton(onClick = { actions = w }) { Icon(Icons.Rounded.MoreVert, w.name) } },
                )
            }
            item(key = "pregen") {
                var radius by rememberSaveable { mutableStateOf(1000) }
                Grouped(
                    title = stringResource(R.string.pregen_title),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                ) {
                    row {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(stringResource(R.string.pregen_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Choice(listOf(500, 1000, 2000, 3000), radius, { stringResource(R.string.pregen_radius, it) }) { radius = it }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { vm.pregenerate(radius) }, enabled = !ui.busy) { Text(stringResource(R.string.pregen_go)) }
                                TextButton(onClick = vm::cancelPregeneration, enabled = !ui.busy && vm.running) { Text(stringResource(R.string.cancel)) }
                            }
                            ui.pregen?.let { Text(stringResource(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary) }
                        }
                    }
                }
            }
        }
    }
    actions?.let { w ->
        AlertDialog(
            onDismissRequest = { actions = null },
            title = { Text(w.name) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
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
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.worlds_new_help), style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(name, { name = it.filter { c -> c.isLetterOrDigit() || c in "_-" }.take(40) }, singleLine = true, label = { Text(stringResource(R.string.server_name)) })
                }
            },
            confirmButton = { TextButton(enabled = name.isNotBlank() && ui.worlds.none { it.name == name }, onClick = { vm.activate(name); create = false }) { Text(stringResource(R.string.ok)) } },
            dismissButton = { TextButton(onClick = { create = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
