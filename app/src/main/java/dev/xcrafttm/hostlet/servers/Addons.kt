package dev.xcrafttm.hostlet.servers

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.xcrafttm.hostlet.content.Modrinth
import dev.xcrafttm.hostlet.data.ServerEntity
import dev.xcrafttm.hostlet.tunnel.Gateway
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/** How a server takes add-ons. */
enum class Platform(val folder: String?, val geyser: String?) {
    Bukkit("plugins", "spigot"),
    Velocity("plugins", "velocity"),
    Bungee("plugins", "bungeecord"),
    Sponge("plugins", null),
    Fabric("mods", "fabric"),
    NeoForge("mods", "neoforge"),
    Forge("mods", null),
    Other(null, null);

    val isPluginPlatform: Boolean get() = this == Bukkit || this == Velocity || this == Bungee || this == Sponge
    val isProxyPlatform: Boolean get() = this == Velocity || this == Bungee

    companion object {
        fun of(software: String): Platform = when {
            Software.pluginLoaders(software).any { it in setOf("paper", "spigot", "bukkit", "folia") } -> Bukkit
            software.uppercase().startsWith("VELOCITY") -> Velocity
            software.uppercase() in setOf("BUNGEECORD", "WATERFALL") -> Bungee
            software.uppercase().startsWith("SPONGE") -> Sponge
            software.uppercase() in setOf("FABRIC", "QUILT") -> Fabric
            software.uppercase() == "NEOFORGE" -> NeoForge
            software.uppercase() == "FORGE" -> Forge
            else -> Other
        }
    }
}

/** Modrinth loader names per server software. */
object Software {
    fun pluginLoaders(software: String): List<String> = when {
        software.uppercase() == "PURPUR" -> listOf("purpur", "paper", "spigot", "bukkit")
        software.uppercase() in setOf("FOLIA", "CANVAS") -> listOf("folia")
        software.uppercase() in setOf("PAPER", "LEAF", "PUFFERFISH", "LEAVES", "DIVINEMC", "PLUTO", "ASPAPER") -> listOf("paper", "spigot", "bukkit")
        software.uppercase() in setOf("SPIGOT", "MOHIST", "ARCLIGHT", "YOUER", "MAGMA") -> listOf("spigot", "bukkit")
        software.uppercase() in setOf("VELOCITY", "VELOCITY_CTD") -> listOf("velocity")
        software.uppercase() == "BUNGEECORD" -> listOf("bungeecord")
        software.uppercase() == "WATERFALL" -> listOf("waterfall", "bungeecord")
        software.uppercase().startsWith("SPONGE") -> listOf("sponge")
        else -> emptyList()
    }

    fun modLoaders(software: String): List<String> = when (software.uppercase()) {
        "FABRIC" -> listOf("fabric")
        "QUILT" -> listOf("quilt", "fabric")
        "FORGE", "MOHIST", "ARCLIGHT" -> listOf("forge")
        "NEOFORGE", "YOUER", "MAGMA" -> listOf("neoforge")
        "LEGACY_FABRIC", "LEGACYFABRIC" -> listOf("legacy-fabric")
        else -> emptyList()
    }
}

/**
 * The two network add-ons a server can switch on: Bedrock cross-play (Geyser + Floodgate) and
 * proximity voice chat (Simple Voice Chat). The app installs, configures and updates them; the
 * host only flips a switch.
 */
@Singleton
class Addons @Inject constructor(
    @ApplicationContext private val context: Context,
    private val http: HttpClient,
    private val modrinth: Modrinth,
    private val gateway: Gateway,
) {
    private val prefs = context.getSharedPreferences("addons", Context.MODE_PRIVATE)

    /** Geyser's WebRTC library for Android; it comes with the app (see native/datachannel). */
    private val dataChannel = File(context.applicationInfo.nativeLibraryDir, "libdatachannel-java.so")

    /** Whether Bedrock cross-play can be offered for [server] at all. */
    fun bedrockSupported(server: ServerEntity) = Pumpkin.isPumpkin(server.software) || (Platform.of(server.software).geyser != null && dataChannel.isFile)

    /**
     * Simple Voice Chat: on game servers the voice chat itself; on a Velocity proxy its companion
     * plugin, which passes the players' voice connections on to whichever server they are on, so
     * the servers behind the proxy need no voice port of their own.
     */
    fun voiceSupported(server: ServerEntity) = Platform.of(server.software).let { it != Platform.Other && it != Platform.Sponge }

    /** Servers with Bedrock built in (no Geyser to install). */
    fun bedrockBuiltIn(server: ServerEntity) = Pumpkin.isPumpkin(server.software)

    /** Local ports, distinct per server on this phone. */
    fun bedrockPort(server: ServerEntity): Int {
        // Pumpkin tells Bedrock players its own port, so it listens on the very port the gateway
        // gave the server (known after the first registration).
        if (Pumpkin.isPumpkin(server.software) && server.gatewayName != null) prefs.getInt("bedrock-public-${server.id}", 0).takeIf { it != 0 }?.let { return it }
        return 19132 + (server.port - 25565).mod(1000)
    }

    /**
     * Writes what the app manages into `pumpkin.toml`: ports, the address Bedrock players are
     * told, and the MOTD the first time. Returns nothing to add to the command line.
     */
    suspend fun preparePumpkin(server: ServerEntity, dir: File, publicPorts: Map<String, Int>) = withContext(Dispatchers.IO) {
        val file = File(dir, "pumpkin.toml")
        val first = !file.isFile
        // Pumpkin remembers a refused plugin and then stays silent about it. The app asks the
        // host itself (see Pumpkin.permissionRequests), so every start decides anew from the config.
        File(dir, "plugins/permission_cache.json").delete()
        val public = publicPorts[Gateway.BEDROCK]
        if (public != null) prefs.edit().putInt("bedrock-public-${server.id}", public).apply()
        val gatewayIp = if (public == null) null else runCatching {
            InetAddress.getAllByName(gateway.config.value.host).firstOrNull { it is Inet4Address }?.hostAddress
        }.getOrNull()
        val java = mutableMapOf("address" to Pumpkin.quote("0.0.0.0:${server.port}"))
        val bedrock = mutableMapOf("enabled" to server.bedrock.toString())
        if (first) {
            // A phone is no data centre: start with a modest view distance.
            java += mapOf("motd" to Pumpkin.quote(server.name), "view_distance" to "8", "max_players" to "20")
            bedrock += mapOf("motd" to Pumpkin.quote(server.name), "view_distance" to "8", "max_players" to "20")
        }
        Pumpkin.configure(file, buildMap {
            // A plugin's own data folder is harmless; everything else the host decides per plugin.
            if (first) put("plugins", mapOf("allowed_permissions" to "[\"fs.read.data\", \"fs.write.data\"]"))
        } + mapOf(
            "networking.java" to java,
            "networking.bedrock" to bedrock,
            "networking.bedrock.nethernet" to mapOf(
                "enabled" to server.bedrock.toString(),
                "address" to Pumpkin.quote("0.0.0.0:${bedrockPort(server)}"),
                "external_ip" to Pumpkin.quote(gatewayIp.orEmpty()),
            ),
        ))
    }
    fun voicePort(server: ServerEntity) = 24454 + (server.port - 25565).mod(1000)

    // ----------------------------------------------------------------------------- world map

    /** Whether a world map (BlueMap) can be offered for [server]. */
    fun mapSupported(server: ServerEntity) = Platform.of(server.software).let {
        it == Platform.Bukkit || it == Platform.Fabric || it == Platform.Forge || it == Platform.NeoForge || it == Platform.Sponge
    }

    fun mapEnabled(server: ServerEntity) = prefs.getBoolean("map-${server.id}", false) && mapSupported(server)
    fun setMapEnabled(server: ServerEntity, on: Boolean) = prefs.edit().putBoolean("map-${server.id}", on).apply()

    /** The port the map's web page is served on (on this phone). */
    fun mapPort(server: ServerEntity) = 8100 + (server.port - 25565).mod(1000)

    private fun mapConfigDir(server: ServerEntity, dir: File) =
        File(dir, if (Platform.of(server.software) == Platform.Bukkit) "plugins/BlueMap" else "config/bluemap")

    /**
     * BlueMap writes its config files on its first start and then waits until the host accepts
     * that it downloads Minecraft's textures. Switching the map on in the app is that consent, so
     * the files are adjusted as soon as they exist; returns true when something changed.
     */
    fun configureMap(server: ServerEntity, dir: File): Boolean {
        val folder = mapConfigDir(server, dir)
        var changed = false
        fun patch(name: String, pattern: Regex, value: String) {
            val file = File(folder, name)
            if (!file.isFile) return
            val text = file.readText()
            val new = pattern.replace(text, value)
            if (new != text) { file.writeText(new); changed = true }
        }
        patch("core.conf", Regex("""(?m)^(\s*)accept-download\s*:\s*false"""), "$1accept-download: true")
        // A phone has few cores to spare for rendering.
        patch("core.conf", Regex("""(?m)^(\s*)render-thread-count\s*:\s*-?\d+"""), "$1render-thread-count: 1")
        patch("webserver.conf", Regex("""(?m)^(\s*)port\s*:\s*\d+"""), "$1port: ${mapPort(server)}")
        return changed
    }

    /** After the first start with the map on: wait for BlueMap's config files, accept, and let it reload. */
    suspend fun finishMap(server: ServerEntity, dir: File, send: suspend (String) -> Unit) {
        if (!mapEnabled(server)) return
        val core = File(mapConfigDir(server, dir), "core.conf")
        repeat(40) {
            if (core.isFile) {
                kotlinx.coroutines.delay(2_000)
                if (withContext(Dispatchers.IO) { configureMap(server, dir) }) send("bluemap reload")
                return
            }
            kotlinx.coroutines.delay(3_000)
        }
    }

    /** What the gateway has to forward for [server]. */
    /** Players with other Minecraft versions may join (ViaVersion/ViaFabric + ViaBackwards): plugin servers, Fabric/Quilt, and proxies. */
    fun viaSupported(server: ServerEntity) = Platform.of(server.software).let {
        it == Platform.Bukkit || it == Platform.Velocity || it == Platform.Bungee || it == Platform.Fabric
    }
    fun viaEnabled(server: ServerEntity) = prefs.getBoolean("via-${server.id}", false) && viaSupported(server)
    fun setViaEnabled(server: ServerEntity, on: Boolean) = prefs.edit().putBoolean("via-${server.id}", on).apply()

    fun forwards(server: ServerEntity): Map<String, Int> = buildMap {
        if (server.bedrock && bedrockSupported(server)) put(Gateway.BEDROCK, bedrockPort(server))
        // The proxy's voice plugin listens on the proxy's own port (UDP).
        if (server.voiceChat && voiceSupported(server)) put(Gateway.VOICE, if (Platform.of(server.software).isProxyPlatform) server.port else voicePort(server))
    }

    /**
     * Installs and configures what is switched on, removes what is off, and returns the JVM flags
     * the add-ons need. [publicPorts] are the server's ports at the gateway (kind → port), empty
     * when it is not shared. Download problems never stop the server from starting.
     */
    suspend fun prepare(server: ServerEntity, dir: File, publicPorts: Map<String, Int>): List<String> = withContext(Dispatchers.IO) {
        val platform = Platform.of(server.software)
        val folder = platform.folder?.let { File(dir, it) } ?: return@withContext emptyList()
        val flags = mutableListOf<String>()
        val gatewayIp = if (publicPorts.isEmpty()) null else runCatching {
            InetAddress.getAllByName(gateway.config.value.host).firstOrNull { it is Inet4Address }?.hostAddress
        }.getOrNull()

        // --- Bedrock
        val bedrock = server.bedrock && bedrockSupported(server)
        manage("bedrock-${server.id}", folder, GEYSER_FILES, bedrock)
        if (bedrock) {
            runCatching { installGeyser(server, platform, folder) }
            val advertised = buildList {
                publicPorts[Gateway.BEDROCK]?.let { port -> gatewayIp?.let { add("$it:$port") } }
                lanAddresses().forEach { add("$it:${bedrockPort(server)}") }
            }
            flags += listOf(
                "-Dlibdatachannel.native.datachannel-java.path=${dataChannel.absolutePath}",
                "-DgeyserUdpPort=${bedrockPort(server)}",
                "-DgeyserTransport=nethernet",
                // The phone sits behind the gateway; what STUN would find is of no use to players.
                "-DgeyserStunDiscovery=false",
            )
            if (advertised.isNotEmpty()) flags += "-DgeyserAdvertiseAddresses=${advertised.joinToString(",")}"
        }

        // --- Helper plugin/mod: live player data and actions for the players tab
        if (platform == Platform.Bukkit) runCatching {
            val jar = File(folder, Bridge.JAR)
            val packaged = context.assets.open("helper/${Bridge.JAR}").use { it.readBytes() }
            if (!File(folder, Bridge.JAR + ".disabled").exists() && (!jar.isFile || !jar.readBytes().contentEquals(packaged))) {
                folder.mkdirs()
                jar.writeBytes(packaged)
            }
            // A socket left behind by a killed server would look like a running helper.
            File(dir, Bridge.SOCKET).delete()
        } else if (platform == Platform.Fabric || platform == Platform.NeoForge || platform == Platform.Forge) runCatching {
            val entry = HelperMods.find(platform, server.version)
            val jar = File(folder, Bridge.JAR)
            if (entry != null) {
                val packaged = context.assets.open(entry.assetPath).use { it.readBytes() }
                if (!File(folder, Bridge.JAR + ".disabled").exists() && (!jar.isFile || !jar.readBytes().contentEquals(packaged))) {
                    folder.mkdirs()
                    jar.writeBytes(packaged)
                }
                File(dir, Bridge.SOCKET).delete()
            } else if (jar.isFile) {
                // Server version changed to one without a bundled helper mod; remove the mismatched jar so startup never crashes.
                jar.delete()
                File(dir, Bridge.SOCKET).delete()
            }
        }

        // --- FabricProxy-Lite: automatic Velocity forwarding mod for Fabric/Quilt backends behind a proxy
        if (platform == Platform.Fabric) {
            val behindProxy = server.proxyId != null
            manage("fabricproxy-${server.id}", folder, FABRIC_PROXY_FILES, behindProxy)
            if (behindProxy) {
                folder.mkdirs()
                runCatching { modrinthLatest("fabric-api", server, platform, folder, "fabric-api") }
                runCatching { modrinthLatest("fabricproxy-lite", server, platform, folder, "fabricproxy") }
            }
        }

        // --- World map
        val map = mapEnabled(server)
        manage("map-jar-${server.id}", folder, MAP_FILES, map)
        if (map) {
            runCatching { modrinthLatest("bluemap", server, platform, folder, "bluemap") }
            runCatching {
                // Before BlueMap's first start there is no config yet; written here, it never has
                // to complain about the missing consent.
                val core = File(mapConfigDir(server, dir), "core.conf")
                if (!core.isFile) { core.parentFile?.mkdirs(); core.writeText(BLUEMAP_CORE) }
                configureMap(server, dir)
            }
        }

        // --- Other Minecraft versions
        val via = viaEnabled(server)
        manage("via-jar-${server.id}", folder, VIA_FILES, via)
        if (via) {
            folder.mkdirs()
            if (platform == Platform.Fabric) {
                // On Fabric/Quilt, ViaFabric embeds ViaVersion; ViaBackwards lets older clients join too.
                runCatching { modrinthLatest("fabric-api", server, platform, folder, "fabric-api") }
                runCatching { modrinthLatest("viafabric", server, platform, folder, "viafabric") }
                runCatching { modrinthLatest("viabackwards", server, platform, folder, "viabackwards") }
            } else {
                // Newer clients need ViaVersion, older ones ViaBackwards on top of it. They need no setup.
                runCatching { modrinthLatest("viaversion", server, platform, folder, "viaversion") }
                runCatching { modrinthLatest("viabackwards", server, platform, folder, "viabackwards") }
            }
        }

        // --- Voice chat
        val voice = server.voiceChat && voiceSupported(server)
        manage("voice-${server.id}", folder, VOICE_FILES, voice)
        if (voice) {
            runCatching { installVoiceChat(server, platform, folder) }
            val host = publicPorts[Gateway.VOICE]?.let { port -> "${gateway.config.value.host}:$port" }
            if (platform.isProxyPlatform) {
                // -1: the same port number as the proxy itself.
                val config = File(dir, "plugins/voicechat/voicechat-proxy.properties").apply { parentFile?.mkdirs() }
                ServerProperties.update(config, mapOf("port" to "-1", "voice_host" to (host ?: "")))
            } else {
                val config = File(dir, if (platform == Platform.Bukkit) "plugins/voicechat/voicechat-server.properties" else "config/voicechat/voicechat-server.properties")
                config.parentFile?.mkdirs()
                // Without a public address the mod tells players the address they joined with (LAN).
                ServerProperties.update(config, mapOf("port" to voicePort(server).toString(), "voice_host" to (host ?: "")))
            }
        }
        flags
    }

    /**
     * Switches an add-on's jars on, or off again when the app had switched them on before. Jars the
     * host installed by hand while the switch was never used are left alone.
     */
    private fun manage(key: String, folder: File, names: Regex, on: Boolean) {
        if (on) {
            setEnabled(folder, names, true)
            prefs.edit().putBoolean(key, true).apply()
        } else if (prefs.getBoolean(key, false)) {
            setEnabled(folder, names, false)
            prefs.edit().remove(key).apply()
        }
    }

    /** Switches jars on or off by name, the way the content tab does (".disabled"). */
    private fun setEnabled(folder: File, names: Regex, on: Boolean) {
        folder.listFiles().orEmpty().filter { it.isFile && names.containsMatchIn(it.name.lowercase()) }.forEach { f ->
            val disabled = f.name.endsWith(".disabled")
            if (on && disabled) {
                val target = File(folder, f.name.removeSuffix(".disabled"))
                if (target.exists()) f.delete() else f.renameTo(target)
            } else if (!on && !disabled) {
                f.renameTo(File(folder, f.name + ".disabled"))
            }
        }
    }

    @Serializable private data class Download(val name: String, val sha256: String = "")
    @Serializable private data class Build(val build: Int = 0, val downloads: Map<String, Download> = emptyMap())

    /** Geyser and Floodgate from GeyserMC, refreshed at most once a day (Bedrock updates need new builds). */
    private suspend fun installGeyser(server: ServerEntity, platform: Platform, folder: File) {
        val key = platform.geyser ?: return
        folder.mkdirs()
        val checkKey = "geyser-check-${server.id}"
        val fresh = System.currentTimeMillis() - prefs.getLong(checkKey, 0) < DAY
        val have = { part: String -> folder.listFiles().orEmpty().any { it.name.lowercase().startsWith(part) && it.name.endsWith(".jar") } }
        if (fresh && have("geyser") && have("floodgate")) return
        official("geyser", key, folder)
        // Floodgate lets Bedrock players in with their Microsoft account alone.
        if (platform.isPluginPlatform) official("floodgate", key, folder)
        else {
            modrinthLatest("floodgate", server, platform, folder, "floodgate")
            if (platform == Platform.Fabric) modrinthLatest("fabric-api", server, platform, folder, "fabric-api")
        }
        prefs.edit().putLong(checkKey, System.currentTimeMillis()).apply()
    }

    /** The latest build of a GeyserMC project, unless the file in [folder] already is that build. */
    private suspend fun official(project: String, platform: String, folder: File) {
        val base = "https://download.geysermc.org/v2/projects/$project/versions/latest/builds/latest"
        val build = http.get(base).body<Build>()
        val download = build.downloads[platform] ?: return
        val target = File(folder, File(download.name).name)
        if (target.isFile && download.sha256.isNotEmpty() && sha256(target) == download.sha256.lowercase()) return
        fetch("$base/downloads/$platform", target)
    }

    private val notes = java.util.concurrent.ConcurrentHashMap<Long, MutableList<String>>()

    /** What [prepare] has to tell the host about a server's add-ons (shown in the console); read once. */
    fun takeNotes(id: Long): List<String> = notes.remove(id).orEmpty()

    private fun note(server: ServerEntity, text: String) { notes.getOrPut(server.id) { java.util.Collections.synchronizedList(mutableListOf()) } += text }

    private suspend fun modrinthLatest(project: String, server: ServerEntity, platform: Platform, folder: File, namePart: String) {
        if (folder.listFiles().orEmpty().any { it.name.lowercase().contains(namePart) && it.name.endsWith(".jar") }) return
        val loaders = if (platform.isPluginPlatform) Software.pluginLoaders(server.software) else Software.modLoaders(server.software)
        // A proxy's own version says nothing about Minecraft versions: its newest plugin build fits.
        var version = Modrinth.preferred(modrinth.versions(project, loaders, server.version.takeIf { !server.proxy }), loaders)
        if (version == null && !server.proxy) {
            // A Minecraft version that is new: the add-on's newest build usually still works, and
            // having it beats having nothing. The host is told, because it may not.
            version = Modrinth.preferred(modrinth.versions(project, loaders, null), loaders)
            if (version != null) note(server, "$project has no build for Minecraft ${server.version} yet: installed ${version.number} (for ${version.gameVersions.lastOrNull() ?: "an older version"}); it may not work until it is updated")
        }
        if (version == null) { note(server, "$project has no build for this server (${server.software.lowercase()} ${server.version}); it was not installed"); return }
        val file = version.files.firstOrNull { it.primary } ?: version.files.firstOrNull() ?: return
        modrinth.download(file, folder)
    }

    private suspend fun installVoiceChat(server: ServerEntity, platform: Platform, folder: File) {
        folder.mkdirs()
        modrinthLatest("simple-voice-chat", server, platform, folder, "voicechat")
    }

    private suspend fun fetch(url: String, target: File) {
        val tmp = File(target.path + ".part")
        http.prepareGet(url).execute { response ->
            if (!response.status.isSuccess()) throw IOException("HTTP ${response.status.value}")
            val channel = response.bodyAsChannel()
            tmp.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = channel.readAvailable(buf)
                    if (n < 0) break
                    if (n > 0) out.write(buf, 0, n)
                }
            }
        }
        target.delete()
        if (!tmp.renameTo(target)) throw IOException("cannot write ${target.name}")
    }

    private fun sha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /** The phone's IPv4 addresses in local networks. */
    fun lanAddresses(): List<String> = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && !it.name.startsWith("rmnet") && !it.name.startsWith("dummy") }
            .flatMap { it.inetAddresses.toList() }.filterIsInstance<Inet4Address>().mapNotNull { it.hostAddress }
    }.getOrDefault(emptyList())

    private companion object {
        const val DAY = 24 * 60 * 60 * 1000L
        val GEYSER_FILES = Regex("^(geyser|floodgate)")
        val VOICE_FILES = Regex("voicechat")
        val MAP_FILES = Regex("bluemap")
        val VIA_FILES = Regex("^via(version|backwards|fabric)")
        val FABRIC_PROXY_FILES = Regex("^fabricproxy")

        /** BlueMap's `core.conf` as it writes it itself (5.x), with the download accepted and one render thread. */
        const val BLUEMAP_CORE = """# Written by XC Hostlet when the world map was switched on in the app. Switching it on
# accepts that BlueMap downloads the Minecraft client file it needs for textures and models
# (from Mojang's servers), see https://bluemap.bluecolored.de/wiki/
accept-download: true

# The folder where BlueMap saves data-files it needs during runtime.
data: "bluemap"

# How many threads render the map. A phone has few cores to spare.
render-thread-count: 1

update-cooldown: 60
full-update-interval: 1440
region-file-check-interval: 5
scan-for-mod-resources: true
metrics: true

log: {
  file: "bluemap/logs/debug.log"
  append: false
}
"""
    }
}
