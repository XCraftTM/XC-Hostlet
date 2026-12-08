package dev.xcrafttm.hostlet.servers

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.xcrafttm.hostlet.data.InstallState
import dev.xcrafttm.hostlet.data.ScheduleAction
import dev.xcrafttm.hostlet.data.ScheduleDao
import dev.xcrafttm.hostlet.data.ScheduleEntity
import dev.xcrafttm.hostlet.data.ServerDao
import dev.xcrafttm.hostlet.data.ServerEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Moves whole servers around: one file holds a server's settings, tasks and files (without what
 * a reinstall brings back). It can be sent to another phone and imported there, or used to
 * duplicate a server.
 */
@Singleton
class Transfer @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: ServerDao,
    private val schedules: ScheduleDao,
    private val manager: ServerManager,
) {
    @Serializable
    private data class Task(val action: String, val text: String = "", val everyMinutes: Int = 0, val atMinute: Int = 0, val skipEmpty: Boolean = false, val enabled: Boolean = true)

    @Serializable
    private data class Manifest(
        val format: Int = 1,
        val name: String, val software: String, val version: String, val buildName: String, val buildUuid: String,
        val requiredJava: Int, val memoryMb: Int, val port: Int, val jvmPreset: String, val customJvmFlags: String = "",
        val serverArgs: String = "", val stopCommand: String = "^C", val proxy: Boolean = false, val eulaAccepted: Boolean = false,
        val autoRestart: Boolean = true, val bedrock: Boolean = false, val voiceChat: Boolean = false,
        val sleepMinutes: Int = 0, val notifyJoins: Boolean = false, val tasks: List<Task> = emptyList(),
    )

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    /** Writes server [id] as one archive to [out]. The server should be stopped (worlds at rest). */
    suspend fun export(id: Long, out: OutputStream) = withContext(Dispatchers.IO) {
        val s = dao.get(id) ?: throw IOException("no such server")
        val manifest = Manifest(
            name = s.name, software = s.software, version = s.version, buildName = s.buildName, buildUuid = s.buildUuid,
            requiredJava = s.requiredJava, memoryMb = s.memoryMb, port = s.port, jvmPreset = s.jvmPreset, customJvmFlags = s.customJvmFlags,
            serverArgs = s.serverArgs, stopCommand = s.stopCommand, proxy = s.proxy, eulaAccepted = s.eulaAccepted, autoRestart = s.autoRestart,
            bedrock = s.bedrock, voiceChat = s.voiceChat, sleepMinutes = s.sleepMinutes, notifyJoins = s.notifyJoins,
            tasks = schedules.all(id).map { Task(it.action.name, it.text, it.everyMinutes, it.atMinute, it.skipEmpty, it.enabled) },
        )
        ZipOutputStream(out.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(MANIFEST)); zip.write(json.encodeToString(Manifest.serializer(), manifest).toByteArray()); zip.closeEntry()
            val base = s.directory(context).canonicalFile
            base.walkTopDown().onEnter { it == base || it.parentFile != base || it.name !in Backups.SKIP }.forEach { f ->
                if (f == base || f.name == "session.lock") return@forEach
                val rel = "$FILES/${f.relativeTo(base).path}"
                if (f.isDirectory) { zip.putNextEntry(ZipEntry("$rel/")); zip.closeEntry() }
                else {
                    zip.putNextEntry(ZipEntry(rel))
                    runCatching { f.inputStream().use { it.copyTo(zip) } }
                    zip.closeEntry()
                }
            }
        }
    }

    /** Exports to a file other apps may read (for the share sheet); returns its uri. */
    suspend fun exportForSharing(id: Long): Uri = withContext(Dispatchers.IO) {
        val s = dao.get(id) ?: throw IOException("no such server")
        val dir = File(context.cacheDir, "share").apply { deleteRecursively(); mkdirs() }
        val file = File(dir, s.name.replace(Regex("[^A-Za-z0-9._-]+"), "-").trim('-').ifBlank { "server" } + EXTENSION)
        file.outputStream().use { export(id, it) }
        FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    }

    /** Creates a server from an archive made by [export]; returns its id (it installs in the background). */
    suspend fun import(input: InputStream): Long = withContext(Dispatchers.IO) {
        val staging = File(context.filesDir, "servers/.import-${System.nanoTime()}").apply { mkdirs() }
        try {
            var manifest: Manifest? = null
            val root = staging.canonicalFile
            ZipInputStream(input.buffered()).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    if (e.name == MANIFEST) { manifest = json.decodeFromString(Manifest.serializer(), zip.readBytes().decodeToString()); continue }
                    if (!e.name.startsWith("$FILES/")) continue
                    val out = File(root, e.name.removePrefix("$FILES/")).canonicalFile
                    if (out != root && !out.path.startsWith(root.path + File.separator)) throw IOException("bad entry ${e.name}")
                    if (e.isDirectory) out.mkdirs() else { out.parentFile?.mkdirs(); out.outputStream().use { zip.copyTo(it) } }
                }
            }
            val m = manifest ?: throw IOException("this file is not an XC Hostlet server")
            val id = dao.insert(
                ServerEntity(
                    name = m.name, software = m.software, version = m.version, buildName = m.buildName, buildUuid = m.buildUuid,
                    requiredJava = m.requiredJava, memoryMb = m.memoryMb, port = manager.freePort(m.port), jvmPreset = m.jvmPreset,
                    customJvmFlags = m.customJvmFlags, serverArgs = m.serverArgs, stopCommand = m.stopCommand, proxy = m.proxy,
                    eulaAccepted = m.eulaAccepted, autoRestart = m.autoRestart, bedrock = m.bedrock, voiceChat = m.voiceChat,
                    sleepMinutes = m.sleepMinutes, notifyJoins = m.notifyJoins, installState = InstallState.Installing,
                ),
            )
            val target = File(context.filesDir, "servers/$id")
            target.deleteRecursively()
            if (!staging.renameTo(target)) throw IOException("could not store the server")
            m.tasks.forEach { t ->
                runCatching { ScheduleAction.valueOf(t.action) }.getOrNull()?.let { a ->
                    schedules.insert(ScheduleEntity(serverId = id, action = a, text = t.text, everyMinutes = t.everyMinutes, atMinute = t.atMinute, skipEmpty = t.skipEmpty, enabled = t.enabled))
                }
            }
            // The server jar and libraries are not in the archive; installing brings them back.
            manager.install(id)
            id
        } finally {
            staging.deleteRecursively()
        }
    }

    /** How far a copy is: files and bytes done out of all, and when it began. */
    data class CopyProgress(val files: Int, val totalFiles: Int, val bytes: Long, val totalBytes: Long, val startedAt: Long)

    /**
     * A copy of server [id] with its own port; returns the copy's id. The files are copied one by
     * one, [progress] hears about it, and cancelling the coroutine leaves nothing behind.
     */
    suspend fun duplicate(id: Long, nameSuffix: String, progress: (CopyProgress) -> Unit = {}): Long = withContext(Dispatchers.IO) {
        val s = dao.get(id) ?: throw IOException("no such server")
        val base = s.directory(context).canonicalFile
        // What a reinstall brings back (server jar, libraries) is not copied.
        val entries = base.walkTopDown().onEnter { it == base || it.parentFile != base || it.name !in Backups.SKIP }
            .filter { it != base && it.name != "session.lock" && it.name != Bridge.SOCKET }.toList()
        val files = entries.filter { it.isFile }
        val totalBytes = files.sumOf { it.length() }
        val started = System.currentTimeMillis()
        val staging = File(context.filesDir, "servers/.copy-${System.nanoTime()}").apply { mkdirs() }
        try {
            var doneFiles = 0
            var doneBytes = 0L
            var told = 0L
            fun tell(force: Boolean = false) {
                val now = System.currentTimeMillis()
                if (force || now - told >= 150) { told = now; progress(CopyProgress(doneFiles, files.size, doneBytes, totalBytes, started)) }
            }
            tell(true)
            val buffer = ByteArray(256 * 1024)
            for (f in entries) {
                coroutineContext.ensureActive()
                val out = File(staging, f.relativeTo(base).path)
                if (f.isDirectory) { out.mkdirs(); continue }
                if (!f.isFile) continue
                out.parentFile?.mkdirs()
                runCatching {
                    f.inputStream().use { input ->
                        out.outputStream().use { output ->
                            while (true) {
                                coroutineContext.ensureActive()
                                val n = input.read(buffer)
                                if (n < 0) break
                                output.write(buffer, 0, n)
                                doneBytes += n
                                tell()
                            }
                        }
                    }
                }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                doneFiles++
                tell()
            }
            tell(true)
            coroutineContext.ensureActive()
            val copy = dao.insert(
                s.copy(
                    id = 0, name = "${s.name} $nameSuffix".take(60), port = manager.freePort(s.port), gatewayName = null, proxyId = null,
                    installState = InstallState.Installing, installError = null, createdAt = System.currentTimeMillis(),
                ),
            )
            val target = File(context.filesDir, "servers/$copy")
            target.deleteRecursively()
            if (!staging.renameTo(target)) { dao.delete(copy); throw IOException("could not store the server") }
            schedules.all(id).forEach { schedules.insert(it.copy(id = 0, serverId = copy)) }
            manager.install(copy)
            copy
        } finally {
            staging.deleteRecursively()
        }
    }

    companion object {
        const val EXTENSION = ".hostlet.zip"
        private const val MANIFEST = "hostlet-server.json"
        private const val FILES = "files"
    }
}
