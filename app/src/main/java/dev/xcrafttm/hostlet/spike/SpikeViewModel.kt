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
    launcher: JavaLauncher,
    http: HttpClient,
) : ViewModel() {

    data class Ui(
        val software: String = "PAPER",
        val version: String = "",
        val memoryMb: Int = 1536,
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

    fun setSoftware(s: String) = _ui.update { it.copy(software = s) }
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
        server.start(ServerLaunch(runtime, dir, jar, s.memoryMb))
    }

    fun stop() = work { server.stop() }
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

    override fun onCleared() {
        // Never leave an orphaned server behind when the screen goes away.
        server.let { s -> kotlinx.coroutines.runBlocking { s.stop(graceMs = 15_000) } }
    }
}
