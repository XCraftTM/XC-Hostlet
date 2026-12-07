package dev.xcrafttm.hostlet.ui.detail

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import dev.xcrafttm.hostlet.R

@Composable
private fun kindLabel(kind: ContentKind) = stringResource(
    when (kind) {
        ContentKind.Plugins -> R.string.content_plugins
        ContentKind.Mods -> R.string.content_mods
        ContentKind.Datapacks -> R.string.content_datapacks
    },
)

@Composable
private fun ProjectIcon(url: String?) {
    val shape = RoundedCornerShape(10.dp)
    if (url == null) Icon(Icons.Rounded.Extension, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    else AsyncImage(model = url, contentDescription = null, modifier = Modifier.size(40.dp).clip(shape))
}

/** Plugins, mods and datapacks: installed files with updates, and the Modrinth store. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ContentTab(running: Boolean, vm: ContentViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf<String?>(null) }
    val kind = ui.kind
    if (kind == null) {
        Text(stringResource(R.string.content_none), modifier = Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    Column(Modifier.fillMaxSize().imePadding()) {
        Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (ui.kinds.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                ui.kinds.forEach { k -> ToggleButton(checked = kind == k, onCheckedChange = { vm.setKind(k) }, modifier = Modifier.weight(1f)) { Text(kindLabel(k), maxLines = 1) } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                ToggleButton(checked = !ui.discover, onCheckedChange = { vm.setDiscover(false) }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.content_installed, ui.installed.size)) }
                ToggleButton(checked = ui.discover, onCheckedChange = { vm.setDiscover(true) }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.content_discover)) }
            }
            if (ui.changed && running) Text(stringResource(R.string.content_restart), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
            ui.message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        }
        if (!ui.discover) {
            val updates = ui.installed.count { it.update != null }
            if (updates > 0) FilledTonalButton(onClick = vm::updateAll, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                Icon(Icons.Rounded.Update, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.content_update_all, updates))
            }
            if (ui.loading) LinearWavyProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 12.dp))
            if (ui.installed.isEmpty() && !ui.loading) Text(stringResource(R.string.content_empty), modifier = Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                items(ui.installed, key = { it.file }) { item ->
                    ListItem(
                        modifier = Modifier.clickable { selected = item.file },
                        leadingContent = { ProjectIcon(item.icon) },
                        headlineContent = { Text(item.title ?: item.file.removeSuffix(".disabled"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = {
                            Text(
                                listOfNotNull(
                                    item.version,
                                    if (!item.enabled) stringResource(R.string.content_disabled) else null,
                                    item.update?.let { stringResource(R.string.content_update_to, it.number) },
                                    if (item.projectId == null && !ui.loading) stringResource(R.string.content_unknown) else null,
                                ).joinToString(" · ").ifEmpty { item.file },
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = if (item.update != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        trailingContent = {
                            if (item.update != null) {
                                if ((item.projectId ?: item.file) in ui.busy) LoadingIndicator(Modifier.size(32.dp))
                                else FilledTonalIconButton(onClick = { vm.update(item) }) { Icon(Icons.Rounded.Update, stringResource(R.string.content_update)) }
                            }
                        },
                    )
                    HorizontalDivider()
                }
            }
        } else {
            OutlinedTextField(
                value = ui.query, onValueChange = vm::setQuery, singleLine = true,
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                placeholder = { Text(stringResource(R.string.content_search, kindLabel(kind))) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            )
            if (ui.searching) LinearWavyProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 12.dp))
            val installed = ui.installed.mapNotNull { it.projectId }.toSet()
            LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                items(ui.hits, key = { it.id }) { hit ->
                    ListItem(
                        leadingContent = { ProjectIcon(hit.icon) },
                        headlineContent = { Text(hit.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = {
                            Column {
                                Text(hit.description, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text("${hit.author} · ${formatCount(hit.downloads)} ↓", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                            }
                        },
                        trailingContent = {
                            when {
                                hit.id in ui.busy -> LoadingIndicator(Modifier.size(32.dp))
                                hit.id in installed -> Icon(Icons.Rounded.Check, stringResource(R.string.content_installed_mark), tint = MaterialTheme.colorScheme.primary)
                                else -> FilledTonalIconButton(onClick = { vm.install(hit.id) }) { Icon(Icons.Rounded.Download, stringResource(R.string.content_install)) }
                            }
                        },
                    )
                    HorizontalDivider()
                }
            }
        }
    }
    ui.installed.firstOrNull { it.file == selected }?.let { item ->
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(item.title ?: item.file, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column {
                    Text(item.file, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (item.update != null) TextButton(onClick = { vm.update(item); selected = null }) { Text(stringResource(R.string.content_update_to, item.update.number)) }
                    TextButton(onClick = { vm.toggle(item); selected = null }) { Text(stringResource(if (item.enabled) R.string.content_disable else R.string.content_enable)) }
                    TextButton(onClick = { vm.delete(item); selected = null }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = { TextButton(onClick = { selected = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

private fun formatCount(n: Long): String = when {
    n >= 1_000_000 -> "%.1f M".format(n / 1_000_000f)
    n >= 1_000 -> "%.1f k".format(n / 1_000f)
    else -> "$n"
}
