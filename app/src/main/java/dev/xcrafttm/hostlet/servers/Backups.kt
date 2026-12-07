package dev.xcrafttm.hostlet.servers

import android.content.Context
import android.provider.DocumentsContract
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

    private val prefs = context.getSharedPreferences("backups", Context.MODE_PRIVATE)
    private val _copyTo = kotlinx.coroutines.flow.MutableStateFlow(prefs.getString("folder", null)?.let(android.net.Uri::parse))
    /** A folder the user picked (SD card, USB, a cloud app); every backup is copied there too. */
    val copyTo: kotlinx.coroutines.flow.StateFlow<android.net.Uri?> = _copyTo

    fun setCopyTo(tree: android.net.Uri?) {
        val resolver = context.contentResolver
        _copyTo.value?.let { old -> runCatching { resolver.releasePersistableUriPermission(old, FLAGS) } }
        tree?.let { runCatching { resolver.takePersistableUriPermission(it, FLAGS) } }
        prefs.edit().putString("folder", tree?.toString()).apply()
        _copyTo.value = tree
    }

    /** The picked folder's name, for display. */
    fun copyToName(): String? = _copyTo.value?.let { tree ->
        runCatching {
            val doc = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            context.contentResolver.query(doc, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull() ?: tree.lastPathSegment
    }

    /** Copies [backup] into "<picked folder>/<server name>/" and keeps the newest [keep] there. */
    private fun copyOut(backup: File, serverName: String, keep: Int) {
        val tree = _copyTo.value ?: return
        val resolver = context.contentResolver
        val columns = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_LAST_MODIFIED)
        fun children(parentId: String): List<Triple<String, String, Long>> = buildList {
            resolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId), columns, null, null, null)?.use { c ->
                while (c.moveToNext()) add(Triple(c.getString(0), c.getString(1).orEmpty(), c.getLong(2)))
            }
        }
        val rootId = DocumentsContract.getTreeDocumentId(tree)
        val folderName = serverName.replace(Regex("[/\\\\:*?\"<>|]+"), "-").trim().ifBlank { "server" }
        val folderId = children(rootId).firstOrNull { it.second == folderName }?.first
            ?: DocumentsContract.getDocumentId(
                DocumentsContract.createDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(tree, rootId), DocumentsContract.Document.MIME_TYPE_DIR, folderName)
                    ?: error("cannot create the folder"),
            )
        val target = DocumentsContract.createDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(tree, folderId), "application/zip", backup.name)
            ?: error("cannot create the file")
        resolver.openOutputStream(target)?.use { out -> backup.inputStream().use { it.copyTo(out) } } ?: error("cannot write the file")
        if (keep > 0) children(folderId).filter { it.second.endsWith(".zip") }.sortedByDescending { it.third }.drop(keep).forEach { old ->
            runCatching { DocumentsContract.deleteDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(tree, old.first)) }
        }
    }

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
                // A full or unplugged external folder must not fail the backup itself.
                runCatching { copyOut(target, server.name, keep) }
                target
            }
        } finally {
            if (running) manager.send(id, "save-on")
        }
    }

    companion object {
        private const val FLAGS = android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION

        /** Top-level folders a reinstall or the next start recreates. */
        val SKIP = setOf("libraries", "cache", "versions", "logs", "crash-reports")
    }
}
