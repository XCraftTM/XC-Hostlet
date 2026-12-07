package dev.xcrafttm.hostlet.servers

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.xcrafttm.hostlet.data.ServerDao
import dev.xcrafttm.hostlet.server.ServerState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Creates backups: zip archives of a server's folder without what a reinstall brings back
 * (libraries, caches, logs), kept in the app's storage.
 */
@Singleton
class Backups @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: ServerDao,
    private val manager: ServerManager,
) {
    fun folder(id: Long) = File(context.filesDir, "backups/$id")

    /** Backs up server [id]; with [keep] > 0 only the newest [keep] automatic-or-not backups stay. */
    suspend fun create(id: Long, keep: Int = 0): File {
        val server = dao.get(id) ?: error("no such server")
        val serverDir = server.directory(context)
        val dir = folder(id)
        val running = manager.process(id).state.value == ServerState.Running && !server.proxy
        if (running) {
            // Consistent world files: flush and pause saving while copying.
            manager.send(id, "save-off"); manager.send(id, "save-all flush"); delay(3_000)
        }
        try {
            return withContext(Dispatchers.IO) {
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
                val target = File(dir, "$stamp.zip")
                check(tmp.renameTo(target)) { "could not store the backup" }
                if (keep > 0) dir.listFiles { f -> f.name.endsWith(".zip") }.orEmpty().sortedByDescending { it.lastModified() }.drop(keep).forEach { it.delete() }
                target
            }
        } finally {
            if (running) manager.send(id, "save-on")
        }
    }

    companion object {
        /** Top-level folders a reinstall or the next start recreates. */
        val SKIP = setOf("libraries", "cache", "versions", "logs", "crash-reports")
    }
}
