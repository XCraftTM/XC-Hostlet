package dev.xcrafttm.hostlet.ui.detail

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.xcrafttm.hostlet.ServerRoute
import dev.xcrafttm.hostlet.servers.ServerManager
import dev.xcrafttm.hostlet.servers.ServerProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject

/** A world with the folders Bukkit keeps next to it (`<name>_nether`, `<name>_the_end`). */
data class World(val name: String, val active: Boolean, val size: Long, val modified: Long, val folders: List<String>)

data class WorldsUi(val worlds: List<World> = emptyList(), val busy: Boolean = false, val message: String? = null, val changed: Boolean = false)

/** Worlds of one server: which one is played, new ones, import/export as zip, delete. */
@HiltViewModel
class WorldsViewModel @Inject constructor(
    savedState: SavedStateHandle,
    @ApplicationContext private val context: Context,
    private val manager: ServerManager,
) : ViewModel() {
    private val id = savedState.toRoute<ServerRoute>().id
    private val root = File(context.filesDir, "servers/$id").canonicalFile
    private val props = File(root, "server.properties")
    private val _ui = MutableStateFlow(WorldsUi())
    val ui: StateFlow<WorldsUi> = _ui
    val running get() = manager.isRunning(id)

    init { refresh() }

    private fun activeName() = ServerProperties.read(props)["level-name"]?.takeIf { it.isNotBlank() } ?: "world"

    fun refresh() = viewModelScope.launch {
        val worlds = withContext(Dispatchers.IO) {
            val active = activeName()
            val dirs = root.listFiles().orEmpty().filter { it.isDirectory && File(it, "level.dat").isFile }.map { it.name }.toSet()
            val bases = dirs.filter { n -> SUFFIXES.none { n.endsWith(it) && n.removeSuffix(it) in dirs } }
            bases.map { base ->
                val folders = listOf(base) + SUFFIXES.map { base + it }.filter { File(root, it).isDirectory }
                World(base, base == active, folders.sumOf { f -> File(root, f).walkTopDown().filter { it.isFile }.sumOf { it.length() } }, File(root, base).lastModified(), folders)
            }.sortedWith(compareBy({ !it.active }, { it.name.lowercase() }))
        }
        _ui.update { it.copy(worlds = worlds) }
    }

    private fun work(block: suspend () -> Unit) = viewModelScope.launch {
        _ui.update { it.copy(busy = true, message = null) }
        runCatching { withContext(Dispatchers.IO) { block() } }.onFailure { e -> _ui.update { it.copy(message = e.message ?: "$e") } }
        _ui.update { it.copy(busy = false) }
        refresh()
    }

    private fun validName(name: String) = Regex("^[A-Za-z0-9_ .-]{1,40}$").matches(name) && name.trim('.', ' ').isNotEmpty()

    /** Makes [name] the world the server loads (a new name creates a fresh world on the next start). */
    fun activate(name: String) = work {
        require(validName(name)) { "invalid name" }
        ServerProperties.update(props, mapOf("level-name" to name))
        _ui.update { it.copy(changed = true) }
    }

    fun delete(world: World) = work {
        check(!(world.active && running)) { context.getString(dev.xcrafttm.hostlet.R.string.worlds_stop_first) }
        world.folders.forEach { File(root, File(it).name).deleteRecursively() }
    }

    fun export(world: World, uri: Uri) = work {
        context.contentResolver.openOutputStream(uri)?.use { out ->
            ZipOutputStream(out.buffered()).use { zip ->
                world.folders.forEach { folder ->
                    val base = File(root, folder)
                    base.walkTopDown().filter { it.isFile && it.name != "session.lock" }.forEach { f ->
                        zip.putNextEntry(ZipEntry("$folder/${f.relativeTo(base).path}"))
                        runCatching { f.inputStream().use { it.copyTo(zip) } }
                        zip.closeEntry()
                    }
                }
            }
        } ?: error("cannot write the file")
    }

    /**
     * Imports a zip: a single-player save, a world folder or an export of this app. The world's
     * folder is wherever `level.dat` is; folders next to it ending in _nether/_the_end come along.
     */
    fun import(uri: Uri) = work {
        val zipName = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }?.removeSuffix(".zip") ?: "imported"
        val tmp = File(root, ".import-${System.currentTimeMillis()}")
        try {
            val base = tmp.canonicalFile
            ZipInputStream((context.contentResolver.openInputStream(uri) ?: error("cannot read the file")).buffered()).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    val out = File(base, e.name).canonicalFile
                    check(out.path.startsWith(base.path + File.separator)) { "bad entry ${e.name}" }
                    if (e.isDirectory) out.mkdirs() else { out.parentFile?.mkdirs(); out.outputStream().use { zip.copyTo(it) } }
                }
            }
            val levels = tmp.walkTopDown().maxDepth(3).filter { it.name == "level.dat" }.map { it.parentFile!! }.toList()
            check(levels.isNotEmpty()) { context.getString(dev.xcrafttm.hostlet.R.string.worlds_no_level) }
            for (dir in levels) {
                var name = (if (dir == tmp) zipName else dir.name).filter { it.isLetterOrDigit() || it in "_ .-" }.ifBlank { "imported" }
                if (dir == tmp || levels.size == 1) {
                    // A fresh name when it would overwrite an existing world.
                    val wanted = name
                    var n = 2
                    while (File(root, name).exists()) name = "$wanted-${n++}"
                } else check(!File(root, name).exists()) { "\"$name\" exists already" }
                check(dir.renameTo(File(root, name))) { "cannot move the world" }
            }
        } finally {
            tmp.deleteRecursively()
        }
    }

    private companion object {
        val SUFFIXES = listOf("_nether", "_the_end")
    }
}
