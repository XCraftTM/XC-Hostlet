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
    private val catalog: SoftwareCatalog,
) {
    /** The release versions the server's software offers, other than the current one. */
    suspend fun versions(id: Long): List<Version> {
        val server = dao.get(id) ?: return emptyList()
        return mcJars.versions(server.software, releasesOnly = true).filter { it.id != server.version }
    }

    /** The release versions [software] offers. */
    suspend fun versionsOf(software: String): List<Version> = mcJars.versions(software, releasesOnly = true)

    /**
     * The software server [id] could run as instead: game servers for a game server, proxies for
     * a proxy (the two are set up differently), without what is no longer maintained.
     */
    suspend fun softwareChoices(id: Long): List<Pair<String, dev.xcrafttm.hostlet.mcjars.SoftwareType>> {
        val server = dao.get(id) ?: return emptyList()
        val proxy = Connector.isProxy(server) || server.proxy
        return catalog.load().values.flatMap { it.entries }.distinctBy { it.key }
            .filter { (key, type) -> ("proxy" in type.categories) == proxy && "limbo" !in type.categories && (!type.deprecated || key == server.software) }
            .map { it.key to it.value }
            // What the server runs now comes first: most changes are only a new version of it.
            .sortedByDescending { it.first == server.software }
    }

    /** Plugins or mods: what kind of add-ons [software] loads ("" for none). */
    fun kind(software: String): String = when {
        Software.pluginLoaders(software).isNotEmpty() && Software.modLoaders(software).isNotEmpty() -> "both"
        Software.pluginLoaders(software).isNotEmpty() -> "plugins"
        Software.modLoaders(software).isNotEmpty() -> "mods"
        else -> ""
    }

    /**
     * Switches server [id] (stopped) to [software] at [version], after a backup. With [wipe] the
     * server's folder is emptied first and it starts over as a fresh server; without, worlds and
     * settings stay and only what belongs to the old software itself is removed. Returns the
     * add-ons left without a build for the new version.
     */
    suspend fun switch(id: Long, software: String, version: Version, wipe: Boolean): List<String> {
        val server = dao.get(id) ?: error("no such server")
        check(!manager.isRunning(id)) { "stop the server first" }
        if (software == server.software && !wipe) return change(id, version)
        val builds = mcJars.builds(software, version.id)
        val build = builds.firstOrNull { !it.experimental } ?: builds.firstOrNull() ?: error("$software has no build for ${version.id}")
        backups.create(id)
        val dir = server.directory(context)
        withContext(Dispatchers.IO) {
            if (wipe) {
                dir.listFiles().orEmpty().forEach { it.deleteRecursively() }
            } else {
                // The old software's own files: its program, its libraries and what it unpacked.
                dir.listFiles().orEmpty().filter { f ->
                    (f.isFile && (f.name.endsWith(".jar") || f.name in SOFTWARE_FILES)) || (f.isDirectory && f.name in SOFTWARE_FOLDERS)
                }.forEach { it.deleteRecursively() }
            }
        }
        dao.update(
            server.copy(
                software = software, version = version.id, buildName = build.name, buildUuid = build.uuid, requiredJava = build.java ?: version.java,
                proxy = software.uppercase().startsWith("VELOCITY") || software.uppercase() in setOf("BUNGEECORD", "WATERFALL"),
            ),
        )
        manager.install(id)
        return emptyList()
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

    private companion object {
        val SOFTWARE_FOLDERS = setOf("libraries", "versions", "cache", "bundler", ".fabric", ".quilt", ".mixin.out")
        val SOFTWARE_FILES = setOf("unix_args.txt", "win_args.txt", "user_jvm_args.txt", "run.sh", "run.bat", "fabric-server-launcher.properties", "version_history.json")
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
