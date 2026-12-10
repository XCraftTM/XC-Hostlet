package dev.xcrafttm.hostlet.ui.detail

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.xcrafttm.hostlet.ServerRoute
import dev.xcrafttm.hostlet.data.ServerDao
import dev.xcrafttm.hostlet.mcjars.McJarsClient
import dev.xcrafttm.hostlet.mcjars.SoftwareType
import dev.xcrafttm.hostlet.servers.ServerManager
import dev.xcrafttm.hostlet.tunnel.GatewayConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import dev.xcrafttm.hostlet.server.ProcessStats
import dev.xcrafttm.hostlet.server.ProcessUsage
import java.net.Inet4Address
import java.net.NetworkInterface
import javax.inject.Inject

@HiltViewModel
class ServerDetailViewModel @Inject constructor(
    private val serverSizes: dev.xcrafttm.hostlet.servers.ServerSizes,
    private val catalog: dev.xcrafttm.hostlet.servers.SoftwareCatalog,
    savedState: SavedStateHandle,
    private val dao: ServerDao,
    private val manager: ServerManager,
    mcJars: McJarsClient,
    private val uiPrefs: dev.xcrafttm.hostlet.ui.common.UiPrefs,
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context,
    private val automation: dev.xcrafttm.hostlet.servers.Automation,
    private val transfer: dev.xcrafttm.hostlet.servers.Transfer,
    private val upgrader: dev.xcrafttm.hostlet.servers.Upgrader,
    private val backups: dev.xcrafttm.hostlet.servers.Backups,
) : ViewModel() {
    val barTabs = uiPrefs.barTabs
    fun setBarTabs(tabs: List<String>) = uiPrefs.setBarTabs(tabs)

    val id: Long = savedState.toRoute<ServerRoute>().id

    val server = dao.observe(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val state = manager.process(id).state
    val sleeping = manager.sleeping.map { id in it }.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val restartNeeded = manager.restartNeeded.map { id in it }.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    fun dismissRestartBanner() = manager.clearRestartNeeded(id)
    val console = manager.process(id).console
    val install = manager.installs.map { it[id] }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val error = manager.errors.map { it[id] }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _type = MutableStateFlow<SoftwareType?>(null)
    val type: StateFlow<SoftwareType?> = _type

    /** One reading of the running server: load, memory, and bytes per second down and up. */
    data class LiveSample(val cpuPercent: Float, val memoryMb: Int, val rxPerSecond: Long, val txPerSecond: Long)
    private val _live = MutableStateFlow<List<LiveSample>>(emptyList())
    /** The last half minute, for the small graphs over the console; empty while the server is stopped. */
    val live: StateFlow<List<LiveSample>> = _live

    private val _usage = MutableStateFlow<Pair<ProcessUsage, Long>?>(null)
    /** CPU/RAM of the running server and its start time. */
    val usage: StateFlow<Pair<ProcessUsage, Long>?> = _usage

    init {
        viewModelScope.launch {
            // Follows the server: its software can change (see Upgrader.switch).
            kotlinx.coroutines.flow.combine(dao.observe(id), catalog.types) { s, _ -> s?.software?.let(catalog::type) }.collect { _type.value = it }
        }
        viewModelScope.launch {
            val stats = ProcessStats()
            val uid = android.os.Process.myUid()
            var rx = android.net.TrafficStats.getUidRxBytes(uid)
            var tx = android.net.TrafficStats.getUidTxBytes(uid)
            var at = System.nanoTime()
            while (isActive) {
                val process = manager.process(id)
                val use = process.pid?.let { pid -> stats.sample(pid)?.let { it to process.startedAt } }
                _usage.value = use
                // Android counts traffic per app, not per process: this is what the app and all
                // its servers send and receive together.
                val nowRx = android.net.TrafficStats.getUidRxBytes(uid)
                val nowTx = android.net.TrafficStats.getUidTxBytes(uid)
                val now = System.nanoTime()
                val seconds = ((now - at) / 1e9).coerceAtLeast(0.1)
                if (use != null) {
                    val sample = LiveSample(use.first.cpuPercent, use.first.memoryMb, ((nowRx - rx) / seconds).toLong().coerceAtLeast(0), ((nowTx - tx) / seconds).toLong().coerceAtLeast(0))
                    _live.update { (it + sample).takeLast(LIVE_SAMPLES) }
                } else if (_live.value.isNotEmpty()) _live.value = emptyList()
                rx = nowRx; tx = nowTx; at = now
                delay(LIVE_INTERVAL_MS)
            }
        }
    }

    val gatewayConfig = manager.gateway.config
    val gatewayTunnels = manager.gateway.tunnels
    fun setGatewayConfig(c: GatewayConfig) = manager.gateway.setConfig(c)
    fun setGatewayName(name: String?) = viewModelScope.launch { dao.setGatewayName(id, name) }

    fun bedrockSupported(s: dev.xcrafttm.hostlet.data.ServerEntity) = manager.addons.bedrockSupported(s)
    fun voiceSupported(s: dev.xcrafttm.hostlet.data.ServerEntity) = manager.addons.voiceSupported(s)
    fun bedrockBuiltIn(s: dev.xcrafttm.hostlet.data.ServerEntity) = manager.addons.bedrockBuiltIn(s)
    fun bedrockPort(s: dev.xcrafttm.hostlet.data.ServerEntity) = manager.addons.bedrockPort(s)
    fun viaSupported(s: dev.xcrafttm.hostlet.data.ServerEntity) = manager.addons.viaSupported(s)
    private val _via = MutableStateFlow(false)
    /** Whether players with other Minecraft versions may join (ViaVersion managed by the app). */
    val via: StateFlow<Boolean> = _via
    init { viewModelScope.launch { dao.get(id)?.let { _via.value = manager.addons.viaEnabled(it) } } }
    fun setVia(on: Boolean) = viewModelScope.launch { dao.get(id)?.let { manager.addons.setViaEnabled(it, on); _via.value = manager.addons.viaEnabled(it); manager.markRestartNeeded(id) } }
    fun setBedrock(on: Boolean) = viewModelScope.launch { dao.get(id)?.let { dao.update(it.copy(bedrock = on)); manager.markRestartNeeded(id) } }
    fun setVoiceChat(on: Boolean) = viewModelScope.launch { dao.get(id)?.let { dao.update(it.copy(voiceChat = on)); manager.markRestartNeeded(id) } }

    fun setAutoRestart(on: Boolean) = viewModelScope.launch {
        dao.get(id)?.let { dao.update(it.copy(autoRestart = on)) }
    }

    /** IPv4 addresses of the device in local networks (Wi-Fi, hotspot, Ethernet). */
    fun lanAddresses(): List<String> = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && !it.name.startsWith("rmnet") && !it.name.startsWith("dummy") }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .mapNotNull { it.hostAddress }
    }.getOrDefault(emptyList())

    fun start() = manager.requestStart(id)
    fun stop() = manager.requestStop(id)
    fun restart() = manager.requestRestart(id)
    fun kill() = manager.process(id).kill()
    fun send(command: String) {
        manager.requestSend(id, command)
        if (command != "^C") {
            _recent.update { (listOf(command) + it.filter { c -> c != command }).take(30) }
            prefs.edit().putString("recent-$id", _recent.value.joinToString("\n")).apply()
        }
    }

    private val prefs = context.getSharedPreferences("console", Context.MODE_PRIVATE)
    private val _recent = MutableStateFlow(prefs.getString("recent-$id", "").orEmpty().split("\n").filter { it.isNotBlank() })
    /** Commands sent to this server, newest first. */
    val recent: StateFlow<List<String>> = _recent
    val online = automation.players.map { it[id].orEmpty() }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())
    val history = automation.history.map { it[id].orEmpty() }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    private val _working = MutableStateFlow(false)
    /** An export or copy of the whole server is being made. */
    val working: StateFlow<Boolean> = _working

    /** Packs the server into one file and hands it to [share] (the share sheet). */
    fun exportForSharing(share: (android.net.Uri) -> Unit, failed: (String) -> Unit) = viewModelScope.launch {
        _working.value = true
        runCatching { transfer.exportForSharing(id) }.fold(share) { failed(it.message ?: "$it") }
        _working.value = false
    }

    private val _copy = MutableStateFlow<dev.xcrafttm.hostlet.servers.Transfer.CopyProgress?>(null)
    /** Progress of the duplicate being made; null when none is. */
    val copy: StateFlow<dev.xcrafttm.hostlet.servers.Transfer.CopyProgress?> = _copy
    private var copyJob: kotlinx.coroutines.Job? = null

    fun duplicate(suffix: String, done: (Long) -> Unit, failed: (String) -> Unit) {
        copyJob = viewModelScope.launch {
            try {
                val copy = transfer.duplicate(id, suffix) { _copy.value = it }
                done(copy)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                failed(e.message ?: "$e")
            } finally {
                _copy.value = null
            }
        }
    }

    /** Stops the duplicate; what was copied so far is removed. */
    fun cancelDuplicate() { copyJob?.cancel() }

    private val _versions = MutableStateFlow<List<dev.xcrafttm.hostlet.mcjars.Version>?>(null)
    /** Versions the server can switch to; null until loaded. */
    val versions: StateFlow<List<dev.xcrafttm.hostlet.mcjars.Version>?> = _versions
    fun loadVersions() = viewModelScope.launch { _versions.value = runCatching { upgrader.versions(id) }.getOrDefault(emptyList()) }

    private val _software = MutableStateFlow<List<Pair<String, dev.xcrafttm.hostlet.mcjars.SoftwareType>>?>(null)
    /** Software the server could run as instead; null until loaded. */
    val softwareChoices: StateFlow<List<Pair<String, dev.xcrafttm.hostlet.mcjars.SoftwareType>>?> = _software
    fun loadSoftware() = viewModelScope.launch { _software.value = runCatching { upgrader.softwareChoices(id) }.getOrDefault(emptyList()) }
    /** The versions of [software]; null marks "loading". */
    fun loadVersionsOf(software: String) = viewModelScope.launch {
        _versions.value = null
        _versions.value = runCatching { upgrader.versionsOf(software) }.getOrDefault(emptyList())
    }
    fun softwareKind(software: String) = upgrader.kind(software)

    /** Switches software and version; [done] gets the add-ons without a build for the new version. */
    fun switchSoftware(software: String, version: dev.xcrafttm.hostlet.mcjars.Version, wipe: Boolean, done: (List<String>) -> Unit, failed: (String) -> Unit) = viewModelScope.launch {
        _working.value = true
        runCatching { upgrader.switch(id, software, version, wipe) }.fold(done) { failed(it.message ?: "$it") }
        _working.value = false
    }

    /** Switches the Minecraft version; [done] gets the add-ons without a build for it. */
    fun changeVersion(version: dev.xcrafttm.hostlet.mcjars.Version, done: (List<String>) -> Unit, failed: (String) -> Unit) = viewModelScope.launch {
        _working.value = true
        runCatching { upgrader.change(id, version) }.fold(done) { failed(it.message ?: "$it") }
        _working.value = false
    }

    private val _pumpkinBuilds = MutableStateFlow<List<dev.xcrafttm.hostlet.servers.PumpkinBuilds.Build>?>(null)
    /** Pumpkin builds to choose from; null until loaded. */
    val pumpkinBuilds: StateFlow<List<dev.xcrafttm.hostlet.servers.PumpkinBuilds.Build>?> = _pumpkinBuilds
    fun loadPumpkinBuilds() = viewModelScope.launch { _pumpkinBuilds.value = null; _pumpkinBuilds.value = runCatching { manager.pumpkinBuilds.builds(refresh = true) }.getOrDefault(emptyList()) }

    /** Switches the server to another Pumpkin build and downloads it. */
    fun setPumpkinBuild(build: dev.xcrafttm.hostlet.servers.PumpkinBuilds.Build) = viewModelScope.launch {
        dao.get(id)?.let { dao.update(it.copy(buildName = build.tag, version = build.minecraft ?: it.version)) }
        manager.install(id)
    }

    /** Storage the server's folder takes on the phone; counted on opening and whenever the server starts or stops. */
    val size: StateFlow<Long?> = serverSizes.bytes.map { it[id] }.stateIn(viewModelScope, SharingStarted.Eagerly, serverSizes.bytes.value[id])
    init { viewModelScope.launch { state.collect { serverSizes.refresh(listOf(id), maxAgeMs = 0) } } }

    // ---- apps (Node.js, Python)
    private val dir = java.io.File(context.filesDir, "servers/$id")
    /** Start commands that fit the project's files as they are now. */
    fun appPresets() = server.value?.let { dev.xcrafttm.hostlet.servers.Apps.presets(it.software, dir) }.orEmpty()
    fun saveApp(command: String, env: String) = viewModelScope.launch { dao.get(id)?.let { dao.update(it.copy(serverArgs = command, appEnv = env)) } }
    fun setAppInstall(on: Boolean) = viewModelScope.launch { dao.get(id)?.let { dao.update(it.copy(appInstall = on)) } }
    /** The next start installs the dependencies again, whether or not their list changed. */
    fun forgetDependencies() { java.io.File(dir, dev.xcrafttm.hostlet.servers.Apps.DEPS_MARK).delete() }
    /** Switches to another runtime (e.g. Node.js LTS to Current) and installs it. */
    fun setAppRuntime(pkg: String, label: String) = viewModelScope.launch {
        dao.get(id)?.let { if (it.buildUuid != pkg) { dao.update(it.copy(buildUuid = pkg, buildName = label)); forgetDependencies(); manager.install(id) } }
    }

    /** A backup from the menu; it shows up in the backups tab. */
    fun backupNow() = viewModelScope.launch {
        _working.value = true
        runCatching { backups.create(id) }
        _working.value = false
    }

    fun sleepNow() = manager.requestSleep(id)

    fun rename(name: String) = viewModelScope.launch { dao.setName(id, name) }
    fun reinstall() = manager.install(id)
    fun delete() = manager.requestDelete(id)

    companion object {
        /** The small graphs over the console show the last 30 seconds, one reading a second. */
        const val LIVE_INTERVAL_MS = 1000L
        /** Readings kept for them: the 30 on screen and the newest, which glides in. */
        const val LIVE_SAMPLES = 32
    }
}
