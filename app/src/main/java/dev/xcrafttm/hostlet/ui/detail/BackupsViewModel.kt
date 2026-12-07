package dev.xcrafttm.hostlet.ui.detail

import android.content.Context
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.xcrafttm.hostlet.ServerRoute
import dev.xcrafttm.hostlet.data.ServerDao
import dev.xcrafttm.hostlet.server.ServerState
import dev.xcrafttm.hostlet.servers.ServerManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject

data class Backup(val name: String, val size: Long, val created: Long)

data class BackupsUi(val backups: List<Backup> = emptyList(), val busy: String? = null, val message: String? = null)

/**
 * Backups of one server: zip archives of its folder without what a reinstall brings back
 * (libraries, caches, logs). Kept in the app's storage; can be exported.
 */
@HiltViewModel
class BackupsViewModel @Inject constructor(
    savedState: SavedStateHandle,
    @ApplicationContext private val context: Context,
    private val dao: ServerDao,
    private val manager: ServerManager,
) : ViewModel() {
    private val id = savedState.toRoute<ServerRoute>().id
    private val serverDir = File(context.filesDir, "servers/$id")
    private val dir = File(context.filesDir, "backups/$id")
    private val _ui = MutableStateFlow(BackupsUi())
    val ui: StateFlow<BackupsUi> = _ui

    init { refresh() }

    private fun refresh() {
        val list = dir.listFiles { f -> f.name.endsWith(".zip") }.orEmpty()
            .map { Backup(it.name, it.length(), it.lastModified()) }.sortedByDescending { it.created }
        _ui.update { it.copy(backups = list) }
    }

    private fun work(label: String, block: suspend () -> Unit) = viewModelScope.launch {
        _ui.update { it.copy(busy = label, message = null) }
        runCatching { block() }.onFailure { e -> _ui.update { it.copy(message = e.message ?: "$e") } }
        _ui.update { it.copy(busy = null) }
        refresh()
    }

    fun create() = work("create") {
        val server = dao.get(id) ?: return@work
        val running = manager.process(id).state.value == ServerState.Running && !server.proxy
        if (running) {
            // Consistent world files: flush and pause saving while copying.
            manager.send(id, "save-off"); manager.send(id, "save-all flush"); delay(3_000)
        }
        try {
            withContext(Dispatchers.IO) {
                dir.mkdirs()
                val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())
                val tmp = File(dir, "$stamp.zip.part")
                ZipOutputStream(tmp.outputStream().buffered()).use { zip ->
                    val base = serverDir.canonicalFile
                    base.walkTopDown().onEnter { it == base || it.parentFile != base || it.name !in SKIP }.forEach { f ->
                        if (f == base || f.name == "session.lock") return@forEach
                        val rel = f.relativeTo(base).path
                        if (f.isDirectory) { zip.putNextEntry(ZipEntry("$rel/")); zip.closeEntry() }
                        else {
                            zip.putNextEntry(ZipEntry(rel))
                            runCatching { f.inputStream().use { it.copyTo(zip) } }
                            zip.closeEntry()
                        }
                    }
                }
                check(tmp.renameTo(File(dir, "$stamp.zip"))) { "could not store the backup" }
            }
        } finally {
            if (running) manager.send(id, "save-on")
        }
    }

    /** Replaces the server's files with the backup's (the server must be stopped). */
    fun restore(name: String) = work("restore") {
        check(!manager.isRunning(id)) { "stop the server first" }
        withContext(Dispatchers.IO) {
            val base = serverDir.canonicalFile
            base.listFiles().orEmpty().filter { it.name !in SKIP }.forEach { it.deleteRecursively() }
            ZipInputStream(File(dir, File(name).name).inputStream().buffered()).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    val out = File(base, e.name).canonicalFile
                    check(out.path.startsWith(base.path + File.separator)) { "bad entry ${e.name}" }
                    if (e.isDirectory) out.mkdirs() else { out.parentFile?.mkdirs(); out.outputStream().use { zip.copyTo(it) } }
                }
            }
        }
    }

    fun delete(name: String) = work("delete") { withContext(Dispatchers.IO) { File(dir, File(name).name).delete() } }

    fun export(name: String, uri: Uri) = work("export") {
        withContext(Dispatchers.IO) {
            context.contentResolver.openOutputStream(uri)?.use { out -> File(dir, File(name).name).inputStream().use { it.copyTo(out) } }
                ?: error("cannot write the file")
        }
    }

    private companion object {
        /** Top-level folders a reinstall recreates. */
        val SKIP = setOf("libraries", "cache", "versions", "logs", "crash-reports")
    }
}
