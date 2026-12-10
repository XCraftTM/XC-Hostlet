package dev.xcrafttm.hostlet.ui.create

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import dev.xcrafttm.hostlet.mcjars.Build
import dev.xcrafttm.hostlet.mcjars.Software
import dev.xcrafttm.hostlet.mcjars.SoftwareRole
import dev.xcrafttm.hostlet.mcjars.SoftwareTag
import dev.xcrafttm.hostlet.mcjars.SoftwareType
import dev.xcrafttm.hostlet.mcjars.Version
import dev.xcrafttm.hostlet.ui.common.Expressive
import dev.xcrafttm.hostlet.ui.common.HCard
import dev.xcrafttm.hostlet.ui.common.IconBadge
import dev.xcrafttm.hostlet.ui.common.SoftwareIcon
import dev.xcrafttm.hostlet.ui.common.Tone
import dev.xcrafttm.hostlet.ui.common.formatDate
import dev.xcrafttm.hostlet.ui.common.jelly
import dev.xcrafttm.hostlet.ui.common.popIn
import dev.xcrafttm.hostlet.ui.common.rememberArrivals
import dev.xcrafttm.hostlet.ui.common.segmentItemColors
import dev.xcrafttm.hostlet.ui.common.segmentOf
import dev.xcrafttm.hostlet.ui.common.softSpring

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
                    // How far along this server's own steps (they differ by what is created).
                    progress = { ((if (ui.step == Step.Build) ui.flow.indexOf(Step.Version) else ui.flow.indexOf(ui.step)).coerceAtLeast(0) + 1) / ui.flow.size.toFloat() },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                )
            }
        },
    ) { pad ->
        AnimatedContent(
            targetState = ui.step,
            transitionSpec = {
                val forward = targetState.ordinal > initialState.ordinal
                (slideInHorizontally(softSpring()) { if (forward) it else -it } + fadeIn()) togetherWith
                    (slideOutHorizontally(softSpring()) { if (forward) -it else it } + fadeOut())
            },
            modifier = Modifier.padding(pad).fillMaxSize(),
            label = "step",
        ) { step ->
            when (step) {
                Step.Software -> SoftwareStep(ui, vm::pickSoftware, vm::applyPreset, vm::loadTypes, vm::openModpacks, if (vm.pumpkinAvailable) ({ vm.pickPumpkin(); Unit }) else null, if (vm.pumpkinAvailable) ({ kind -> vm.pickApp(kind); Unit }) else null) { uri -> vm.importServer(uri, onCreated) }
                Step.Modpack -> ModpackStep(ui, vm::searchPacks, vm::pickPack)
                Step.Version -> VersionStep(ui, vm::setSearch, vm::setSnapshots, { vm.pickVersion(it) }, { vm.loadVersions() })
                Step.Build -> BuildStep(ui, vm::pickBuild, { vm.loadBuilds() }, { vm.toSettings() })
                Step.App -> AppStep(ui, vm::updateSettings, vm::pickSource, vm::clearSource, vm::next)
                Step.Basics -> BasicsStep(ui, vm.maxMemoryMb, vm.availableMb, vm.deviceMb, vm::updateSettings, vm::next)
                Step.Game -> GameStep(ui, vm::updateSettings, vm::next)
                Step.Features -> FeaturesStep(ui, vm.bedrockOffered, vm.voiceOffered, vm.viaOffered, vm.mapOffered, vm::updateSettings, vm::next)
                Step.Review -> ReviewStep(ui, vm.bedrockOffered, vm.voiceOffered, vm.viaOffered, vm.mapOffered, vm::chooseBuild, vm::goTo, vm::updateSettings) { vm.create(onCreated) }
            }
        }
    }
}

private fun stepTitle(step: Step) = when (step) {
    Step.Software -> R.string.step_software
    Step.Modpack -> R.string.step_modpack
    Step.Version -> R.string.step_version
    Step.Build -> R.string.step_build
    Step.App -> R.string.step_app
    Step.Basics -> R.string.step_basics
    Step.Game -> R.string.step_game
    Step.Features -> R.string.features_title
    Step.Review -> R.string.step_review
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
                    dev.xcrafttm.hostlet.ui.common.HCard(onClick = { pick(p) }, enabled = ui.packLoading == null, modifier = Modifier.fillMaxWidth()) {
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

/** A small tile for the ways to start that are not a plain server software. */
@Composable
private fun StartTile(icon: @Composable () -> Unit, label: String, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, enabled = enabled, color = MaterialTheme.colorScheme.surfaceContainerLow, shape = RoundedCornerShape(22.dp), modifier = modifier.jelly(0.96f)) {
        Column(Modifier.padding(vertical = 14.dp, horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            icon()
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * Reorders mcjars categories so phone-friendly, actively maintained servers (Leaf, Paper, Purpur,
 * Fabric, NeoForge, Vanilla, Velocity) appear first under Recommended and niche/legacy jars stay lower.
 */
internal fun prioritizeSoftwareCategories(raw: Map<String, Map<String, SoftwareType>>): List<Pair<String, Map<String, SoftwareType>>> {
    val all = LinkedHashMap<String, SoftwareType>()
    raw.values.forEach { all.putAll(it) }
    val topOrder = listOf("LEAF", "PAPER", "PURPUR", "FABRIC", "NEOFORGE", "VANILLA", "VELOCITY")
    val top = LinkedHashMap<String, SoftwareType>()
    topOrder.forEach { id -> all[id]?.let { top[id] = it } }
    val out = ArrayList<Pair<String, Map<String, SoftwareType>>>()
    if (top.isNotEmpty()) out += "recommended" to top
    raw.forEach { (category, types) ->
        val rest = types.filterKeys { it !in top }
        if (rest.isNotEmpty()) out += (if (category == "recommended") "established" else category) to rest
    }
    // Merge any duplicate category keys (e.g. remaining recommended items folded into established).
    val merged = LinkedHashMap<String, LinkedHashMap<String, SoftwareType>>()
    out.forEach { (cat, map) -> merged.getOrPut(cat) { LinkedHashMap() }.putAll(map) }
    return merged.entries.map { it.key to it.value }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SoftwareStep(
    ui: CreateUi,
    pick: (String) -> Unit,
    preset: (ServerPreset) -> Unit,
    retry: () -> Unit,
    modpacks: () -> Unit,
    pumpkin: (() -> Unit)?,
    app: ((String) -> Unit)?,
    import: (android.net.Uri) -> Unit,
) = Loaded(ui.types, retry) { rawCategories ->
    val categories = remember(rawCategories) { prioritizeSoftwareCategories(rawCategories) }
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri -> uri?.let(import) }
    androidx.compose.foundation.lazy.LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item(key = "presets") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.wizard_presets_title), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 4.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PresetCard(Icons.Rounded.Group, Tone.Primary, stringResource(R.string.preset_smp_title), stringResource(R.string.preset_smp_sub), !ui.creating) { preset(ServerPreset.FriendsSmp) }
                    PresetCard(Icons.Rounded.Devices, Tone.Tertiary, stringResource(R.string.preset_crossplay_title), stringResource(R.string.preset_crossplay_sub), !ui.creating) { preset(ServerPreset.CrossPlay) }
                    PresetCard(Icons.Rounded.AutoAwesome, Tone.Secondary, stringResource(R.string.preset_creative_title), stringResource(R.string.preset_creative_sub), !ui.creating) { preset(ServerPreset.CreativeBuild) }
                    PresetCard(Icons.Rounded.Extension, Tone.Primary, stringResource(R.string.preset_modded_title), stringResource(R.string.preset_modded_sub), !ui.creating) { preset(ServerPreset.ModdedCoop) }
                }
            }
        }
        item(key = "start") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StartTile({ IconBadge(Icons.Rounded.Inventory2, tone = Tone.Tertiary, size = 44.dp) }, stringResource(R.string.start_modpack), !ui.creating, Modifier.weight(1f), modpacks)
                if (pumpkin != null) StartTile({ SoftwareIcon(dev.xcrafttm.hostlet.servers.Pumpkin.SOFTWARE, null, 44.dp) }, "Pumpkin", !ui.creating, Modifier.weight(1f), pumpkin)
                StartTile({ if (ui.creating) LoadingIndicator(Modifier.size(44.dp)) else IconBadge(Icons.Rounded.Download, tone = Tone.Secondary, size = 44.dp) }, stringResource(R.string.start_import), !ui.creating, Modifier.weight(1f)) { picker.launch(arrayOf("application/zip", "application/octet-stream")) }
            }
            ui.importError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 4.dp)) }
        }
        // Not Minecraft: programs of your own, e.g. a Discord bot.
        if (app != null) item(key = "apps") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.start_apps), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(dev.xcrafttm.hostlet.servers.Apps.NODE, dev.xcrafttm.hostlet.servers.Apps.PYTHON).forEach { kind ->
                        StartTile({ SoftwareIcon(kind, null, 40.dp) }, dev.xcrafttm.hostlet.servers.Apps.name(kind), !ui.creating, Modifier.weight(1f)) { app(kind) }
                    }
                }
            }
        }
        categories.forEach { (category, types) ->
            item(key = "c-$category") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(categoryLabel(category), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
                    // One connected block per group, a segment per software.
                    Column(verticalArrangement = Arrangement.spacedBy(dev.xcrafttm.hostlet.ui.common.Expressive.Gap)) {
                        types.entries.forEachIndexed { i, (id, type) ->
                            Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = dev.xcrafttm.hostlet.ui.common.Expressive.segment(i, types.size)) {
                                val badge = when (id) {
                                    "LEAF" -> stringResource(R.string.wizard_best_phone)
                                    "PAPER" -> stringResource(R.string.category_recommended)
                                    else -> null
                                }
                                SoftwareRow(id, type, badge = badge) { pick(id) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PresetCard(icon: androidx.compose.ui.graphics.vector.ImageVector, tone: Tone, title: String, subtitle: String, enabled: Boolean, onClick: () -> Unit) {
    Surface(onClick = onClick, enabled = enabled, color = MaterialTheme.colorScheme.surfaceContainerLow, shape = RoundedCornerShape(22.dp), modifier = Modifier.width(196.dp).jelly(0.96f)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            IconBadge(icon, tone = tone, size = 38.dp)
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun SoftwareRow(id: String, type: SoftwareType, badge: String?, onClick: () -> Unit) {
    val info = Software.info(id, type)
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        SoftwareIcon(id, type, 34.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(type.name, style = MaterialTheme.typography.titleSmall)
                if (badge != null) Text(badge, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                if (type.deprecated || type.experimental) Text(stringResource(if (type.deprecated) R.string.deprecated else R.string.experimental), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
            }
            type.description?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Spacer(Modifier.width(8.dp))
        // What it is for, in one word.
        Tag(
            when {
                info.role == SoftwareRole.Proxy -> stringResource(R.string.role_proxy)
                info.role == SoftwareRole.Limbo -> stringResource(R.string.role_limbo)
                info.mods.isNotEmpty() && info.plugins.isNotEmpty() -> stringResource(R.string.kind_both)
                info.mods.isNotEmpty() -> stringResource(R.string.kind_mods)
                info.plugins.isNotEmpty() -> stringResource(R.string.kind_plugins)
                else -> stringResource(R.string.vanilla_only)
            },
        )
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

@Composable
private fun Tag(text: String) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.small) {
        Text(text, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp))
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
            val arrivals = rememberArrivals()
            LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(Expressive.Gap)) {
                itemsIndexed(versions, key = { _, v -> v.id }) { i, v ->
                    ListItem(
                        colors = segmentItemColors(),
                        modifier = Modifier.animateItem().popIn(i, arrivals, v.id).segmentOf(i, versions.size).clickable { pick(v) },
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
    HCard(
        onClick = onClick,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp)) {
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
