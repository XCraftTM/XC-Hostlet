package dev.xcrafttm.hostlet.ui.detail

import dev.xcrafttm.hostlet.ui.common.segmentOf
import dev.xcrafttm.hostlet.ui.common.popIn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.background
import kotlinx.coroutines.launch
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.foundation.clickable
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBar
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.text.font.FontFamily
import dev.xcrafttm.hostlet.ui.common.Grouped
import dev.xcrafttm.hostlet.ui.common.IconBadge
import dev.xcrafttm.hostlet.ui.common.Tone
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
fun ContentTab(running: Boolean, onOpenConfig: ((String) -> Unit)? = null, vm: ContentViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf<String?>(null) }
    var configPicker by remember { mutableStateOf<InstalledItem?>(null) }
    val kind = ui.kind
    if (kind == null) {
        Text(stringResource(R.string.content_none), modifier = Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    var filtersOpen by remember { mutableStateOf(false) }
    val drawerScope = androidx.compose.runtime.rememberCoroutineScope()
    val openFilters: () -> Unit = { filtersOpen = true }
    val closeFilters: () -> Unit = { filtersOpen = false }
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().imePadding()) {
        Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (ui.kinds.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                ui.kinds.forEach { k -> ToggleButton(checked = kind == k, onCheckedChange = { vm.setKind(k) }, modifier = Modifier.weight(1f)) { Text(kindLabel(k), maxLines = 1) } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                ToggleButton(checked = ui.discover, onCheckedChange = { vm.setDiscover(true) }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.content_discover)) }
                ToggleButton(checked = !ui.discover, onCheckedChange = { vm.setDiscover(false) }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.content_installed, ui.installed.size)) }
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
            androidx.compose.material3.pulltorefresh.PullToRefreshBox(isRefreshing = false, onRefresh = { vm.refresh() }, modifier = Modifier.fillMaxSize()) {
            val arrived1 = dev.xcrafttm.hostlet.ui.common.rememberArrivals()
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(dev.xcrafttm.hostlet.ui.common.Expressive.Gap)) {
                itemsIndexed(ui.installed, key = { _, item -> item.file }) { index, item ->
                    ListItem(
                        colors = dev.xcrafttm.hostlet.ui.common.segmentItemColors(),
                        modifier = Modifier.animateItem().popIn(index, arrived1, item.file).segmentOf(index, ui.installed.size).clickable { selected = item.file },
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
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (onOpenConfig != null && item.configs.isNotEmpty()) {
                                    FilledTonalIconButton(onClick = {
                                        if (item.configs.size == 1) onOpenConfig(item.configs.first()) else configPicker = item
                                    }) { Icon(Icons.Rounded.Tune, stringResource(R.string.content_config)) }
                                }
                                if (item.update != null) {
                                    if ((item.projectId ?: item.file) in ui.busy) LoadingIndicator(Modifier.size(32.dp))
                                    else FilledTonalIconButton(onClick = { vm.update(item) }) { Icon(Icons.Rounded.Update, stringResource(R.string.content_update)) }
                                }
                            }
                        },
                    )
                }
            }
            }
        } else {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = ui.query, onValueChange = vm::setQuery, singleLine = true,
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    placeholder = { Text(stringResource(R.string.content_search, kindLabel(kind))) },
                    modifier = Modifier.weight(1f),
                )
                // Everything that narrows or orders the list lives in the drawer.
                val active = ui.selectedCategories.size + (if (!ui.matchVersion) 1 else 0) + (if (ui.sort != "downloads") 1 else 0)
                androidx.compose.material3.BadgedBox(badge = { if (active > 0) androidx.compose.material3.Badge { Text("$active") } }, modifier = Modifier.padding(start = 6.dp)) {
                    androidx.compose.material3.FilledTonalIconButton(onClick = openFilters) { Icon(Icons.Rounded.Tune, stringResource(R.string.content_filters)) }
                }
            }
            if (ui.searching) LinearWavyProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 12.dp))
            if (ui.hits.isEmpty() && !ui.searching) Text(stringResource(R.string.content_no_hits), modifier = Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            val installed = ui.installed.mapNotNull { it.projectId }.toSet()
            val list = androidx.compose.foundation.lazy.rememberLazyListState()
            LaunchedEffect(ui.hits) { list.scrollToItem(0) }
            // A swipe to the left turns to the next page, to the right goes back.
            var dragged by remember { mutableStateOf(0f) }
            val turn = with(androidx.compose.ui.platform.LocalDensity.current) { 90.dp.toPx() }
            androidx.compose.material3.pulltorefresh.PullToRefreshBox(isRefreshing = false, onRefresh = { vm.search(page = ui.hitPage) }, modifier = Modifier.weight(1f)) {
            val arrived2 = dev.xcrafttm.hostlet.ui.common.rememberArrivals()
            LazyColumn(
                state = list, contentPadding = PaddingValues(top = 4.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(dev.xcrafttm.hostlet.ui.common.Expressive.Gap),
                modifier = Modifier.fillMaxSize().pointerInput(ui.hitPage, ui.hitPages) {
                    detectHorizontalDragGestures(
                        onDragStart = { dragged = 0f },
                        onDragEnd = { if (dragged < -turn) vm.goToPage(ui.hitPage + 1) else if (dragged > turn) vm.goToPage(ui.hitPage - 1) },
                    ) { _, amount -> dragged += amount }
                },
            ) {
                itemsIndexed(ui.hits, key = { _, hit -> hit.id }) { index, hit ->
                    ListItem(
                        colors = dev.xcrafttm.hostlet.ui.common.segmentItemColors(),
                        modifier = Modifier.animateItem().popIn(index, arrived2, hit.id).segmentOf(index, ui.hits.size).clickable { vm.openProject(hit.id) },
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
                }
                // Few results because only projects for the server's version are shown: say so, and offer all.
                if (ui.matchVersion && !ui.searching && ui.hitPage == ui.hitPages - 1 && ui.gameVersion.isNotEmpty()) item(key = "version-filter") {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            androidx.compose.ui.res.pluralStringResource(R.plurals.content_version_filter, ui.hitTotal, ui.hitTotal, ui.gameVersion),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                        androidx.compose.material3.TextButton(onClick = { vm.setMatchVersion(false) }) { Text(stringResource(R.string.content_all_versions)) }
                    }
                }
            }
            }
            if (ui.hitPages > 1) Pager(ui.hitPage, ui.hitPages, vm::goToPage)
        }
    }
    ui.page?.let { ProjectPageDialog(it, ui, vm) }
    ui.installed.firstOrNull { it.file == selected }?.let { item ->
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(item.title ?: item.file, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                    Text(item.file, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (onOpenConfig != null && item.configs.isNotEmpty()) TextButton(onClick = {
                        selected = null
                        if (item.configs.size == 1) onOpenConfig(item.configs.first()) else configPicker = item
                    }) { Text(stringResource(R.string.content_config)) }
                    if (item.projectId != null) TextButton(onClick = { vm.openProject(item.projectId); selected = null }) { Text(stringResource(R.string.content_page)) }
                    if (item.update != null) TextButton(onClick = { vm.update(item); selected = null }) { Text(stringResource(R.string.content_update_to, item.update.number)) }
                    TextButton(onClick = { vm.toggle(item); selected = null }) { Text(stringResource(if (item.enabled) R.string.content_disable else R.string.content_enable)) }
                    TextButton(onClick = { vm.delete(item); selected = null }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = { TextButton(onClick = { selected = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    configPicker?.let { item ->
        ConfigPickerSheet(
            item = item,
            onDismiss = { configPicker = null },
            onPick = { path ->
                configPicker = null
                onOpenConfig?.invoke(path)
            },
        )
    }
        // The filters slide in from the left; the dimmed rest only closes them and passes no tap on.
        androidx.compose.animation.AnimatedVisibility(filtersOpen, enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut()) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.5f)).pointerInput(Unit) { detectTapGestures { closeFilters() } })
        }
        androidx.compose.animation.AnimatedVisibility(
            filtersOpen,
            enter = androidx.compose.animation.slideInHorizontally { -it }, exit = androidx.compose.animation.slideOutHorizontally { -it },
        ) {
            androidx.compose.material3.Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow, shape = androidx.compose.foundation.shape.RoundedCornerShape(topEnd = 20.dp, bottomEnd = 20.dp),
                modifier = Modifier.fillMaxHeight().fillMaxWidth(0.82f).pointerInput(Unit) { detectTapGestures { } },
            ) { FilterDrawer(ui, vm, closeFilters) }
        }
        androidx.activity.compose.BackHandler(enabled = filtersOpen) { closeFilters() }
    }
}

/** Sorting and filters of the search, in a drawer from the left. */
@Composable
private fun FilterDrawer(ui: ContentUi, vm: ContentViewModel, close: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.content_filters), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            TextButton(onClick = vm::resetFilters) { Text(stringResource(R.string.content_filters_reset)) }
            TextButton(onClick = close) { Text(stringResource(R.string.content_filters_done)) }
        }
        Text(stringResource(R.string.content_sort_title), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
        listOf("downloads", "relevance", "follows", "newest", "updated").forEach { s ->
            Row(Modifier.fillMaxWidth().clickable { vm.setSort(s) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.RadioButton(selected = ui.sort == s, onClick = null)
                Text(sortLabel(s), Modifier.padding(start = 10.dp))
            }
        }
        Text(stringResource(R.string.content_version_title), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 12.dp))
        Row(Modifier.fillMaxWidth().clickable { vm.setMatchVersion(!ui.matchVersion) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.content_match_version), Modifier.weight(1f))
            androidx.compose.material3.Switch(checked = ui.matchVersion, onCheckedChange = null)
        }
        if (ui.categories.isNotEmpty()) Text(stringResource(R.string.content_categories_title), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 12.dp))
        ui.categories.forEach { c ->
            Row(Modifier.fillMaxWidth().clickable { vm.toggleCategory(c) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.Checkbox(checked = c in ui.selectedCategories, onCheckedChange = null)
                Text(c.replace('-', ' ').replaceFirstChar { it.uppercase() }, Modifier.padding(start = 10.dp))
            }
        }
    }
}

@Composable
private fun sortLabel(sort: String) = stringResource(
    when (sort) {
        "downloads" -> R.string.sort_downloads
        "follows" -> R.string.sort_follows
        "newest" -> R.string.sort_newest
        "updated" -> R.string.sort_updated
        else -> R.string.sort_relevance
    },
)

/** Full-screen page of a project: description, and its fitting versions with change notes. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ProjectPageDialog(page: ProjectPage, ui: ContentUi, vm: ContentViewModel) {
    val context = LocalContext.current
    val installedVersions = ui.installed.filter { it.projectId == page.id }.mapNotNull { it.version }.toSet()
    Dialog(onDismissRequest = vm::closeProject, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(page.project?.title ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = { IconButton(onClick = vm::closeProject) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
                    actions = {
                        page.project?.let { p ->
                            IconButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://modrinth.com/project/${p.slug.ifBlank { p.id }}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }) {
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, stringResource(R.string.content_open_modrinth))
                            }
                        }
                    },
                )
            },
        ) { pad ->
            var tab by remember { mutableStateOf(0) }
            var expanded by remember { mutableStateOf<String?>(null) }
            Column(Modifier.padding(pad).fillMaxSize()) {
                if (page.loading) LinearWavyProgressIndicator(Modifier.fillMaxWidth().padding(16.dp))
                page.error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp)) }
                val p = page.project ?: return@Column
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    ProjectIcon(p.icon)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.description, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Text("${formatCount(p.downloads)} ↓ · ${p.categories.joinToString()}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                    ToggleButton(checked = tab == 0, onCheckedChange = { tab = 0 }, shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(), modifier = Modifier.weight(1f)) { Text(stringResource(R.string.content_versions, page.versions.size)) }
                    ToggleButton(checked = tab == 1, onCheckedChange = { tab = 1 }, shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(), modifier = Modifier.weight(1f)) { Text(stringResource(R.string.content_description)) }
                }
                if (tab == 1) {
                    dev.xcrafttm.hostlet.ui.common.Markdown(p.body, Modifier.verticalScroll(rememberScrollState()).padding(16.dp))
                } else {
                    if (page.versions.isEmpty() && !page.loading) Text(stringResource(R.string.content_no_version), modifier = Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LazyColumn(contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(dev.xcrafttm.hostlet.ui.common.Expressive.Gap)) {
                        itemsIndexed(page.versions, key = { _, v -> v.id }) { i, v ->
                            ListItem(
                                colors = dev.xcrafttm.hostlet.ui.common.segmentItemColors(),
                                modifier = Modifier.animateItem().segmentOf(i, page.versions.size).clickable { expanded = if (expanded == v.id) null else v.id },
                                headlineContent = { Text(v.number, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                supportingContent = {
                                    Column {
                                        Text(
                                            listOfNotNull(v.published.take(10), v.type.takeIf { it != "release" }, v.gameVersions.takeLast(3).joinToString()).joinToString(" · "),
                                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        )
                                        if (expanded == v.id) {
                                            if (v.changelog.isNullOrBlank()) Text(stringResource(R.string.no_changes), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                                            else dev.xcrafttm.hostlet.ui.common.Markdown(v.changelog, Modifier.padding(top = 6.dp))
                                        }
                                    }
                                },
                                trailingContent = {
                                    when {
                                        v.number in installedVersions -> Icon(Icons.Rounded.Check, stringResource(R.string.content_installed_mark), tint = MaterialTheme.colorScheme.primary)
                                        page.id in ui.busy -> LoadingIndicator(Modifier.size(32.dp))
                                        else -> FilledTonalIconButton(onClick = { vm.install(page.id, v) }) { Icon(Icons.Rounded.Download, stringResource(R.string.content_install)) }
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatCount(n: Long): String = when {
    n >= 1_000_000 -> "%.1f M".format(n / 1_000_000f)
    n >= 1_000 -> "%.1f k".format(n / 1_000f)
    else -> "$n"
}


/** Page numbers with arrows: the first, the last and the ones around the current page. */
@Composable
private fun Pager(page: Int, pages: Int, go: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        androidx.compose.material3.IconButton(enabled = page > 0, onClick = { go(page - 1) }) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, stringResource(R.string.page_previous)) }
        val shown = (listOf(0, pages - 1) + (page - 1..page + 1)).filter { it in 0 until pages }.distinct().sorted()
        var last = -1
        shown.forEach { p ->
            if (last >= 0 && p > last + 1) Text("…", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 2.dp))
            last = p
            val on = p == page
            Text(
                "${p + 1}", style = MaterialTheme.typography.labelLarge,
                color = if (on) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 2.dp).clip(androidx.compose.foundation.shape.CircleShape)
                    .background(if (on) MaterialTheme.colorScheme.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent)
                    .clickable(enabled = !on) { go(p) }.padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
        androidx.compose.material3.IconButton(enabled = page < pages - 1, onClick = { go(page + 1) }) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, stringResource(R.string.page_next)) }
    }
}

/** Expressive bottom sheet to pick a plugin or mod config file, grouped by subfolder. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConfigPickerSheet(item: InstalledItem, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }

    // Common root directory (e.g. "plugins/BlueMap") shown once in the header.
    val baseDir = remember(item.configs) {
        val parents = item.configs.map { it.substringBeforeLast('/', "") }
        val first = parents.firstOrNull().orEmpty()
        if (first.isEmpty()) "" else {
            val parts = first.split('/')
            var common = parts
            for (p in parents.drop(1)) {
                val segs = p.split('/')
                val n = minOf(common.size, segs.size)
                var k = 0
                while (k < n && common[k] == segs[k]) k++
                common = common.take(k)
            }
            common.joinToString("/")
        }
    }

    val filtered = remember(item.configs, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) item.configs else item.configs.filter { it.lowercase().contains(q) }
    }

    val grouped = remember(filtered, baseDir) {
        val prefix = if (baseDir.isEmpty()) "" else "$baseDir/"
        filtered.groupBy { path ->
            val rel = path.removePrefix(prefix)
            if ('/' in rel) rel.substringBeforeLast('/') else ""
        }.entries.sortedBy { it.key.lowercase() }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier.fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (item.icon != null) ProjectIcon(item.icon)
                else IconBadge(Icons.Rounded.Tune, tone = Tone.Primary, size = 40.dp)
                Column(Modifier.weight(1f)) {
                    Text(
                        item.title ?: item.file,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (baseDir.isNotEmpty()) {
                        Text(
                            baseDir,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Text(
                        "${item.configs.size}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }

            if (item.configs.size > 6) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    placeholder = { Text(stringResource(R.string.content_config_search)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            val generalTitle = stringResource(R.string.content_config_general)
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                grouped.forEach { (folder, paths) ->
                    val title = if (folder.isEmpty()) {
                        if (grouped.size > 1) generalTitle else null
                    } else {
                        folder.split('/').joinToString(" › ") { ConfigDocument.humanLabel(it) }
                    }
                    Grouped(title = title) {
                        paths.forEach { path ->
                            val fileName = path.substringAfterLast('/')
                            val stem = fileName.substringBeforeLast('.', fileName)
                            val ext = fileName.substringAfterLast('.', "").uppercase()
                            val (icon, tone) = when (ext) {
                                "YML", "YAML" -> Icons.Rounded.Tune to Tone.Primary
                                "CONF" -> Icons.Rounded.Description to Tone.Tertiary
                                "JSON" -> Icons.Rounded.DataObject to Tone.Secondary
                                else -> Icons.Rounded.Settings to Tone.Secondary
                            }
                            row(onClick = { onPick(path) }) {
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    IconBadge(icon, tone = tone, size = 36.dp)
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            ConfigDocument.humanLabel(stem),
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            fileName,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontFamily = FontFamily.Monospace,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (ext.isNotEmpty()) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        ) {
                                            Text(
                                                ext,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                            )
                                        }
                                    }
                                    Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
