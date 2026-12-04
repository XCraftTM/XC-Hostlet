package dev.xcrafttm.hostlet.spike

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.xcrafttm.hostlet.mcjars.BuildInstaller
import dev.xcrafttm.hostlet.mcjars.McJarsClient
import dev.xcrafttm.hostlet.runtime.JavaLauncher
import dev.xcrafttm.hostlet.runtime.JavaRuntimes
import dev.xcrafttm.hostlet.runtime.NetCheck
import dev.xcrafttm.hostlet.runtime.NetworkSetup
import dev.xcrafttm.hostlet.server.JvmArgs
import dev.xcrafttm.hostlet.server.JvmFlagPreset
import dev.xcrafttm.hostlet.server.JvmSettings
import dev.xcrafttm.hostlet.server.ServerLaunch
import dev.xcrafttm.hostlet.server.ServerProcess
import io.ktor.client.HttpClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.net.NetworkInterface
import javax.inject.Inject

/**
 * Phase 1 spike: install a server from mcjars, fetch the matching Java runtime and run it.
 * Replaced by the real server management in phase 3.
 */
@HiltViewModel
class SpikeViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mcJars: McJarsClient,
    private val runtimes: JavaRuntimes,
    private val network: NetworkSetup,
    launcher: JavaLauncher,
    http: HttpClient,
) : ViewModel() {

    data class Ui(
        val software: String = "PAPER",
        val version: String = "",
        val memoryMb: Int = 1536,
        val preset: JvmFlagPreset = JvmFlagPreset.Aikar,
        val customFlags: String = "",
        val serverArgs: String = "",
        val stopCommand: String = ServerProcess.DEFAULT_STOP,
        val netChecks: List<NetCheck> = emptyList(),
        val eula: Boolean = false,
        val busy: String? = null,
        val installed: String? = null,
        val javaMajor: Int? = null,
        val error: String? = null,
    )

    private val _ui = MutableStateFlow(Ui())
    val ui = _ui.asStateFlow()

    val server = ServerProcess(launcher, viewModelScope)
    private val installer = BuildInstaller(http)
    private val dir get() = File(context.filesDir, "servers/spike")

    val lanAddresses: List<String> = runCatching {
        NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .filter { it is java.net.Inet4Address }
            .map { it.hostAddress ?: "" }
    }.getOrDefault(emptyList())

    fun setSoftware(s: String) = _ui.update {
        it.copy(software = s, preset = JvmFlagPreset.defaultFor(s))
    }
    fun setStopCommand(v: String) = _ui.update { it.copy(stopCommand = v) }
    fun setPreset(p: JvmFlagPreset) = _ui.update { it.copy(preset = p) }
    fun setCustomFlags(v: String) = _ui.update { it.copy(customFlags = v) }
    fun setServerArgs(v: String) = _ui.update { it.copy(serverArgs = v) }

    fun netCheck() = work {
        val major = _ui.value.javaMajor ?: error("install first")
        val runtime = runtimes.installed(major) ?: error("Java $major missing")
        busy("Checking connections with Java $major")
        _ui.update { it.copy(netChecks = network.check(runtime)) }
    }
    fun setVersion(v: String) = _ui.update { it.copy(version = v.trim()) }
    fun setMemory(mb: Int) = _ui.update { it.copy(memoryMb = mb) }
    fun setEula(v: Boolean) = _ui.update { it.copy(eula = v) }

    fun install() = work {
        val s = _ui.value
        val (version, info) = if (s.version.isBlank()) {
            mcJars.latestRelease(s.software) ?: error("no release for ${s.software}")
        } else {
            s.version to (mcJars.versions(s.software)[s.version] ?: error("unknown version ${s.version}"))
        }
        val build = mcJars.builds(s.software, version).firstOrNull() ?: error("no builds")
        val major = runtimes.majorFor(info.java)
        busy("Java $major")
        runtimes.ensure(major) { done, total ->
            busy("Java $major: ${done / 1_048_576} / ${if (total > 0) total / 1_048_576 else "?"} MB")
        }
        dir.deleteRecursively()
        installer.install(build, dir) { busy(it) }
        _ui.update { it.copy(installed = "${s.software} $version (${build.name})", javaMajor = major) }
    }

    fun start() = work {
        val s = _ui.value
        val major = s.javaMajor ?: error("install first")
        val runtime = runtimes.installed(major) ?: error("Java $major missing")
        File(dir, "eula.txt").writeText("# accepted in XC Hostlet\neula=${s.eula}\n")
        val jar = dir.listFiles()?.firstOrNull { it.name.endsWith(".jar") && it.name.contains("server", true) }?.name
            ?: dir.listFiles()?.firstOrNull { it.name.endsWith(".jar") }?.name ?: error("no jar")
        JvmArgs.validateCustom(JvmArgs.split(s.customFlags))?.let { error(it) }
        busy("Preparing trust store")
        val system = network.jvmArgs(runtime)
        server.start(ServerLaunch(runtime, dir, jar, JvmSettings(s.memoryMb, s.preset, s.customFlags, s.serverArgs), system))
    }

    fun stop() = work { server.stop(_ui.value.stopCommand.ifBlank { ServerProcess.DEFAULT_STOP }) }
    fun send(cmd: String) = viewModelScope.launch { server.send(cmd) }

    private fun busy(msg: String) = _ui.update { it.copy(busy = msg) }

    private fun work(block: suspend () -> Unit) = viewModelScope.launch {
        _ui.update { it.copy(busy = "…", error = null) }
        try {
            block()
        } catch (e: Exception) {
            _ui.update { it.copy(error = e.message ?: e.toString()) }
        } finally {
            _ui.update { it.copy(busy = null) }
        }
    }

    @OptIn(kotlinx.coroutines.DelicateCoroutinesApi::class)
    override fun onCleared() {
        // Spike only: stop in the background instead of blocking the UI thread. Phase 3 moves
        // servers into a foreground service that outlives the screen.
        kotlinx.coroutines.GlobalScope.launch { server.stop(_ui.value.stopCommand.ifBlank { ServerProcess.DEFAULT_STOP }) }
    }
}
