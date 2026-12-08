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

enum class Step { Software, Modpack, Version, Build, Settings }

/** A modpack picked in the wizard: its file is downloaded, the server software follows from it. */
data class PickedPack(val title: String, val file: java.io.File)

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
) {
    val type: SoftwareType? get() = (types as? Load.Ready)?.value?.values?.firstNotNullOfOrNull { it[software] }
    val proxy: Boolean get() = software?.let { Software.isProxy(it, type) } ?: false
    val portValue: Int? get() = settings.port.toIntOrNull()?.takeIf { it in 1024..65535 }
    val flagsError: String? get() = JvmArgs.validateCustom(JvmArgs.split(settings.customFlags))
    val canCreate: Boolean
        get() = (build != null || bundled != null) && settings.name.isNotBlank() && portValue != null && flagsError == null &&
            (proxy || settings.eula) && !creating
}

@HiltViewModel
class CreateServerViewModel @Inject constructor(
    @ApplicationContext context: Context,
    private val mcJars: McJarsClient,
    private val catalog: dev.xcrafttm.hostlet.servers.SoftwareCatalog,
    private val manager: ServerManager,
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
                bundled = dev.xcrafttm.hostlet.servers.Pumpkin.SOFTWARE, pack = null, software = dev.xcrafttm.hostlet.servers.Pumpkin.SOFTWARE, version = null, build = null, step = Step.Settings,
                settings = it.settings.copy(bedrock = true, name = "Pumpkin ${dev.xcrafttm.hostlet.servers.Pumpkin.MINECRAFT}", memoryMb = 512, port = port.toString(), preset = JvmFlagPreset.None),
            )
        }
    }

    fun pickSoftware(id: String) {
        _ui.update {
            it.copy(
                pack = null, bundled = null,
                software = id, step = Step.Version, search = "", version = null, build = null,
                settings = it.settings.copy(preset = if (Software.isProxy(id, it.type(id))) JvmFlagPreset.Velocity else JvmFlagPreset.Aikar),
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
    val voiceOffered: Boolean get() = _ui.value.software?.let { p -> dev.xcrafttm.hostlet.servers.Platform.of(p).let { it != dev.xcrafttm.hostlet.servers.Platform.Other && it != dev.xcrafttm.hostlet.servers.Platform.Velocity } } ?: false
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
                step = Step.Settings,
                settings = it.settings.copy(
                    name = it.settings.name.ifBlank { "${it.type?.name ?: it.software} ${it.version?.id}" },
                    memoryMb = if (it.proxy) minOf(512, maxMemoryMb) else minOf(2048, maxMemoryMb),
                    port = port.toString(),
                ),
            )
        }
    }

    fun updateSettings(f: (Settings) -> Settings) = _ui.update { it.copy(settings = f(it.settings)) }

    /** Goes one step back; false when already at the first step. */
    fun back(): Boolean {
        val prev = when (_ui.value.step) {
            Step.Software -> return false
            Step.Modpack, Step.Version -> Step.Software
            Step.Build -> Step.Version
            Step.Settings -> if (_ui.value.bundled != null) Step.Software else if (_ui.value.pack != null) Step.Modpack else Step.Version
        }
        _ui.update { it.copy(step = prev) }
        return true
    }

    fun create(onCreated: (Long) -> Unit) = viewModelScope.launch {
        val s = _ui.value
        if (!s.canCreate) return@launch
        _ui.update { it.copy(creating = true) }
        if (s.bundled != null) {
            val id = manager.create(
                ServerEntity(
                    name = s.settings.name.trim(), software = s.bundled, version = dev.xcrafttm.hostlet.servers.Pumpkin.MINECRAFT,
                    buildName = "", buildUuid = "", requiredJava = 0, memoryMb = s.settings.memoryMb,
                    port = s.portValue!!, jvmPreset = JvmFlagPreset.None.name, proxy = false, eulaAccepted = s.settings.eula, bedrock = s.settings.bedrock,
                ),
            )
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
            ),
            s.pack?.file,
        )
        onCreated(id)
    }
}
