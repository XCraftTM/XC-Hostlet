package dev.xcrafttm.hostlet.ui.detail

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.xcrafttm.hostlet.R
import dev.xcrafttm.hostlet.ui.common.Expressive
import dev.xcrafttm.hostlet.ui.common.popIn
import dev.xcrafttm.hostlet.ui.common.rememberArrivals
import dev.xcrafttm.hostlet.ui.common.segmentItemColors
import dev.xcrafttm.hostlet.ui.common.segmentOf
import java.text.DateFormat
import java.util.Date

internal fun formatSize(bytes: Long): String = when {
    bytes >= 1 shl 30 -> "%.1f GB".format(bytes / (1 shl 30).toFloat())
    bytes >= 1 shl 20 -> "%.1f MB".format(bytes / (1 shl 20).toFloat())
    bytes >= 1 shl 10 -> "%d KB".format(bytes shr 10)
    else -> "$bytes B"
}

internal fun formatTime(ms: Long): String = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(ms))

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun FilesTab(vm: FilesViewModel = hiltViewModel()) {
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
            // Search inside the current folder (by filename and/or key/value content)
            OutlinedTextField(
                value = ui.searchQuery,
                onValueChange = vm::setSearchQuery,
                singleLine = true,
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = {
                    if (ui.searchQuery.isNotEmpty()) {
                        IconButton(onClick = vm::clearSearch) { Icon(Icons.Rounded.Close, stringResource(R.string.clear)) }
                    }
                },
                placeholder = { Text(stringResource(R.string.files_search_hint)) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            )
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    FileSearchMode.Both to R.string.files_search_both,
                    FileSearchMode.Name to R.string.files_search_name,
                    FileSearchMode.Content to R.string.files_search_content,
                ).forEach { (mode, labelRes) ->
                    FilterChip(
                        selected = ui.searchMode == mode,
                        onClick = { vm.setSearchMode(mode) },
                        label = { Text(stringResource(labelRes)) },
                    )
                }
            }
            if (ui.busy || ui.searching) LinearWavyProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp))
            ui.message?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp)) }

            val activeSearch = ui.searchQuery.isNotBlank()
            if (activeSearch) {
                if (ui.searchResults.isEmpty() && !ui.searching) {
                    Text(stringResource(R.string.files_search_empty), modifier = Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                LazyColumn(contentPadding = PaddingValues(top = 4.dp, bottom = 88.dp), verticalArrangement = Arrangement.spacedBy(Expressive.Gap)) {
                    itemsIndexed(ui.searchResults, key = { _, hit -> hit.relativePath }) { index, hit ->
                        ListItem(
                            colors = segmentItemColors(),
                            modifier = Modifier.animateItem().segmentOf(index, ui.searchResults.size).clickable {
                                if (hit.directory) {
                                    vm.clearSearch()
                                    vm.goTo(hit.relativePath)
                                } else {
                                    val filter = if (hit.snippets.isNotEmpty()) ui.searchQuery.trim() else ""
                                    vm.openPath(hit.relativePath, initialFilter = filter)
                                }
                            },
                            leadingContent = {
                                Icon(
                                    if (hit.directory) Icons.Rounded.Folder else Icons.AutoMirrored.Rounded.InsertDriveFile,
                                    null,
                                    tint = if (hit.directory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                            headlineContent = { Text(hit.displayPath, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = FontFamily.Monospace) },
                            supportingContent = if (hit.snippets.isNotEmpty()) {
                                {
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        hit.snippets.forEach { s ->
                                            Text(
                                                "L${s.line}: ${s.text}",
                                                style = MaterialTheme.typography.bodySmall,
                                                fontFamily = FontFamily.Monospace,
                                                color = MaterialTheme.colorScheme.primary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            } else null,
                        )
                    }
                }
            } else {
                if (ui.entries.isEmpty()) {
                    Text(stringResource(R.string.files_empty), modifier = Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                val arrivals = rememberArrivals()
                LazyColumn(contentPadding = PaddingValues(top = 4.dp, bottom = 88.dp), verticalArrangement = Arrangement.spacedBy(Expressive.Gap)) {
                    itemsIndexed(ui.entries, key = { _, e -> e.name }) { index, e ->
                        ListItem(
                            colors = segmentItemColors(),
                            modifier = Modifier.animateItem().popIn(index, arrivals, e.name).segmentOf(index, ui.entries.size).clickable { if (e.directory) vm.enter(e.name) else if (vm.isText(e)) vm.open(e.name) else actions = e },
                            leadingContent = { Icon(if (e.directory) Icons.Rounded.Folder else Icons.AutoMirrored.Rounded.InsertDriveFile, null, tint = if (e.directory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) },
                            headlineContent = { Text(e.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            supportingContent = { Text(if (e.directory) formatTime(e.modified) else "${formatSize(e.size)} · ${formatTime(e.modified)}") },
                            trailingContent = { IconButton(onClick = { actions = e }) { Icon(Icons.Rounded.MoreVert, e.name) } },
                        )
                    }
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
                Column(Modifier.verticalScroll(rememberScrollState())) {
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
