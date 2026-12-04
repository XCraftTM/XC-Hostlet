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

enum class Step { Software, Version, Build, Settings }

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
) {
    val type: SoftwareType? get() = (types as? Load.Ready)?.value?.values?.firstNotNullOfOrNull { it[software] }
    val proxy: Boolean get() = software?.let { Software.isProxy(it, type) } ?: false
    val portValue: Int? get() = settings.port.toIntOrNull()?.takeIf { it in 1024..65535 }
    val flagsError: String? get() = JvmArgs.validateCustom(JvmArgs.split(settings.customFlags))
    val canCreate: Boolean
        get() = build != null && settings.name.isNotBlank() && portValue != null && flagsError == null &&
            (proxy || settings.eula) && !creating
}

@HiltViewModel
class CreateServerViewModel @Inject constructor(
    @ApplicationContext context: Context,
    private val mcJars: McJarsClient,
    private val manager: ServerManager,
) : ViewModel() {
    private val _ui = MutableStateFlow(CreateUi())
    val ui: StateFlow<CreateUi> = _ui.asStateFlow()

    /** Device RAM in MB and the most a server may get (Android and other apps need the rest). */
    val deviceMb: Int = ActivityManager.MemoryInfo().also {
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(it)
    }.totalMem.div(1024 * 1024).toInt()
    val maxMemoryMb: Int = ((deviceMb - 1536).coerceAtLeast(768) / 256) * 256

    private var versionsJob: Job? = null

    init { loadTypes() }

    fun loadTypes() = viewModelScope.launch {
        _ui.update { it.copy(types = Load.Loading) }
        _ui.update { it.copy(types = runCatching { mcJars.types() }.fold({ Load.Ready(it) }, { Load.Failed(it.message ?: "$it") })) }
    }

    fun pickSoftware(id: String) {
        _ui.update {
            it.copy(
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

    fun pickVersion(v: Version) {
        _ui.update { it.copy(version = v, step = Step.Build, builds = Load.Loading, build = null) }
        loadBuilds()
    }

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
            Step.Version -> Step.Software
            Step.Build -> Step.Version
            Step.Settings -> Step.Build
        }
        _ui.update { it.copy(step = prev) }
        return true
    }

    fun create(onCreated: (Long) -> Unit) = viewModelScope.launch {
        val s = _ui.value
        if (!s.canCreate) return@launch
        _ui.update { it.copy(creating = true) }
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
            ),
        )
        onCreated(id)
    }
}
