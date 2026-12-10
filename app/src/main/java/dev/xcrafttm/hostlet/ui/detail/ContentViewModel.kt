package dev.xcrafttm.hostlet.ui.detail

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.xcrafttm.hostlet.ServerRoute
import dev.xcrafttm.hostlet.content.Hit
import dev.xcrafttm.hostlet.content.Modrinth
import dev.xcrafttm.hostlet.content.Project
import dev.xcrafttm.hostlet.content.ProjectVersion
import dev.xcrafttm.hostlet.data.ServerDao
import dev.xcrafttm.hostlet.servers.ServerProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject

enum class ContentKind(val type: String) { Plugins("plugin"), Mods("mod"), Datapacks("datapack") }

data class InstalledItem(
    val file: String,
    val enabled: Boolean,
    val size: Long,
    val sha1: String,
    val projectId: String? = null,
    val title: String? = null,
    val icon: String? = null,
    val version: String? = null,
    /** A newer fitting version on Modrinth. */
    val update: ProjectVersion? = null,
    /** Matching config file paths (relative to server root) in `plugins/<name>/` or `config/`. */
    val configs: List<String> = emptyList(),
)

data class ContentUi(
    val kinds: List<ContentKind> = emptyList(),
    val kind: ContentKind? = null,
    val discover: Boolean = true,
    val installed: List<InstalledItem> = emptyList(),
    val loading: Boolean = false,
    val query: String = "",
    val hits: List<Hit> = emptyList(),
    /** The page of results shown (from 0) and how many pages there are. */
    val hitPage: Int = 0,
    val hitPages: Int = 1,
    /** How many projects the search found in all. */
    val hitTotal: Int = 0,
    /** The server's Minecraft version (what "matching version" filters by). */
    val gameVersion: String = "",
    val searching: Boolean = false,
    /** Project ids being installed/updated right now. */
    val busy: Set<String> = emptySet(),
    val message: String? = null,
    val changed: Boolean = false,
    /** relevance, downloads, follows, newest, updated */
    val sort: String = "downloads",
    val categories: List<String> = emptyList(),
    val selectedCategories: Set<String> = emptySet(),
    /** Only projects with a version for this server's Minecraft version. */
    val matchVersion: Boolean = true,
    val page: ProjectPage? = null,
)

/** A project's page: description and the versions that fit this server. */
data class ProjectPage(
    val id: String,
    val project: Project? = null,
    val versions: List<ProjectVersion> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null,
)

/** Plugins, mods and datapacks of one server: what is installed, updates, and the Modrinth store. */
@HiltViewModel
class ContentViewModel @Inject constructor(
    savedState: SavedStateHandle,
    @ApplicationContext private val context: Context,
    private val dao: ServerDao,
    private val modrinth: Modrinth,
    private val manager: dev.xcrafttm.hostlet.servers.ServerManager,
) : ViewModel() {
    private val id = savedState.toRoute<ServerRoute>().id
    private val root = File(context.filesDir, "servers/$id")
    private val _ui = MutableStateFlow(ContentUi())
    val ui: StateFlow<ContentUi> = _ui
    private var software = ""
    private var gameVersion: String? = null
    private var proxy = false
    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            val server = dao.get(id) ?: return@launch
            software = server.software.uppercase()
            proxy = server.proxy
            gameVersion = server.version.takeIf { !proxy }
            val kinds = buildList {
                if (pluginLoaders().isNotEmpty()) add(ContentKind.Plugins)
                if (modLoaders().isNotEmpty()) add(ContentKind.Mods)
                if (!proxy) add(ContentKind.Datapacks)
            }
            _ui.update { it.copy(kinds = kinds, kind = kinds.firstOrNull()) }
            refresh()
            if (_ui.value.discover && kinds.isNotEmpty()) search()
            runCatching { modrinth.categories() }.onSuccess { c -> _ui.update { it.copy(categories = c) } }
                .onFailure { android.util.Log.w("Hostlet", "categories", it) }
        }
    }

    private fun pluginLoaders() = dev.xcrafttm.hostlet.servers.Software.pluginLoaders(software)
    private fun modLoaders() = dev.xcrafttm.hostlet.servers.Software.modLoaders(software)

    private fun loaders(kind: ContentKind) = when (kind) {
        ContentKind.Plugins -> pluginLoaders()
        ContentKind.Mods -> modLoaders()
        ContentKind.Datapacks -> listOf("datapack")
    }

    private fun dir(kind: ContentKind): File = when (kind) {
        ContentKind.Plugins -> File(root, "plugins")
        ContentKind.Mods -> File(root, "mods")
        ContentKind.Datapacks -> File(root, (ServerProperties.read(File(root, "server.properties"))["level-name"] ?: "world") + "/datapacks")
    }

    fun setKind(kind: ContentKind) { _ui.update { it.copy(kind = kind, hits = emptyList(), installed = emptyList()) }; refresh(); if (_ui.value.discover) search() }
    fun setDiscover(on: Boolean) { _ui.update { it.copy(discover = on) }; if (on && _ui.value.hits.isEmpty()) search() }
    fun setQuery(q: String) { _ui.update { it.copy(query = q) }; search(debounce = true) }
    fun setSort(sort: String) { _ui.update { it.copy(sort = sort) }; search() }
    fun toggleCategory(c: String) { _ui.update { it.copy(selectedCategories = if (c in it.selectedCategories) it.selectedCategories - c else it.selectedCategories + c) }; search() }
    fun setMatchVersion(on: Boolean) { _ui.update { it.copy(matchVersion = on) }; search() }
    fun resetFilters() { _ui.update { it.copy(sort = "downloads", selectedCategories = emptySet(), matchVersion = true) }; search() }

    fun openProject(projectId: String) {
        val kind = _ui.value.kind ?: return
        _ui.update { it.copy(page = ProjectPage(projectId)) }
        viewModelScope.launch {
            val result = runCatching { modrinth.project(projectId) to dev.xcrafttm.hostlet.content.Modrinth.ordered(modrinth.versions(projectId, loaders(kind), gameVersion), loaders(kind)) }
            _ui.update { ui ->
                if (ui.page?.id != projectId) ui
                else ui.copy(page = result.fold(
                    { (p, v) -> ProjectPage(projectId, p, v, loading = false) },
                    { e -> ProjectPage(projectId, loading = false, error = e.message ?: "$e") },
                ))
            }
        }
    }

    fun closeProject() = _ui.update { it.copy(page = null) }

    private fun sha1(file: File): String {
        val md = MessageDigest.getInstance("SHA-1")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) { val n = input.read(buf); if (n < 0) break; md.update(buf, 0, n) }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /** Reads the folder and asks Modrinth what the files are and whether newer ones exist. */
    fun refresh() = viewModelScope.launch {
        val kind = _ui.value.kind ?: return@launch
        _ui.update { it.copy(loading = true) }
        val ext = if (kind == ContentKind.Datapacks) ".zip" else ".jar"
        var items = withContext(Dispatchers.IO) {
            dir(kind).listFiles().orEmpty().filter { it.isFile && (it.name.endsWith(ext) || it.name.endsWith("$ext.disabled")) }
                .map { InstalledItem(it.name, !it.name.endsWith(".disabled"), it.length(), sha1(it)) }
                .sortedBy { it.file.lowercase() }
        }
        _ui.update { it.copy(installed = items) }
        runCatching {
            val hashes = items.map { it.sha1 }
            val known = modrinth.identify(hashes)
            val projects = modrinth.projects(known.values.map { it.projectId }.toSet()).associateBy { it.id }
            val latest = modrinth.latest(known.keys, loaders(kind), gameVersion)
            items = items.map { item ->
                val v = known[item.sha1] ?: return@map item
                val p = projects[v.projectId]
                // The other platform's build of the same release is not an update.
                val newer = latest[item.sha1]?.takeIf { it.id != v.id && dev.xcrafttm.hostlet.content.Modrinth.release(it.number) != dev.xcrafttm.hostlet.content.Modrinth.release(v.number) }
                // A real update: take the build for this server's own platform, if the release has one.
                val update = newer?.let { n ->
                    if (dev.xcrafttm.hostlet.content.Modrinth.rank(n, loaders(kind)) == 0) n
                    else runCatching { dev.xcrafttm.hostlet.content.Modrinth.preferred(modrinth.versions(v.projectId, loaders(kind), gameVersion), loaders(kind)) }.getOrNull() ?: n
                }
                item.copy(projectId = v.projectId, title = p?.title, icon = p?.icon, version = v.number, update = update)
            }
        }
        items = withContext(Dispatchers.IO) { items.map { it.copy(configs = findConfigs(kind, it)) } }
        if (_ui.value.kind == kind) _ui.update { it.copy(installed = items, loading = false) }
    }

    /** Finds config files belonging to an installed plugin or mod so users do not have to hunt in Files. */
    private fun findConfigs(kind: ContentKind, item: InstalledItem): List<String> {
        val tokens = buildSet {
            val stem = item.file.removeSuffix(".disabled").substringBeforeLast('.').lowercase()
            add(stem.replace(Regex("[^a-z0-9]"), ""))
            stem.split('-', '_', ' ').firstOrNull { it.length >= 3 }?.let { add(it.replace(Regex("[^a-z0-9]"), "")) }
            item.title?.lowercase()?.let { t ->
                add(t.replace(Regex("[^a-z0-9]"), ""))
                t.split(' ', '-', '_').firstOrNull { it.length >= 3 }?.let { add(it.replace(Regex("[^a-z0-9]"), "")) }
            }
        }.filter { it.length >= 3 }
        if (tokens.isEmpty()) return emptyList()
        fun matches(name: String): Boolean {
            val norm = name.lowercase().replace(Regex("[^a-z0-9]"), "")
            return norm.length >= 3 && tokens.any { t -> norm == t || norm.startsWith(t) || t.startsWith(norm) }
        }
        val baseDir = when (kind) {
            ContentKind.Plugins -> File(root, "plugins")
            ContentKind.Mods -> File(root, "config")
            ContentKind.Datapacks -> return emptyList()
        }
        if (!baseDir.isDirectory) return emptyList()
        val found = LinkedHashSet<String>()
        baseDir.listFiles().orEmpty().forEach { entry ->
            if (entry.isDirectory && matches(entry.name)) {
                entry.walkTopDown().maxDepth(2)
                    .filter { it.isFile && ConfigDocument.supportsVisual(it.name) && it.length() <= 512 * 1024 }
                    .forEach { f -> found += f.relativeTo(root).path.replace('\\', '/') }
            } else if (entry.isFile && ConfigDocument.supportsVisual(entry.name) && matches(entry.name.substringBeforeLast('.'))) {
                found += entry.relativeTo(root).path.replace('\\', '/')
            }
        }
        return found.sortedWith(
            compareBy(
                { !it.endsWith("/config.yml") && !it.endsWith("/config.toml") && !it.endsWith("/config.json") && !it.endsWith("/core.conf") },
                { it.count { c -> c == '/' } },
                { it.lowercase() },
            ),
        ).take(30)
    }

    /** Shows another page of the same search. */
    fun goToPage(page: Int) { if (page in 0 until _ui.value.hitPages && page != _ui.value.hitPage) search(page = page) }

    fun search(debounce: Boolean = false, page: Int = 0) {
        val kind = _ui.value.kind ?: return
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            if (debounce) delay(350)
            _ui.update { it.copy(searching = true, message = null) }
            val u = _ui.value
            val result = runCatching {
                modrinth.searchPage(u.query.trim(), kind.type, loaders(kind), gameVersion.takeIf { u.matchVersion }, u.sort, u.selectedCategories.toList(), offset = page * dev.xcrafttm.hostlet.content.Modrinth.PAGE)
            }
            val per = dev.xcrafttm.hostlet.content.Modrinth.PAGE
            _ui.update {
                it.copy(
                    searching = false, hits = result.getOrNull()?.first.orEmpty(), hitPage = page,
                    hitTotal = result.getOrNull()?.second ?: 0, gameVersion = gameVersion.orEmpty(),
                    // Modrinth does not page beyond a fixed number of results.
                    hitPages = ((result.getOrNull()?.second ?: 0).coerceAtMost(10_000 - per) + per - 1).div(per).coerceAtLeast(1),
                    message = result.exceptionOrNull()?.message,
                )
            }
        }
    }

    /** Installs the newest fitting version of a project and the projects it requires. */
    fun install(projectId: String, version: ProjectVersion? = null) = viewModelScope.launch {
        val kind = _ui.value.kind ?: return@launch
        _ui.update { it.copy(busy = it.busy + projectId, message = null) }
        runCatching { installProject(projectId, kind, depth = 0, chosen = version) }
            .onFailure { e -> _ui.update { it.copy(message = e.message ?: "$e") } }
            .onSuccess { manager.markRestartNeeded(id); _ui.update { it.copy(changed = true) } }
        _ui.update { it.copy(busy = it.busy - projectId) }
        refresh()
    }

    private suspend fun installProject(projectId: String, kind: ContentKind, depth: Int, chosen: ProjectVersion? = null) {
        val version = chosen ?: dev.xcrafttm.hostlet.content.Modrinth.preferred(modrinth.versions(projectId, loaders(kind), gameVersion), loaders(kind))
            ?: error(context.getString(dev.xcrafttm.hostlet.R.string.content_no_version))
        val file = version.file ?: error("no file")
        // Replace other files of the same project.
        val old = _ui.value.installed.filter { it.projectId == projectId }.map { it.file }
        modrinth.download(file, dir(kind))
        withContext(Dispatchers.IO) { old.filter { it != file.filename }.forEach { File(dir(kind), it).delete() } }
        if (depth < 2) {
            val have = _ui.value.installed.mapNotNull { it.projectId }.toSet()
            version.dependencies.filter { it.type == "required" }.mapNotNull { it.projectId }.filter { it !in have }
                .forEach { runCatching { installProject(it, kind, depth + 1) } }
        }
    }

    fun update(item: InstalledItem) = viewModelScope.launch {
        val kind = _ui.value.kind ?: return@launch
        val v = item.update ?: return@launch
        val file = v.file ?: return@launch
        _ui.update { it.copy(busy = it.busy + (item.projectId ?: item.file)) }
        runCatching {
            modrinth.download(file, dir(kind))
            if (file.filename != item.file) withContext(Dispatchers.IO) { File(dir(kind), item.file).delete() }
        }.onFailure { e -> _ui.update { it.copy(message = e.message ?: "$e") } }.onSuccess { manager.markRestartNeeded(id); _ui.update { it.copy(changed = true) } }
        _ui.update { it.copy(busy = it.busy - (item.projectId ?: item.file)) }
        refresh()
    }

    fun updateAll() = _ui.value.installed.filter { it.update != null }.forEach { update(it) }

    fun toggle(item: InstalledItem) = viewModelScope.launch {
        val kind = _ui.value.kind ?: return@launch
        withContext(Dispatchers.IO) {
            val f = File(dir(kind), item.file)
            f.renameTo(File(dir(kind), if (item.enabled) "${item.file}.disabled" else item.file.removeSuffix(".disabled")))
        }
        manager.markRestartNeeded(id)
        _ui.update { it.copy(changed = true) }
        refresh()
    }

    fun delete(item: InstalledItem) = viewModelScope.launch {
        val kind = _ui.value.kind ?: return@launch
        withContext(Dispatchers.IO) { File(dir(kind), File(item.file).name).delete() }
        manager.markRestartNeeded(id)
        _ui.update { it.copy(changed = true) }
        refresh()
    }
}
