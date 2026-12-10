package dev.xcrafttm.hostlet.ui.settings

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.xcrafttm.hostlet.R
import dev.xcrafttm.hostlet.ui.common.Choice
import dev.xcrafttm.hostlet.ui.common.Expressive
import dev.xcrafttm.hostlet.ui.common.segmentOf
import dev.xcrafttm.hostlet.ui.detail.ConfigDocument

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PropertiesScreen(onBack: () -> Unit, vm: PropertiesViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val savedText = stringResource(if (vm.running) R.string.saved_restart else R.string.saved)
    LaunchedEffect(ui.saved) { if (ui.saved) snackbar.showSnackbar(savedText) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("server.properties", fontFamily = FontFamily.Monospace) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
            )
        },
        floatingActionButton = {
            if (ui.changed) ExtendedFloatingActionButton(onClick = vm::save, icon = { Icon(Icons.Rounded.Save, null) }, text = { Text(stringResource(R.string.save)) })
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().imePadding()) {
            if (ui.missing && ui.loaded) {
                Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.properties_missing), style = MaterialTheme.typography.bodyLarge)
                }
                return@Column
            }
            OutlinedTextField(
                value = ui.search, onValueChange = vm::setSearch, singleLine = true,
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                placeholder = { Text(stringResource(R.string.search_settings)) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
            Choice(
                PropertyCategory.entries,
                ui.category,
                label = { c ->
                    stringResource(
                        when (c) {
                            PropertyCategory.All -> R.string.props_cat_all
                            PropertyCategory.Gameplay -> R.string.props_cat_gameplay
                            PropertyCategory.World -> R.string.props_cat_world
                            PropertyCategory.Access -> R.string.props_cat_access
                            PropertyCategory.Performance -> R.string.props_cat_performance
                            PropertyCategory.Advanced -> R.string.props_cat_advanced
                        },
                    )
                },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                onSelect = vm::setCategory,
            )
            LazyColumn(contentPadding = PaddingValues(top = 4.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(Expressive.Gap)) {
                itemsIndexed(ui.visible, key = { _, row -> row.key }) { i, row ->
                    PropertyItem(
                        row, managed = row.key in vm.managed,
                        modifier = Modifier.animateItem().segmentOf(i, ui.visible.size),
                        onReset = { vm.reset(row.key) },
                    ) { vm.set(row.key, it) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PropertyItem(row: PropertyRow, managed: Boolean, modifier: Modifier = Modifier, onReset: () -> Unit, onChange: (String) -> Unit) {
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    ConfigDocument.humanLabel(row.key),
                    style = MaterialTheme.typography.titleSmall,
                    color = if (row.changed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    row.key, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.outline,
                )
                val desc = if (managed) stringResource(R.string.managed_by_app) else row.doc?.description
                desc?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            if (row.changed && !managed) {
                IconButton(onClick = onReset) { Icon(Icons.Rounded.RestartAlt, stringResource(R.string.props_reset), tint = MaterialTheme.colorScheme.primary) }
            }
            if (row.isBoolean) {
                Spacer(Modifier.width(4.dp))
                Switch(checked = row.value == "true", onCheckedChange = { onChange(it.toString()) }, enabled = !managed)
            }
        }
        val choices = row.doc?.choices
        when {
            row.isBoolean -> Unit
            choices != null -> {
                var open by remember { mutableStateOf(false) }
                Box {
                    OutlinedTextField(
                        value = row.value, onValueChange = {}, readOnly = true, singleLine = true, enabled = !managed,
                        trailingIcon = { Icon(Icons.Rounded.ArrowDropDown, null) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    // Transparent layer: a read-only text field would swallow the click itself.
                    Box(Modifier.matchParentSize().clickable(enabled = !managed) { open = true })
                    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                        (choices + row.value).distinct().filter { it.isNotEmpty() }.forEach { c ->
                            DropdownMenuItem(text = { Text(c) }, onClick = { onChange(c); open = false })
                        }
                    }
                }
            }
            else -> {
                val numeric = row.doc?.min != null || row.doc?.max != null || (row.original.toLongOrNull() != null && row.original.isNotEmpty())
                val number = row.value.toLongOrNull()
                val outOfRange = number != null && ((row.doc?.min != null && number < row.doc.min) || (row.doc?.max != null && number > row.doc.max))
                OutlinedTextField(
                    value = row.value, onValueChange = onChange, singleLine = true, enabled = !managed,
                    isError = outOfRange,
                    supportingText = if (row.doc?.min != null && row.doc.max != null) ({ Text("${row.doc.min} – ${row.doc.max}") }) else null,
                    keyboardOptions = if (numeric) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
