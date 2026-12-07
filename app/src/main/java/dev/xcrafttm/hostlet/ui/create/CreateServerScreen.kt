package dev.xcrafttm.hostlet.ui.create

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.xcrafttm.hostlet.R
import dev.xcrafttm.hostlet.mcjars.Build
import dev.xcrafttm.hostlet.mcjars.Software
import dev.xcrafttm.hostlet.mcjars.SoftwareRole
import dev.xcrafttm.hostlet.mcjars.SoftwareTag
import dev.xcrafttm.hostlet.mcjars.SoftwareType
import dev.xcrafttm.hostlet.mcjars.Version
import dev.xcrafttm.hostlet.server.JvmFlagPreset
import dev.xcrafttm.hostlet.ui.common.SoftwareIcon
import dev.xcrafttm.hostlet.ui.common.formatDate
import dev.xcrafttm.hostlet.ui.common.formatMb

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CreateServerScreen(onClose: () -> Unit, onCreated: (Long) -> Unit, vm: CreateServerViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    BackHandler(enabled = ui.step != Step.Software) { vm.back() }

    Scaffold(
        topBar = {
            Column {
                MediumFlexibleTopAppBar(
                    title = { Text(stringResource(R.string.create_title)) },
                    subtitle = { Text(stringResource(stepTitle(ui.step))) },
                    navigationIcon = {
                        IconButton(onClick = { if (!vm.back()) onClose() }) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back))
                        }
                    },
                )
                LinearWavyProgressIndicator(
                    progress = { (ui.step.ordinal + 1) / Step.entries.size.toFloat() },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                )
            }
        },
    ) { pad ->
        AnimatedContent(
            targetState = ui.step,
            transitionSpec = {
                val forward = targetState.ordinal > initialState.ordinal
                (slideInHorizontally { if (forward) it else -it }) togetherWith (slideOutHorizontally { if (forward) -it else it })
            },
            modifier = Modifier.padding(pad).fillMaxSize(),
            label = "step",
        ) { step ->
            when (step) {
                Step.Software -> SoftwareStep(ui, vm::pickSoftware, vm::loadTypes, vm::openModpacks, if (vm.pumpkinAvailable) ({ vm.pickPumpkin(); Unit }) else null) { uri -> vm.importServer(uri, onCreated) }
                Step.Modpack -> ModpackStep(ui, vm::searchPacks, vm::pickPack)
                Step.Version -> VersionStep(ui, vm::setSearch, vm::setSnapshots, vm::pickVersion, { vm.loadVersions() })
                Step.Build -> BuildStep(ui, vm::pickBuild, { vm.loadBuilds() }, { vm.toSettings() })
                Step.Settings -> SettingsStep(ui, vm.maxMemoryMb, vm.availableMb, vm.deviceMb, vm::updateSettings) { vm.create(onCreated) }
            }
        }
    }
}

private fun stepTitle(step: Step) = when (step) {
    Step.Software -> R.string.step_software
    Step.Modpack -> R.string.step_modpack
    Step.Version -> R.string.step_version
    Step.Build -> R.string.step_build
    Step.Settings -> R.string.step_settings
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun <T> Loaded(load: Load<T>, retry: () -> Unit, content: @Composable (T) -> Unit) {
    when (load) {
        Load.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
        is Load.Failed -> Column(
            Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(stringResource(R.string.loading_failed, load.message), color = MaterialTheme.colorScheme.error)
            Spacer(Modifier.height(16.dp))
            Button(onClick = retry) { Text(stringResource(R.string.retry)) }
        }
        is Load.Ready -> content(load.value)
    }
}

// ------------------------------------------------------------------------------------ modpacks

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ModpackStep(ui: CreateUi, search: (String) -> Unit, pick: (dev.xcrafttm.hostlet.content.Hit) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        androidx.compose.material3.OutlinedTextField(
            value = ui.packQuery, onValueChange = search, singleLine = true,
            placeholder = { Text(stringResource(R.string.modpack_search)) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        )
        ui.packError?.let { Text(stringResource(R.string.modpack_failed, it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp)) }
        Loaded(ui.packs, { search(ui.packQuery) }) { packs ->
            androidx.compose.foundation.lazy.LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(packs.size, key = { packs[it].id }) { i ->
                    val p = packs[i]
                    ElevatedCard(onClick = { pick(p) }, enabled = ui.packLoading == null, modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            coil3.compose.AsyncImage(model = p.icon, contentDescription = null, modifier = Modifier.size(48.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(p.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(p.description, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (ui.packLoading == p.id) { Spacer(Modifier.width(8.dp)); LoadingIndicator() }
                        }
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------------------------ software

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SoftwareStep(ui: CreateUi, pick: (String) -> Unit, retry: () -> Unit, modpacks: () -> Unit, pumpkin: (() -> Unit)?, import: (android.net.Uri) -> Unit) = Loaded(ui.types, retry) { categories ->
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri -> uri?.let(import) }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(320.dp),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "modpack") {
            ElevatedCard(onClick = modpacks, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(androidx.compose.material.icons.Icons.Rounded.Inventory2, null, Modifier.size(44.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.modpack_title), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.modpack_help), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        if (pumpkin != null) item(span = { GridItemSpan(maxLineSpan) }, key = "pumpkin") {
            ElevatedCard(onClick = pumpkin, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("🎃", style = MaterialTheme.typography.headlineLarge, modifier = Modifier.size(44.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Pumpkin", style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.pumpkin_help), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }, key = "import") {
            ElevatedCard(onClick = { picker.launch(arrayOf("application/zip", "application/octet-stream")) }, enabled = !ui.creating, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(androidx.compose.material.icons.Icons.Rounded.Download, null, Modifier.size(44.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.import_server_title), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.import_server_help), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        ui.importError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                    }
                    if (ui.creating) LoadingIndicator()
                }
            }
        }
        categories.forEach { (category, types) ->
            item(span = { GridItemSpan(maxLineSpan) }, key = "h-$category") {
                Text(
                    categoryLabel(category), style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp),
                )
            }
            items(types.entries.toList(), key = { it.key }) { (id, type) -> SoftwareCard(id, type) { pick(id) } }
        }
    }
}

@Composable
private fun categoryLabel(category: String) = when (category) {
    "recommended" -> stringResource(R.string.category_recommended)
    "established" -> stringResource(R.string.category_established)
    "experimental" -> stringResource(R.string.category_experimental)
    "miscellaneous" -> stringResource(R.string.category_miscellaneous)
    "limbos" -> stringResource(R.string.category_limbos)
    else -> category.replaceFirstChar { it.uppercase() }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SoftwareCard(id: String, type: SoftwareType, onClick: () -> Unit) {
    val info = Software.info(id, type)
    ElevatedCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SoftwareIcon(id, type, 44.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(type.name, style = MaterialTheme.typography.titleMedium)
                    if (type.deprecated || type.experimental) {
                        Text(
                            stringResource(if (type.deprecated) R.string.deprecated else R.string.experimental),
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
            type.description?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                when (info.role) {
                    SoftwareRole.Proxy -> Tag(stringResource(R.string.role_proxy))
                    SoftwareRole.Limbo -> Tag(stringResource(R.string.role_limbo))
                    SoftwareRole.Server -> Unit
                }
                if (info.mods.isNotEmpty()) Tag(stringResource(R.string.mods, info.mods.joinToString()))
                if (info.plugins.isNotEmpty()) Tag(stringResource(R.string.plugins, info.plugins.joinToString()))
                if (info.role == SoftwareRole.Server && info.mods.isEmpty() && info.plugins.isEmpty()) Tag(stringResource(R.string.vanilla_only))
                info.fork?.let { Tag(stringResource(R.string.fork_of, it)) }
                info.tags.forEach { Tag(tagLabel(it)) }
            }
        }
    }
}

@Composable
private fun Tag(text: String) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.small) {
        Text(text, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
    }
}

@Composable
private fun tagLabel(tag: SoftwareTag) = stringResource(
    when (tag) {
        SoftwareTag.Official -> R.string.tag_official
        SoftwareTag.Performance -> R.string.tag_performance
        SoftwareTag.Multithreaded -> R.string.tag_multithreaded
        SoftwareTag.Configurable -> R.string.tag_configurable
        SoftwareTag.Gameplay -> R.string.tag_gameplay
        SoftwareTag.Lightweight -> R.string.tag_lightweight
        SoftwareTag.Technical -> R.string.tag_technical
        SoftwareTag.Slime -> R.string.tag_slime
        SoftwareTag.Legacy -> R.string.tag_legacy
        SoftwareTag.Modern -> R.string.tag_modern
    },
)

// ------------------------------------------------------------------------------------- version

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VersionStep(
    ui: CreateUi,
    search: (String) -> Unit,
    snapshots: (Boolean) -> Unit,
    pick: (Version) -> Unit,
    retry: () -> Unit,
) = Column(Modifier.fillMaxSize()) {
    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = ui.search, onValueChange = search, singleLine = true,
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            placeholder = { Text(stringResource(R.string.search_versions)) },
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Switch(checked = ui.snapshots, onCheckedChange = snapshots)
            Text(stringResource(R.string.snapshots), style = MaterialTheme.typography.labelSmall)
        }
    }
    Loaded(ui.versions, retry) { versions ->
        if (versions.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(stringResource(R.string.no_versions)) }
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                items(versions, key = { it.id }) { v ->
                    ListItem(
                        modifier = Modifier.clickable { pick(v) },
                        headlineContent = { Text(v.id, style = MaterialTheme.typography.titleMedium) },
                        supportingContent = {
                            Text(
                                listOfNotNull(
                                    stringResource(if (v.type == "RELEASE") R.string.release else R.string.snapshot),
                                    formatDate(v.created),
                                    stringResource(R.string.builds_count, v.builds),
                                    if (!v.supported) stringResource(R.string.unsupported) else null,
                                ).joinToString(" · "),
                            )
                        },
                        trailingContent = { Tag(stringResource(R.string.java_version, v.java)) },
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}

// --------------------------------------------------------------------------------------- build

@Composable
private fun BuildStep(ui: CreateUi, pick: (Build) -> Unit, retry: () -> Unit, next: () -> Unit) = Column(Modifier.fillMaxSize()) {
    Box(Modifier.weight(1f)) {
        Loaded(ui.builds, retry) { builds ->
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(builds, key = { it.uuid }) { b -> BuildCard(b, selected = ui.build?.uuid == b.uuid, latest = b == builds.first()) { pick(b) } }
            }
        }
    }
    ui.build?.takeIf { it.experimental }?.let {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Warning, null, tint = MaterialTheme.colorScheme.error)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.experimental_build_warning), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
    }
    Button(onClick = next, enabled = ui.build != null, modifier = Modifier.fillMaxWidth().padding(16.dp).navigationBarsPadding()) {
        Text(stringResource(R.string.next))
    }
}

@Composable
private fun BuildCard(b: Build, selected: Boolean, latest: Boolean, onClick: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Card(
        onClick = onClick,
        colors = if (selected) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer) else CardDefaults.cardColors(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = selected, onClick = onClick)
                Column(Modifier.weight(1f)) {
                    Text(b.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        listOfNotNull(
                            formatDate(b.created),
                            if (latest) stringResource(R.string.latest) else null,
                            stringResource(if (b.experimental) R.string.experimental else R.string.stable),
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (b.experimental) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (b.changes.size > 2) {
                    IconButton(onClick = { expanded = !expanded }) {
                        Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                    }
                }
            }
            val changes = if (expanded) b.changes else b.changes.take(2)
            if (changes.isEmpty()) {
                Text(stringResource(R.string.no_changes), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 48.dp))
            } else changes.forEach {
                Text("• $it", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 48.dp), maxLines = if (expanded) 6 else 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

// ------------------------------------------------------------------------------------ settings

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SettingsStep(ui: CreateUi, maxMemoryMb: Int, availableMb: Int, deviceMb: Int, update: ((Settings) -> Settings) -> Unit, create: () -> Unit) {
    val s = ui.settings
    var advanced by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).imePadding(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SoftwareIcon(ui.software ?: "", ui.type, 40.dp)
            Spacer(Modifier.width(12.dp))
            Text(
                stringResource(R.string.summary, ui.type?.name ?: ui.software ?: "", ui.version?.id ?: "", ui.build?.name ?: "", ui.build?.java ?: ui.version?.java ?: 0),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        OutlinedTextField(
            value = s.name, onValueChange = { v -> update { it.copy(name = v.take(64)) } }, singleLine = true,
            label = { Text(stringResource(R.string.server_name)) }, modifier = Modifier.fillMaxWidth(),
        )
        Column {
            Text(stringResource(R.string.memory, formatMb(s.memoryMb)), style = MaterialTheme.typography.titleSmall)
            Slider(
                value = s.memoryMb.toFloat(),
                onValueChange = { v -> update { it.copy(memoryMb = (v / 256).toInt() * 256) } },
                valueRange = 512f..maxMemoryMb.toFloat().coerceAtLeast(513f), enabled = maxMemoryMb > 512,
            )
            Text(stringResource(R.string.memory_help, formatMb(availableMb), formatMb(deviceMb)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        OutlinedTextField(
            value = s.port, onValueChange = { v -> update { it.copy(port = v.filter(Char::isDigit).take(5)) } }, singleLine = true,
            label = { Text(stringResource(R.string.port)) },
            isError = ui.portValue == null,
            supportingText = if (ui.portValue == null) ({ Text(stringResource(R.string.port_invalid)) }) else null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        Column {
            Text(stringResource(R.string.jvm_flags), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                JvmFlagPreset.entries.forEach { p ->
                    ToggleButton(checked = s.preset == p, onCheckedChange = { update { it.copy(preset = p) } }, modifier = Modifier.weight(1f)) {
                        Text(
                            stringResource(
                                when (p) {
                                    JvmFlagPreset.None -> R.string.jvm_none
                                    JvmFlagPreset.Aikar -> R.string.jvm_aikar
                                    JvmFlagPreset.Velocity -> R.string.jvm_velocity
                                },
                            ),
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        TextButton(onClick = { advanced = !advanced }) {
            Icon(if (advanced) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.advanced))
        }
        AnimatedVisibility(advanced) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = s.customFlags, onValueChange = { v -> update { it.copy(customFlags = v) } },
                    label = { Text(stringResource(R.string.custom_jvm_flags)) },
                    isError = ui.flagsError != null, supportingText = ui.flagsError?.let { { Text(it) } },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = s.serverArgs, onValueChange = { v -> update { it.copy(serverArgs = v) } }, singleLine = true,
                    label = { Text(stringResource(R.string.server_args)) }, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = s.stopCommand, onValueChange = { v -> update { it.copy(stopCommand = v) } }, singleLine = true,
                    label = { Text(stringResource(R.string.stop_command)) }, modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        if (!ui.proxy) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().toggleable(s.eula, role = Role.Switch) { v -> update { it.copy(eula = v) } },
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.eula_accept), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.eula_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = s.eula, onCheckedChange = null)
            }
        }
        Button(onClick = create, enabled = ui.canCreate, modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
            Text(stringResource(R.string.create_install))
        }
    }
}
