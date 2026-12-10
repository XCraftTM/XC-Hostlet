package dev.xcrafttm.hostlet.ui.detail

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.xcrafttm.hostlet.ServerRoute
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

data class FileEntry(val name: String, val directory: Boolean, val size: Long, val modified: Long)

/** What a file search inside the current folder looks at. */
enum class FileSearchMode { Both, Name, Content }

/** One matching line inside a file during content search. */
data class ContentSnippet(val line: Int, val text: String)

/** A search result inside the current folder (by file name and/or key/value content). */
data class FileSearchHit(
    val relativePath: String,
    val displayPath: String,
    val directory: Boolean,
    val nameMatch: Boolean,
    val snippets: List<ContentSnippet> = emptyList(),
)

/** A text file open in the editor. */
data class OpenFile(
    val path: String,
    val text: String,
    val original: String,
    val canRestore: Boolean = false,
    val initialFilter: String = "",
) {
    val changed get() = text != original
}

data class FilesUi(
    /** Path inside the server folder, "" = root. */
    val path: String = "",
    val entries: List<FileEntry> = emptyList(),
    val searchQuery: String = "",
    val searchMode: FileSearchMode = FileSearchMode.Both,
    val searching: Boolean = false,
    val searchResults: List<FileSearchHit> = emptyList(),
    val open: OpenFile? = null,
    val message: String? = null,
    val busy: Boolean = false,
)

/** Pure file & content searcher scoped to a folder inside a server directory. */
object FileSearcher {
    private val SKIP_DIRS = setOf("region", "entities", "poi", "DIM1", "DIM-1", ".git", "web", "cache", "libraries", "versions")
    private const val MAX_CONTENT_SIZE = 512 * 1024L
    private const val MAX_HITS = 80
    private const val MAX_SNIPPETS = 3
    private const val MAX_DEPTH = 6

    fun search(
        baseDir: File,
        serverRoot: File,
        query: String,
        mode: FileSearchMode,
        textExtensions: Set<String>,
    ): List<FileSearchHit> {
        val q = query.trim().lowercase()
        if (q.isEmpty() || !baseDir.isDirectory) return emptyList()
        val hits = ArrayList<FileSearchHit>()
        val baseCanonical = baseDir.canonicalFile
        val rootCanonical = serverRoot.canonicalFile

        fun isSearchableText(f: File): Boolean {
            if (!f.isFile || f.length() > MAX_CONTENT_SIZE) return false
            val ext = f.name.substringAfterLast('.', "").lowercase()
            return ext in textExtensions || f.name in setOf("eula.txt", ".gitignore")
        }

        fun walk(dir: File, depth: Int) {
            if (depth > MAX_DEPTH || hits.size >= MAX_HITS) return
            val children = dir.listFiles().orEmpty().sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
            for (f in children) {
                if (hits.size >= MAX_HITS) return
                val relFromBase = f.canonicalFile.relativeTo(baseCanonical).path.replace('\\', '/')
                val relFromRoot = f.canonicalFile.relativeTo(rootCanonical).path.replace('\\', '/')
                val nameHit = (mode == FileSearchMode.Name || mode == FileSearchMode.Both) &&
                    (f.name.lowercase().contains(q) || relFromBase.lowercase().contains(q))

                val snippets = if (!f.isDirectory && (mode == FileSearchMode.Content || mode == FileSearchMode.Both) && isSearchableText(f)) {
                    findContentMatches(f, q)
                } else emptyList()

                if (nameHit || snippets.isNotEmpty()) {
                    hits += FileSearchHit(
                        relativePath = relFromRoot,
                        displayPath = relFromBase,
                        directory = f.isDirectory,
                        nameMatch = nameHit,
                        snippets = snippets,
                    )
                }
                if (f.isDirectory && f.name !in SKIP_DIRS) {
                    walk(f, depth + 1)
                }
            }
        }
        walk(baseCanonical, 0)
        return hits
    }

    private fun findContentMatches(file: File, queryLower: String): List<ContentSnippet> {
        val out = ArrayList<ContentSnippet>(MAX_SNIPPETS)
        runCatching {
            file.bufferedReader().useLines { lines ->
                var lineNum = 0
                for (raw in lines) {
                    lineNum++
                    val trimmed = raw.trim()
                    if (trimmed.isEmpty()) continue
                    if (trimmed.lowercase().contains(queryLower)) {
                        out += ContentSnippet(lineNum, trimmed.take(120))
                        if (out.size >= MAX_SNIPPETS) break
                    }
                }
            }
        }
        return out
    }
}

/** File manager of one server's folder. Every path is confined to that folder. */
@HiltViewModel
class FilesViewModel @Inject constructor(
    savedState: SavedStateHandle,
    @ApplicationContext private val context: Context,
    private val manager: dev.xcrafttm.hostlet.servers.ServerManager,
) : ViewModel() {
    private val serverId = savedState.toRoute<ServerRoute>().id
    private val root = File(context.filesDir, "servers/$serverId").canonicalFile
    private val backupDir = File(context.cacheDir, "editor-bak/$serverId")
    private val _ui = MutableStateFlow(FilesUi())
    val ui: StateFlow<FilesUi> = _ui
    private var searchJob: Job? = null

    private fun backupFile(path: String): File {
        val safe = path.replace('/', '_').replace('\\', '_')
        return File(backupDir, "$safe.bak")
    }

    init { refresh() }

    private fun resolve(path: String): File {
        val f = File(root, path).canonicalFile
        require(f == root || f.path.startsWith(root.path + File.separator)) { "outside the server folder" }
        return f
    }

    private fun child(name: String): String {
        require(name.isNotBlank() && '/' !in name && name != "." && name != "..") { "invalid name" }
        return if (_ui.value.path.isEmpty()) name else "${_ui.value.path}/$name"
    }

    fun refresh() = viewModelScope.launch {
        val path = _ui.value.path
        val entries = withContext(Dispatchers.IO) {
            resolve(path).listFiles().orEmpty()
                .map { FileEntry(it.name, it.isDirectory, if (it.isFile) it.length() else 0, it.lastModified()) }
                .sortedWith(compareBy({ !it.directory }, { it.name.lowercase() }))
        }
        _ui.update { it.copy(entries = entries) }
    }

    fun enter(name: String) { _ui.update { it.copy(path = child(name)) }; refresh(); rerunSearch() }

    /** Goes to the parent folder; false at the root. */
    fun up(): Boolean {
        val path = _ui.value.path
        if (path.isEmpty()) return false
        _ui.update { it.copy(path = path.substringBeforeLast('/', "")) }
        refresh()
        rerunSearch()
        return true
    }

    fun goTo(path: String) { _ui.update { it.copy(path = path) }; refresh(); rerunSearch() }

    fun setSearchQuery(query: String) {
        _ui.update { it.copy(searchQuery = query) }
        rerunSearch(debounce = true)
    }

    fun setSearchMode(mode: FileSearchMode) {
        _ui.update { it.copy(searchMode = mode) }
        rerunSearch(debounce = false)
    }

    fun clearSearch() {
        searchJob?.cancel()
        _ui.update { it.copy(searchQuery = "", searching = false, searchResults = emptyList()) }
    }

    private fun rerunSearch(debounce: Boolean = false) {
        searchJob?.cancel()
        val u = _ui.value
        val q = u.searchQuery.trim()
        if (q.isEmpty()) {
            _ui.update { it.copy(searching = false, searchResults = emptyList()) }
            return
        }
        val currentPath = u.path
        val mode = u.searchMode
        searchJob = viewModelScope.launch {
            if (debounce) delay(220)
            _ui.update { it.copy(searching = true) }
            val results = withContext(Dispatchers.IO) {
                FileSearcher.search(resolve(currentPath), root, q, mode, TEXT)
            }
            _ui.update { it.copy(searching = false, searchResults = results) }
        }
    }

    private fun work(block: suspend () -> Unit) = viewModelScope.launch {
        _ui.update { it.copy(busy = true, message = null) }
        runCatching { withContext(Dispatchers.IO) { block() } }.onFailure { e -> _ui.update { it.copy(message = e.message ?: "$e") } }
        _ui.update { it.copy(busy = false) }
        refresh()
    }

    fun isText(entry: FileEntry) = !entry.directory && entry.size <= MAX_EDIT &&
        (entry.name.substringAfterLast('.', "").lowercase() in TEXT || entry.name in setOf("eula.txt", ".gitignore"))

    fun open(name: String) = openPath(child(name))

    /** Opens a file anywhere inside the server folder by its relative [path]. */
    fun openPath(path: String, initialFilter: String = "") = work {
        val text = resolve(path).readText()
        val hasBak = backupFile(path).isFile
        _ui.update { it.copy(open = OpenFile(path, text, text, canRestore = hasBak, initialFilter = initialFilter)) }
    }

    fun edit(text: String) = _ui.update { it.copy(open = it.open?.copy(text = text)) }
    fun close() = _ui.update { it.copy(open = null) }

    fun save() = work {
        val open = _ui.value.open ?: return@work
        val target = resolve(open.path)
        if (target.isFile) {
            backupDir.mkdirs()
            runCatching { backupFile(open.path).writeText(target.readText()) }
        }
        target.writeText(open.text)
        manager.markRestartNeeded(serverId)
        _ui.update { it.copy(open = open.copy(original = open.text, canRestore = backupFile(open.path).isFile)) }
    }

    /** Restores the previous saved version of the currently open file into the editor. */
    fun restoreBackup() = work {
        val open = _ui.value.open ?: return@work
        val bak = backupFile(open.path)
        if (!bak.isFile) return@work
        val previous = bak.readText()
        _ui.update { it.copy(open = open.copy(text = previous)) }
    }

    fun createFolder(name: String) = work { check(resolve(child(name)).mkdirs()) { "could not create folder" } }

    fun createFile(name: String) = work {
        val f = resolve(child(name))
        check(!f.exists()) { "exists already" }
        f.writeText("")
    }

    fun rename(from: String, to: String) = work {
        val target = resolve(child(to))
        check(!target.exists()) { "exists already" }
        check(resolve(child(from)).renameTo(target)) { "could not rename" }
    }

    fun delete(name: String) = work { check(resolve(child(name)).deleteRecursively()) { "could not delete" } }

    private fun copyIn(uri: Uri, target: File) {
        context.contentResolver.openInputStream(uri)?.use { input -> target.outputStream().use { input.copyTo(it) } }
            ?: error("cannot read ${target.name}")
    }

    private fun safeName(name: String?) = (name ?: "import").replace('/', '_').let { if (it == "." || it == ".." || it.isBlank()) "import" else it }

    /** Copies the documents the user picked into the current folder (same names are replaced). */
    fun import(uris: List<Uri>) = work {
        val failed = mutableListOf<String>()
        for (uri in uris) {
            val name = safeName(context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            })
            runCatching { copyIn(uri, resolve(child(name))) }.onFailure { failed += name }
        }
        check(failed.isEmpty()) { "could not import: ${failed.joinToString()}" }
    }

    /** Copies a folder the user picked, with everything below it, into the current folder. */
    fun importFolder(tree: Uri) = work {
        val resolver = context.contentResolver
        val rootId = DocumentsContract.getTreeDocumentId(tree)
        val columns = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE)
        val rootName = resolver.query(DocumentsContract.buildDocumentUriUsingTree(tree, rootId), columns, null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(1) else null
        }
        val failed = mutableListOf<String>()
        fun copy(id: String, into: File) {
            into.mkdirs()
            val children = mutableListOf<Triple<String, String, Boolean>>()
            resolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, id), columns, null, null, null)?.use { c ->
                while (c.moveToNext()) children += Triple(c.getString(0), safeName(c.getString(1)), c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR)
            }
            for ((childId, name, dir) in children) {
                val target = File(into, name)
                if (dir) copy(childId, target)
                else runCatching { copyIn(DocumentsContract.buildDocumentUriUsingTree(tree, childId), target) }.onFailure { failed += name }
            }
        }
        copy(rootId, resolve(child(safeName(rootName))))
        check(failed.isEmpty()) { "could not import: ${failed.take(5).joinToString()}${if (failed.size > 5) " (+${failed.size - 5})" else ""}" }
    }

    /** Copies a file of the server to a document the user created. */
    fun export(name: String, uri: Uri) = work {
        val source = resolve(child(name))
        context.contentResolver.openOutputStream(uri)?.use { out -> source.inputStream().use { it.copyTo(out) } }
            ?: error("cannot write the file")
    }

    companion object {
        private const val MAX_EDIT = 1024 * 1024L
        private val TEXT = setOf("properties", "yml", "yaml", "json", "toml", "txt", "cfg", "conf", "ini", "log", "md", "sh", "mcmeta", "json5", "secret", "xml", "csv", "lang", "snbt", "mcfunction")
    }
}
