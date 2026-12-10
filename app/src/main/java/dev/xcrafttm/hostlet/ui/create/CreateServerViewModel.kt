package dev.xcrafttm.hostlet.ui.create

import android.app.ActivityManager
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.xcrafttm.hostlet.data.ServerEntity
import dev.xcrafttm.hostlet.mcjars.Build
import dev.xcrafttm.hostlet.mcjars.McJarsClient
import dev.xcrafttm.hostlet.mcjars.Software
import dev.xcrafttm.hostlet.mcjars.SoftwareType
import dev.xcrafttm.hostlet.mcjars.Version
import dev.xcrafttm.hostlet.server.JvmArgs
import dev.xcrafttm.hostlet.server.JvmFlagPreset
import dev.xcrafttm.hostlet.server.ServerProcess
import dev.xcrafttm.hostlet.servers.ServerManager
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The wizard's steps. Which of them a server passes depends on what is created, see [CreateUi.flow];
 * [Build] is a side step for choosing another build than the newest.
 */
enum class Step { Software, Modpack, Version, Build, App, Basics, Game, Features, Review }

/** A modpack picked in the wizard: its file is downloaded, the server software follows from it. */
data class PickedPack(val title: String, val file: java.io.File)

/** Quick-start templates for common server setups (Leaf-first for phone performance). */
enum class ServerPreset { FriendsSmp, CrossPlay, CreativeBuild, ModdedCoop }

/** Something loaded from mcjars. */
sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Ready<T>(val value: T) : Load<T>
    data class Failed(val message: String) : Load<Nothing>
}

data class Settings(
    val name: String = "",
    val memoryMb: Int = 2048,
    val port: String = "25565",
    val preset: JvmFlagPreset = JvmFlagPreset.Aikar,
    val customFlags: String = "",
    val serverArgs: String = "",
    val stopCommand: String = ServerProcess.DEFAULT_STOP,
    val eula: Boolean = false,
    /** Extras the app sets up at the first start. */
    val bedrock: Boolean = false,
    val voiceChat: Boolean = false,
    /** Other Minecraft versions may join (ViaVersion). */
    val via: Boolean = false,
    val map: Boolean = false,
    /** Give the server a public address right away. */
    val share: Boolean = false,
    val autoRestart: Boolean = true,
    /** Fetch the newest build for the Minecraft version before every start. */
    val autoUpdate: Boolean = false,
    /** Minutes without players until the server sleeps; 0 = never. */
    val sleepMinutes: Int = 0,
    val notifyJoins: Boolean = false,
    // --- the game (written to server.properties before the first start)
    val gamemode: String = "survival",
    val difficulty: String = "easy",
    val maxPlayers: String = "10",
    val motd: String = "",
    val onlineMode: Boolean = true,
    val whitelist: Boolean = false,
    val pvp: Boolean = true,
    val hardcore: Boolean = false,
    val commandBlocks: Boolean = false,
    val allowFlight: Boolean = false,
    val seed: String = "",
    val viewDistance: Int = 8,
    /** Optional Minecraft username added to ops.json (and whitelist.json if enabled) on creation. */
    val adminName: String = "",
    /** True keeps vanilla 16-block spawn protection; false sets spawn-protection=0 so friends can build everywhere. */
    val spawnProtection: Boolean = false,
    /** Pumpkin: "" for the newest release, or the tag of a development build (`nightly`, `canary`). */
    val pumpkinBuild: String = "",
    // --- apps (Node.js, Python)
    /** The runtime's package, e.g. `nodejs-lts`. */
    val runtime: String = "",
    val command: String = "",
    val installDeps: Boolean = true,
    /** `NAME=value` lines. */
    val env: String = "",
)

data class CreateUi(
    val step: Step = Step.Software,
    val types: Load<Map<String, Map<String, SoftwareType>>> = Load.Loading,
    val software: String? = null,
    val search: String = "",
    val snapshots: Boolean = false,
    val versions: Load<List<Version>> = Load.Loading,
    val version: Version? = null,
    val builds: Load<List<Build>> = Load.Loading,
    val build: Build? = null,
    val settings: Settings = Settings(),
    val creating: Boolean = false,
    val packQuery: String = "",
    val packs: Load<List<dev.xcrafttm.hostlet.content.Hit>> = Load.Loading,
    /** Project id of the pack being prepared. */
    val packLoading: String? = null,
    val packError: String? = null,
    val pack: PickedPack? = null,
    val importError: String? = null,
    /** Version whose builds are being fetched after a tap. */
    val loadingVersion: String? = null,
    /** Software that comes with the app instead of from mcjars (Pumpkin). */
    val bundled: String? = null,
    /** An app's project files, unpacked from the archive the user chose, and the archive's name. */
    val source: java.io.File? = null,
    val sourceName: String? = null,
    val sourceError: String? = null,
    /** Start commands that fit the project's files. */
    val presets: List<dev.xcrafttm.hostlet.servers.Apps.Preset> = emptyList(),
) {
    val app: Boolean get() = software?.let(dev.xcrafttm.hostlet.servers.Apps::isApp) ?: false
    val pumpkin: Boolean get() = bundled != null

    /** The steps this server passes, in order. */
    val flow: List<Step>
        get() = when {
            app -> listOf(Step.Software, Step.App, Step.Basics, Step.Review)
            pumpkin -> listOf(Step.Software, Step.Basics, Step.Features, Step.Review)
            pack != null -> listOf(Step.Software, Step.Modpack, Step.Basics, Step.Game, Step.Features, Step.Review)
            limbo -> listOf(Step.Software, Step.Version, Step.Basics, Step.Review)
            proxy -> listOf(Step.Software, Step.Version, Step.Basics, Step.Features, Step.Review)
            else -> listOf(Step.Software, Step.Version, Step.Basics, Step.Game, Step.Features, Step.Review)
        }
    val maxPlayersValue: Int? get() = settings.maxPlayers.toIntOrNull()?.takeIf { it in 1..1000 }
    val envError: String? get() = settings.env.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
        .firstOrNull { it.indexOf('=') <= 0 || !dev.xcrafttm.hostlet.servers.Apps.validEnvName(it.substringBefore('=').trim()) }
    val type: SoftwareType? get() = (types as? Load.Ready)?.value?.values?.firstNotNullOfOrNull { it[software] }
    val proxy: Boolean get() = software?.let { Software.isProxy(it, type) } ?: false
    val limbo: Boolean get() = software?.let { Software.isLimbo(it, type) } ?: false
    val portValue: Int? get() = settings.port.toIntOrNull()?.takeIf { it in 1024..65535 }
    val flagsError: String? get() = JvmArgs.validateCustom(JvmArgs.split(settings.customFlags))
    val canCreate: Boolean
        get() = (build != null || bundled != null || app) && settings.name.isNotBlank() && portValue != null && flagsError == null &&
            (proxy || app || limbo || settings.eula) && (app || proxy || limbo || pumpkin || maxPlayersValue != null) && envError == null && !creating

    /** Whether the step's own fields are filled in well enough to go on. */
    fun stepValid(step: Step): Boolean = when (step) {
        Step.Basics -> settings.name.isNotBlank() && portValue != null && flagsError == null
        Step.Game -> maxPlayersValue != null
        Step.App -> envError == null && settings.runtime.isNotEmpty()
        else -> true
    }
}

@HiltViewModel
class CreateServerViewModel @Inject constructor(
    @ApplicationContext context: Context,
    private val mcJars: McJarsClient,
    private val catalog: dev.xcrafttm.hostlet.servers.SoftwareCatalog,
    private val manager: ServerManager,
    private val dao: dev.xcrafttm.hostlet.data.ServerDao,
    system: dev.xcrafttm.hostlet.servers.SystemMonitor,
    private val modrinth: dev.xcrafttm.hostlet.content.Modrinth,
    private val modpacks: dev.xcrafttm.hostlet.content.Modpacks,
    private val transfer: dev.xcrafttm.hostlet.servers.Transfer,
    @ApplicationContext private val appContext: Context,
) : ViewModel() {
    private val _ui = MutableStateFlow(CreateUi())
    val ui: StateFlow<CreateUi> = _ui.asStateFlow()

    /** Device RAM, what is free right now, and the most a server may get (what is free), in MB. */
    val deviceMb: Int = system.totalMb
    val availableMb: Int = system.availableMb
    val maxMemoryMb: Int = system.maxServerMemoryMb()

    private var versionsJob: Job? = null

    init { loadTypes() }

    fun loadTypes() = viewModelScope.launch {
        // The list is on the phone after the first start; only then nothing has to load.
        if (catalog.types.value.isEmpty()) _ui.update { it.copy(types = Load.Loading) }
        _ui.update { it.copy(types = runCatching { catalog.load() }.fold({ Load.Ready(it) }, { Load.Failed(it.message ?: "$it") })) }
    }

    /** Creates a server from a file another phone (or a duplicate) exported. */
    fun importServer(uri: android.net.Uri, onCreated: (Long) -> Unit) = viewModelScope.launch {
        if (_ui.value.creating) return@launch
        _ui.update { it.copy(creating = true, importError = null) }
        runCatching {
            val input = appContext.contentResolver.openInputStream(uri) ?: error("cannot read the file")
            input.use { transfer.import(it) }
        }.fold(onCreated) { e -> _ui.update { it.copy(importError = e.message ?: "$e") } }
        _ui.update { it.copy(creating = false) }
    }

    // ---------------------------------------------------------------------------- modpacks

    private var packsJob: Job? = null

    fun openModpacks() {
        _ui.update { it.copy(step = Step.Modpack, packError = null) }
        if (_ui.value.packs !is Load.Ready) searchPacks(_ui.value.packQuery)
    }

    fun searchPacks(query: String) {
        _ui.update { it.copy(packQuery = query) }
        packsJob?.cancel()
        packsJob = viewModelScope.launch {
            delay(300)
            _ui.update { it.copy(packs = Load.Loading) }
            val result = runCatching { modrinth.search(query.trim(), "modpack", emptyList(), null, sort = if (query.isBlank()) "downloads" else "relevance", serverSide = true) }
            _ui.update { it.copy(packs = result.fold({ Load.Ready(it) }, { Load.Failed(it.message ?: "$it") })) }
        }
    }

    /** Downloads the newest version of a pack and derives software, version and build from it. */
    fun pickPack(hit: dev.xcrafttm.hostlet.content.Hit) = viewModelScope.launch {
        if (_ui.value.packLoading != null) return@launch
        _ui.update { it.copy(packLoading = hit.id, packError = null) }
        runCatching {
            val version = modrinth.versions(hit.id, emptyList(), null).firstOrNull() ?: error("no version")
            val file = modpacks.fetch(version)
            val index = modpacks.index(file)
            val (software, loaderVersion) = index.loader ?: error("unknown mod loader")
            val minecraft = index.minecraft ?: error("no Minecraft version")
            val mcVersion = mcJars.version(software, minecraft) ?: error("$software has no build for Minecraft $minecraft")
            val builds = mcJars.builds(software, minecraft)
            val build = builds.firstOrNull { it.name == loaderVersion || it.projectVersionId == loaderVersion }
                ?: builds.firstOrNull { !it.experimental } ?: builds.firstOrNull() ?: error("$software has no build for Minecraft $minecraft")
            _ui.update {
                it.copy(
                    software = software, version = mcVersion, builds = Load.Ready(builds), build = build, pack = PickedPack(hit.title, file),
                    settings = it.settings.copy(name = hit.title.take(40), preset = JvmFlagPreset.Aikar),
                )
            }
            toSettings().join()
            // Packs are heavier than a plain server.
            _ui.update { it.copy(settings = it.settings.copy(memoryMb = minOf(4096, maxMemoryMb))) }
        }.onFailure { e -> _ui.update { it.copy(packError = e.message ?: "$e") } }
        _ui.update { it.copy(packLoading = null) }
    }

    val pumpkinAvailable: Boolean = dev.xcrafttm.hostlet.servers.Pumpkin.available(context)

    /** Pumpkin starts with its newest release (it can be changed later): straight to the settings. */
    fun pickPumpkin() = viewModelScope.launch {
        val port = manager.freePort(25565)
        _ui.update {
            it.copy(
                bundled = dev.xcrafttm.hostlet.servers.Pumpkin.SOFTWARE, pack = null, software = dev.xcrafttm.hostlet.servers.Pumpkin.SOFTWARE, version = null, build = null, step = Step.Basics,
                settings = it.settings.copy(bedrock = true, name = "Pumpkin ${dev.xcrafttm.hostlet.servers.Pumpkin.MINECRAFT}", memoryMb = 512, port = port.toString(), preset = JvmFlagPreset.None),
            )
        }
    }

    /** An app (Node.js, Python): first what runs and how, then the name. */
    fun pickApp(software: String) = viewModelScope.launch {
        val port = manager.freePort(3000)
        val apps = dev.xcrafttm.hostlet.servers.Apps
        _ui.value.source?.deleteRecursively()
        _ui.update {
            it.copy(
                bundled = null, pack = null, software = software, version = null, build = null, step = Step.App,
                source = null, sourceName = null, sourceError = null, presets = apps.presets(software, java.io.File("/nonexistent")),
                settings = it.settings.copy(
                    name = "${apps.name(software)} App", memoryMb = minOf(512, maxMemoryMb), port = port.toString(), preset = JvmFlagPreset.None,
                    runtime = apps.channels(software).first().pkg, command = "", installDeps = true, env = "",
                ),
            )
        }
    }

    /** Unpacks the chosen project archive so its start commands can be suggested. */
    fun pickSource(uri: android.net.Uri) = viewModelScope.launch {
        val software = _ui.value.software ?: return@launch
        val apps = dev.xcrafttm.hostlet.servers.Apps
        val result = runCatching {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val name = appContext.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: "project.zip"
                val zip = java.io.File(appContext.cacheDir, "app-source.zip")
                appContext.contentResolver.openInputStream(uri)!!.use { input -> zip.outputStream().use { input.copyTo(it) } }
                val dir = java.io.File(appContext.cacheDir, "app-source-${System.nanoTime()}").apply { mkdirs() }
                try { apps.unpack(zip, dir) } catch (e: Exception) { dir.deleteRecursively(); throw e } finally { zip.delete() }
                name to dir
            }
        }
        _ui.value.source?.deleteRecursively()
        _ui.update {
            result.fold({ (name, dir) ->
                val presets = apps.presets(software, dir)
                // A project that brings a .env.example and no .env: its variables as a start.
                val example = listOf(".env.example", ".env.sample", "example.env").map { f -> java.io.File(dir, f) }.firstOrNull { f -> f.isFile && !java.io.File(dir, ".env").exists() }
                it.copy(
                    source = dir, sourceName = name, sourceError = null, presets = presets,
                    settings = it.settings.copy(
                        command = presets.first().command, name = name.substringBeforeLast('.').removeSuffix("-main").removeSuffix("-master").take(40).ifBlank { it.settings.name },
                        env = it.settings.env.ifBlank { example?.readText()?.lineSequence()?.filter { l -> l.contains('=') && !l.trim().startsWith("#") }?.joinToString("\n").orEmpty() },
                    ),
                )
            }, { e -> it.copy(source = null, sourceName = null, sourceError = e.message ?: "$e") })
        }
    }

    fun clearSource() {
        _ui.value.source?.deleteRecursively()
        _ui.update { it.copy(source = null, sourceName = null, sourceError = null, presets = dev.xcrafttm.hostlet.servers.Apps.presets(it.software.orEmpty(), java.io.File("/nonexistent"))) }
    }

    override fun onCleared() { _ui.value.source?.deleteRecursively() }

    /** From the review: back to a step to change something. */
    fun goTo(step: Step) = _ui.update { if (step in it.flow) it.copy(step = step) else it }

    /** The step after the current one. */
    fun next() = _ui.update { ui -> ui.flow.getOrNull(ui.flow.indexOf(ui.step) + 1)?.let { ui.copy(step = it) } ?: ui }

    val viaOffered: Boolean get() = _ui.value.software?.let { p ->
        dev.xcrafttm.hostlet.servers.Platform.of(p).let {
            it == dev.xcrafttm.hostlet.servers.Platform.Bukkit ||
                it == dev.xcrafttm.hostlet.servers.Platform.Velocity ||
                it == dev.xcrafttm.hostlet.servers.Platform.Bungee ||
                it == dev.xcrafttm.hostlet.servers.Platform.Fabric
        }
    } ?: false
    val mapOffered: Boolean get() = _ui.value.software?.let { p ->
        dev.xcrafttm.hostlet.servers.Platform.of(p).let {
            it == dev.xcrafttm.hostlet.servers.Platform.Bukkit ||
                it == dev.xcrafttm.hostlet.servers.Platform.Fabric ||
                it == dev.xcrafttm.hostlet.servers.Platform.Forge ||
                it == dev.xcrafttm.hostlet.servers.Platform.NeoForge ||
                it == dev.xcrafttm.hostlet.servers.Platform.Sponge
        }
    } ?: false

    fun pickSoftware(id: String) {
        _ui.update {
            it.copy(
                pack = null, bundled = null, source = null, sourceName = null,
                software = id, step = Step.Version, search = "", version = null, build = null,
                settings = it.settings.copy(
                    preset = when {
                        Software.isProxy(id, it.type(id)) -> JvmFlagPreset.Velocity
                        Software.isLimbo(id, it.type(id)) -> JvmFlagPreset.None
                        else -> JvmFlagPreset.Aikar
                    },
                ),
            )
        }
        loadVersions()
    }

    /** Applies a goal-based quick-start preset (prioritizing Leaf for phone performance) and jumps to version choice. */
    fun applyPreset(preset: ServerPreset) {
        val available = (_ui.value.types as? Load.Ready)?.value?.values?.flatMap { it.keys }?.toSet().orEmpty()
        fun prefer(vararg ids: String): String = ids.firstOrNull { it in available } ?: ids.first()
        val (software, transform) = when (preset) {
            ServerPreset.FriendsSmp -> prefer("LEAF", "PAPER") to { s: Settings ->
                s.copy(gamemode = "survival", difficulty = "easy", pvp = true, hardcore = false, allowFlight = false, whitelist = true, spawnProtection = false, share = true, sleepMinutes = 10, autoUpdate = true, viewDistance = 8)
            }
            ServerPreset.CrossPlay -> prefer("LEAF", "PAPER") to { s: Settings ->
                s.copy(gamemode = "survival", difficulty = "easy", pvp = true, hardcore = false, allowFlight = false, bedrock = bedrockLibrary, via = true, spawnProtection = false, share = true, sleepMinutes = 10, autoUpdate = true, viewDistance = 8)
            }
            ServerPreset.CreativeBuild -> prefer("LEAF", "PAPER") to { s: Settings ->
                s.copy(gamemode = "creative", difficulty = "peaceful", pvp = false, hardcore = false, allowFlight = true, spawnProtection = false, share = true, sleepMinutes = 10, viewDistance = 8)
            }
            ServerPreset.ModdedCoop -> prefer("FABRIC", "NEOFORGE") to { s: Settings ->
                s.copy(gamemode = "survival", difficulty = "easy", pvp = true, hardcore = false, allowFlight = true, spawnProtection = false, share = true, sleepMinutes = 10, viewDistance = 8)
            }
        }
        _ui.update {
            it.copy(
                pack = null, bundled = null, source = null, sourceName = null,
                software = software, step = Step.Version, search = "", version = null, build = null,
                settings = transform(it.settings).copy(preset = JvmFlagPreset.Aikar),
            )
        }
        loadVersions()
    }

    private fun CreateUi.type(id: String) = (types as? Load.Ready)?.value?.values?.firstNotNullOfOrNull { it[id] }

    fun setSearch(q: String) {
        _ui.update { it.copy(search = q) }
        loadVersions(debounce = true)
    }

    fun setSnapshots(on: Boolean) {
        _ui.update { it.copy(snapshots = on) }
        loadVersions()
    }

    @OptIn(FlowPreview::class)
    fun loadVersions(debounce: Boolean = false) {
        val software = _ui.value.software ?: return
        versionsJob?.cancel()
        versionsJob = viewModelScope.launch {
            if (debounce) delay(300)
            _ui.update { it.copy(versions = Load.Loading) }
            val s = _ui.value
            val result = runCatching { mcJars.versions(software, s.search.trim(), releasesOnly = !s.snapshots) }
            _ui.update { it.copy(versions = result.fold({ Load.Ready(it) }, { Load.Failed(it.message ?: "$it") })) }
        }
    }

    /** The newest stable build is right for almost everyone: straight to the settings. */
    fun pickVersion(v: Version) = viewModelScope.launch {
        _ui.update { it.copy(version = v, builds = Load.Loading, build = null, loadingVersion = v.id) }
        loadBuilds().join()
        _ui.update { it.copy(loadingVersion = null) }
        if (_ui.value.build != null) toSettings() else _ui.update { it.copy(step = Step.Build) }
    }

    /** From the settings: pick another build than the newest. */
    fun chooseBuild() = _ui.update { it.copy(step = Step.Build) }

    /** Which extras the chosen software can have. */
    val bedrockOffered: Boolean get() = _ui.value.software?.let { dev.xcrafttm.hostlet.servers.Pumpkin.isPumpkin(it) || (dev.xcrafttm.hostlet.servers.Platform.of(it).geyser != null && bedrockLibrary) } ?: false
    val voiceOffered: Boolean get() = _ui.value.software?.let { p ->
        dev.xcrafttm.hostlet.servers.Platform.of(p).let { it != dev.xcrafttm.hostlet.servers.Platform.Other && it != dev.xcrafttm.hostlet.servers.Platform.Sponge }
    } ?: false
    private val bedrockLibrary = java.io.File(context.applicationInfo.nativeLibraryDir, "libdatachannel-java.so").isFile

    fun loadBuilds() = viewModelScope.launch {
        val s = _ui.value
        val software = s.software ?: return@launch
        val version = s.version ?: return@launch
        val result = runCatching { mcJars.builds(software, version.id) }
        _ui.update { ui ->
            val builds = result.getOrNull()
            ui.copy(
                builds = result.fold({ Load.Ready(it) }, { Load.Failed(it.message ?: "$it") }),
                build = builds?.firstOrNull { !it.experimental } ?: builds?.firstOrNull(),
            )
        }
    }

    fun pickBuild(b: Build) = _ui.update { it.copy(build = b) }

    fun toSettings() = viewModelScope.launch {
        val s = _ui.value
        val defaultPort = if (s.proxy) 25577 else 25565
        val port = manager.freePort(defaultPort)
        _ui.update {
            it.copy(
                step = Step.Basics,
                settings = it.settings.copy(
                    name = it.settings.name.ifBlank { "${it.type?.name ?: it.software} ${it.version?.id}" },
                    memoryMb = when {
                        it.limbo -> minOf(256, maxMemoryMb)
                        it.proxy -> minOf(512, maxMemoryMb)
                        else -> minOf(2048, maxMemoryMb)
                    },
                    port = port.toString(),
                ),
            )
        }
    }

    fun updateSettings(f: (Settings) -> Settings) = _ui.update { it.copy(settings = f(it.settings)) }

    /** Goes one step back; false when already at the first step. */
    fun back(): Boolean {
        val ui = _ui.value
        val prev = when (ui.step) {
            Step.Software -> return false
            Step.Build -> Step.Version
            else -> ui.flow.getOrNull(ui.flow.indexOf(ui.step) - 1) ?: Step.Software
        }
        _ui.update { it.copy(step = prev) }
        return true
    }

    /** What the game step chose, as server.properties entries. */
    private fun properties(s: Settings) = buildMap {
        put("gamemode", s.gamemode); put("difficulty", s.difficulty); put("max-players", s.maxPlayers)
        if (s.motd.isNotBlank()) put("motd", s.motd.trim())
        put("online-mode", s.onlineMode.toString())
        put("white-list", s.whitelist.toString()); put("enforce-whitelist", s.whitelist.toString())
        put("pvp", s.pvp.toString()); put("hardcore", s.hardcore.toString())
        put("enable-command-block", s.commandBlocks.toString()); put("allow-flight", s.allowFlight.toString())
        put("spawn-protection", if (s.spawnProtection) "16" else "0")
        if (s.seed.isNotBlank()) put("level-seed", s.seed.trim())
        put("view-distance", s.viewDistance.toString()); put("simulation-distance", minOf(s.viewDistance, 8).toString())
    }

    private fun resolveUuid(name: String, onlineMode: Boolean): String = if (!onlineMode) {
        java.util.UUID.nameUUIDFromBytes("OfflinePlayer:$name".toByteArray()).toString()
    } else {
        runCatching {
            val c = java.net.URL("https://api.mojang.com/users/profiles/minecraft/$name").openConnection() as java.net.HttpURLConnection
            c.connectTimeout = 5000; c.readTimeout = 5000
            val id = kotlinx.serialization.json.Json.parseToJsonElement(c.inputStream.bufferedReader().readText())
                .let { it as kotlinx.serialization.json.JsonObject }
                .getValue("id").let { (it as kotlinx.serialization.json.JsonPrimitive).content }
            "${id.substring(0, 8)}-${id.substring(8, 12)}-${id.substring(12, 16)}-${id.substring(16, 20)}-${id.substring(20)}"
        }.getOrElse { java.util.UUID.nameUUIDFromBytes("OfflinePlayer:$name".toByteArray()).toString() }
    }

    /** Switches that live outside the server's entry, set once the server has its id. */
    private suspend fun afterCreate(id: Long, s: CreateUi) {
        val server = dao.get(id) ?: return
        if (s.settings.via && viaOffered) manager.addons.setViaEnabled(server, true)
        if (s.settings.map && mapOffered) manager.addons.setMapEnabled(server, true)
        if (s.settings.share) {
            val name = dev.xcrafttm.hostlet.tunnel.Gateway.cleanName(server.name).let { if (dev.xcrafttm.hostlet.tunnel.Gateway.validName(it)) it else "server-$id" }
            dao.setGatewayName(id, name)
        }
        if (!s.app && !s.proxy && !s.limbo && !s.pumpkin) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val dir = server.directory(appContext).apply { mkdirs() }
            runCatching { dev.xcrafttm.hostlet.servers.ServerProperties.update(java.io.File(dir, "server.properties"), properties(s.settings)) }
            val admin = s.settings.adminName.trim()
            if (admin.isNotEmpty() && Regex("^[A-Za-z0-9_.*]{1,17}$").matches(admin)) {
                runCatching {
                    val uuid = resolveUuid(admin, s.settings.onlineMode)
                    val pretty = kotlinx.serialization.json.Json { prettyPrint = true }
                    val opEntry = kotlinx.serialization.json.buildJsonObject {
                        put("uuid", kotlinx.serialization.json.JsonPrimitive(uuid))
                        put("name", kotlinx.serialization.json.JsonPrimitive(admin))
                        put("level", kotlinx.serialization.json.JsonPrimitive(4))
                        put("bypassesPlayerLimit", kotlinx.serialization.json.JsonPrimitive(false))
                    }
                    java.io.File(dir, "ops.json").writeText(pretty.encodeToString(kotlinx.serialization.json.JsonArray.serializer(), kotlinx.serialization.json.JsonArray(listOf(opEntry))))
                    if (s.settings.whitelist) {
                        val wlEntry = kotlinx.serialization.json.buildJsonObject {
                            put("uuid", kotlinx.serialization.json.JsonPrimitive(uuid))
                            put("name", kotlinx.serialization.json.JsonPrimitive(admin))
                        }
                        java.io.File(dir, "whitelist.json").writeText(pretty.encodeToString(kotlinx.serialization.json.JsonArray.serializer(), kotlinx.serialization.json.JsonArray(listOf(wlEntry))))
                    }
                }
            }
        }
    }

    fun create(onCreated: (Long) -> Unit) = viewModelScope.launch {
        val s = _ui.value
        if (!s.canCreate) return@launch
        _ui.update { it.copy(creating = true) }
        if (s.app) {
            val apps = dev.xcrafttm.hostlet.servers.Apps
            val software = s.software!!
            val channel = apps.channels(software).firstOrNull { it.pkg == s.settings.runtime } ?: apps.channels(software).first()
            val id = manager.create(
                ServerEntity(
                    name = s.settings.name.trim(), software = software, version = "", buildName = channel.label, buildUuid = channel.pkg,
                    requiredJava = 0, memoryMb = s.settings.memoryMb, port = s.portValue!!, jvmPreset = JvmFlagPreset.None.name,
                    serverArgs = s.settings.command.trim(), proxy = false, eulaAccepted = true, autoRestart = s.settings.autoRestart,
                    appEnv = s.settings.env.trim(), appInstall = s.settings.installDeps,
                ),
            )
            // The project's files go straight into the app's folder; installing only adds the runtime.
            s.source?.let { from ->
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching { from.copyRecursively(java.io.File(appContext.filesDir, "servers/$id").apply { mkdirs() }, overwrite = true) }
                    from.deleteRecursively()
                }
            }
            onCreated(id)
            return@launch
        }
        if (s.bundled != null) {
            val id = manager.create(
                ServerEntity(
                    name = s.settings.name.trim(), software = s.bundled, version = dev.xcrafttm.hostlet.servers.Pumpkin.MINECRAFT,
                    buildName = s.settings.pumpkinBuild, buildUuid = "", requiredJava = 0, memoryMb = s.settings.memoryMb,
                    port = s.portValue!!, jvmPreset = JvmFlagPreset.None.name, proxy = false, eulaAccepted = s.settings.eula, bedrock = s.settings.bedrock,
                    autoRestart = s.settings.autoRestart, sleepMinutes = s.settings.sleepMinutes, notifyJoins = s.settings.notifyJoins,
                ),
            )
            afterCreate(id, s)
            onCreated(id)
            return@launch
        }
        val build = s.build!!
        val version = s.version!!
        val id = manager.create(
            ServerEntity(
                name = s.settings.name.trim(),
                software = s.software!!,
                version = version.id,
                buildName = build.name,
                buildUuid = build.uuid,
                requiredJava = build.java ?: version.java,
                memoryMb = s.settings.memoryMb,
                port = s.portValue!!,
                jvmPreset = s.settings.preset.name,
                customJvmFlags = s.settings.customFlags.trim(),
                serverArgs = s.settings.serverArgs.trim(),
                stopCommand = s.settings.stopCommand.ifBlank { ServerProcess.DEFAULT_STOP },
                proxy = s.proxy,
                eulaAccepted = s.settings.eula,
                bedrock = s.settings.bedrock && bedrockOffered,
                voiceChat = s.settings.voiceChat && voiceOffered,
                autoRestart = s.settings.autoRestart,
                // A modpack names the loader build it was made for; that one stays.
                autoUpdate = s.settings.autoUpdate && s.pack == null,
                sleepMinutes = if (s.proxy) 0 else s.settings.sleepMinutes,
                notifyJoins = !s.proxy && s.settings.notifyJoins,
            ),
            s.pack?.file,
        )
        afterCreate(id, s)
        onCreated(id)
    }
}
