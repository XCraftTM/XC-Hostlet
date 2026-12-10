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
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.xcrafttm.hostlet.R
import dev.xcrafttm.hostlet.ui.common.Expressive
import dev.xcrafttm.hostlet.ui.common.popIn
import dev.xcrafttm.hostlet.ui.common.rememberArrivals
import dev.xcrafttm.hostlet.ui.common.segmentItemColors
import dev.xcrafttm.hostlet.ui.common.segmentOf

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun BackupsTab(vm: BackupsViewModel = hiltViewModel()) {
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
        val arrivals = rememberArrivals()
        LazyColumn(verticalArrangement = Arrangement.spacedBy(Expressive.Gap)) {
            itemsIndexed(ui.backups, key = { _, b -> b.name }) { index, b ->
                ListItem(
                    colors = segmentItemColors(),
                    modifier = Modifier.animateItem().popIn(index, arrivals, b.name).segmentOf(index, ui.backups.size).clickable { actions = b },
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
                Column(Modifier.verticalScroll(rememberScrollState())) {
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
