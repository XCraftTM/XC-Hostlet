package dev.xcrafttm.hostlet.servers

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.xcrafttm.hostlet.content.Modrinth
import dev.xcrafttm.hostlet.data.ServerDao
import dev.xcrafttm.hostlet.mcjars.McJarsClient
import dev.xcrafttm.hostlet.mcjars.Version
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Moves a server to another Minecraft version: a backup first, then the new build, and every
 * add-on Modrinth knows gets its build for that version.
 */
@Singleton
class Upgrader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: ServerDao,
    private val mcJars: McJarsClient,
    private val modrinth: Modrinth,
    private val manager: ServerManager,
    private val backups: Backups,
) {
    /** The release versions the server's software offers, other than the current one. */
    suspend fun versions(id: Long): List<Version> {
        val server = dao.get(id) ?: return emptyList()
        return mcJars.versions(server.software, releasesOnly = true).filter { it.id != server.version }
    }

    /**
     * Switches server [id] (stopped) to [version]. Returns the add-ons that have no build for that
     * version and were left as they are; the host decides what to do with them.
     */
    suspend fun change(id: Long, version: Version): List<String> {
        val server = dao.get(id) ?: error("no such server")
        check(!manager.isRunning(id)) { "stop the server first" }
        val builds = mcJars.builds(server.software, version.id)
        val build = builds.firstOrNull { !it.experimental } ?: builds.firstOrNull() ?: error("${server.software} has no build for ${version.id}")
        backups.create(id)
        val dir = server.directory(context)
        val left = mutableListOf<String>()
        withContext(Dispatchers.IO) {
            val folders = listOf(File(dir, "plugins") to Software.pluginLoaders(server.software), File(dir, "mods") to Software.modLoaders(server.software))
            for ((folder, loaders) in folders) {
                val jars = folder.listFiles { f -> f.isFile && f.name.endsWith(".jar") }.orEmpty()
                if (jars.isEmpty() || loaders.isEmpty()) continue
                val hashes = jars.associateBy(::sha1)
                val known = runCatching { modrinth.identify(hashes.keys) }.getOrDefault(emptyMap())
                val latest = modrinth.latest(hashes.keys, loaders, version.id)
                for ((hash, jar) in hashes) {
                    val target = latest[hash]
                    val file = target?.file
                    when {
                        // Not from Modrinth: nothing is known about it.
                        hash !in known -> {}
                        file == null -> left += jar.name
                        file.hashes["sha1"] == hash -> {}
                        else -> runCatching {
                            val new = modrinth.download(file, folder)
                            if (new.name != jar.name) jar.delete()
                        }.onFailure { left += jar.name }
                    }
                }
            }
        }
        dao.update(server.copy(version = version.id, buildName = build.name, buildUuid = build.uuid, requiredJava = build.java ?: version.java))
        manager.install(id)
        return left
    }

    private fun sha1(file: File): String {
        val md = MessageDigest.getInstance("SHA-1")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) { val n = input.read(buf); if (n < 0) break; md.update(buf, 0, n) }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
