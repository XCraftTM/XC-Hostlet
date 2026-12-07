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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

data class FileEntry(val name: String, val directory: Boolean, val size: Long, val modified: Long)

/** A text file open in the editor. */
data class OpenFile(val path: String, val text: String, val original: String) {
    val changed get() = text != original
}

data class FilesUi(
    /** Path inside the server folder, "" = root. */
    val path: String = "",
    val entries: List<FileEntry> = emptyList(),
    val open: OpenFile? = null,
    val message: String? = null,
    val busy: Boolean = false,
)

/** File manager of one server's folder. Every path is confined to that folder. */
@HiltViewModel
class FilesViewModel @Inject constructor(
    savedState: SavedStateHandle,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    private val root = File(context.filesDir, "servers/${savedState.toRoute<ServerRoute>().id}").canonicalFile
    private val _ui = MutableStateFlow(FilesUi())
    val ui: StateFlow<FilesUi> = _ui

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

    fun enter(name: String) { _ui.update { it.copy(path = child(name)) }; refresh() }

    /** Goes to the parent folder; false at the root. */
    fun up(): Boolean {
        val path = _ui.value.path
        if (path.isEmpty()) return false
        _ui.update { it.copy(path = path.substringBeforeLast('/', "")) }
        refresh()
        return true
    }

    fun goTo(path: String) { _ui.update { it.copy(path = path) }; refresh() }

    private fun work(block: suspend () -> Unit) = viewModelScope.launch {
        _ui.update { it.copy(busy = true, message = null) }
        runCatching { withContext(Dispatchers.IO) { block() } }.onFailure { e -> _ui.update { it.copy(message = e.message ?: "$e") } }
        _ui.update { it.copy(busy = false) }
        refresh()
    }

    fun isText(entry: FileEntry) = !entry.directory && entry.size <= MAX_EDIT &&
        (entry.name.substringAfterLast('.', "").lowercase() in TEXT || entry.name in setOf("eula.txt", ".gitignore"))

    fun open(name: String) = work {
        val path = child(name)
        val text = resolve(path).readText()
        _ui.update { it.copy(open = OpenFile(path, text, text)) }
    }

    fun edit(text: String) = _ui.update { it.copy(open = it.open?.copy(text = text)) }
    fun close() = _ui.update { it.copy(open = null) }

    fun save() = work {
        val open = _ui.value.open ?: return@work
        resolve(open.path).writeText(open.text)
        _ui.update { it.copy(open = open.copy(original = open.text)) }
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
