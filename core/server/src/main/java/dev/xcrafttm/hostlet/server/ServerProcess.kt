package dev.xcrafttm.hostlet.server

import dev.xcrafttm.hostlet.runtime.JavaLauncher
import dev.xcrafttm.hostlet.runtime.JavaRuntime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.TimeUnit

enum class ServerState { Stopped, Starting, Running, Stopping, Crashed }

data class ServerLaunch(
    val runtime: JavaRuntime,
    val directory: File,
    val jar: String,
    val memoryMb: Int,
    val extraJvmArgs: List<String> = emptyList(),
)

/** One running Minecraft server process with its console. */
class ServerProcess(private val launcher: JavaLauncher, private val scope: CoroutineScope) {
    private val _state = MutableStateFlow(ServerState.Stopped)
    val state: StateFlow<ServerState> = _state.asStateFlow()

    private val _console = MutableStateFlow<List<String>>(emptyList())
    val console: StateFlow<List<String>> = _console.asStateFlow()

    private var process: Process? = null
    private var reader: Job? = null

    fun start(launch: ServerLaunch) {
        check(process == null) { "already running" }
        _state.value = ServerState.Starting
        val args = buildList {
            add("-Xms${minOf(512, launch.memoryMb)}M")
            add("-Xmx${launch.memoryMb}M")
            addAll(launch.extraJvmArgs)
            add("-jar"); add(launch.jar); add("nogui")
        }
        append("> java ${args.joinToString(" ")}")
        val p = try {
            launcher.processBuilder(launch.runtime, launch.directory, args).start()
        } catch (e: Exception) {
            append("! could not start: ${e.message}")
            _state.value = ServerState.Crashed
            return
        }
        process = p
        reader = scope.launch(Dispatchers.IO) {
            p.inputStream.bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    append(line)
                    if (_state.value == ServerState.Starting && DONE.containsMatchIn(line)) {
                        _state.value = ServerState.Running
                    }
                }
            }
            val code = p.waitFor()
            append("> process exited with code $code")
            process = null
            _state.update { if (it == ServerState.Stopping) ServerState.Stopped else if (code == 0) ServerState.Stopped else ServerState.Crashed }
        }
    }

    /** Sends a console command. */
    suspend fun send(command: String) = withContext(Dispatchers.IO) {
        val p = process ?: return@withContext
        append("> $command")
        p.outputStream.write((command + "\n").toByteArray())
        p.outputStream.flush()
    }

    /** Stops gracefully with `stop`, then terminates and finally kills the process. */
    suspend fun stop(graceMs: Long = 60_000) {
        val p = process ?: return
        _state.value = ServerState.Stopping
        runCatching { send("stop") }
        val exited = withTimeoutOrNull(graceMs) { withContext(Dispatchers.IO) { p.waitFor() } } != null
        if (!exited) {
            append("> server did not stop in time, terminating")
            p.destroy()
            if (!withContext(Dispatchers.IO) { p.waitFor(10, TimeUnit.SECONDS) }) p.destroyForcibly()
        }
        reader?.join()
    }

    private fun append(line: String) {
        _console.update { (it + line).takeLast(MAX_LINES) }
    }

    companion object {
        private const val MAX_LINES = 2000
        private val DONE = Regex("""Done \(\d+[.,]\d+s\)!""")
    }
}
