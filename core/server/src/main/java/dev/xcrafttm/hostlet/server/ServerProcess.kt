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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.TimeUnit

enum class ServerState { Stopped, Starting, Running, Stopping, Crashed }

data class ServerLaunch(
    val runtime: JavaRuntime,
    val directory: File,
    val jar: String,
    val jvm: JvmSettings,
    /** Flags the app adds, e.g. the trust store (see NetworkSetup). */
    val systemJvmArgs: List<String> = emptyList(),
    /** Start [jar] even when a Forge/NeoForge args file exists (e.g. to use a starter jar). */
    val forceJar: Boolean = false,
    /** Append `nogui` for vanilla/Bukkit/modded Minecraft jars (proxies and limbos have no GUI). */
    val appendNogui: Boolean = true,
)

/** One running Minecraft server process with its console. */
class ServerProcess(private val launcher: JavaLauncher, private val scope: CoroutineScope) {
    private val _state = MutableStateFlow(ServerState.Stopped)
    val state: StateFlow<ServerState> = _state.asStateFlow()

    private val _console = MutableStateFlow<List<String>>(emptyList())
    val console: StateFlow<List<String>> = _console.asStateFlow()

    private val _lines = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 512, onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST)
    /** Every console line as it arrives (for watchers; [console] keeps the history). */
    val lines: kotlinx.coroutines.flow.SharedFlow<String> = _lines

    private var process: Process? = null

    /** The pid of the running server process, if any. */
    val pid: Int? get() = process?.let(::pidOf)

    /** Wall-clock start of the running process (ms), 0 when stopped. */
    @Volatile var startedAt: Long = 0L
        private set
    private var reader: Job? = null

    fun start(launch: ServerLaunch) {
        check(process == null) { "already running" }
        _state.value = ServerState.Starting
        val argsFile = if (launch.forceJar) null else forgeArgsFile(launch.directory)
        val args = buildList {
            addAll(JvmArgs.jvm(launch.jvm))
            if (argsFile != null) {
                // Modern Forge/NeoForge: start the server directly like their run.sh does
                // (memory comes from our settings, not user_jvm_args.txt).
                add("@" + argsFile.relativeTo(launch.directory).path)
            } else {
                add("-jar"); add(launch.jar)
            }
            val serverArgs = JvmArgs.split(launch.jvm.serverArgs)
            addAll(serverArgs)
            if (launch.appendNogui && "nogui" !in serverArgs && "--nogui" !in serverArgs) add("nogui")
        }
        append("> java ${args.joinToString(" ")}")
        run(launch.directory, DONE) { launcher.processBuilder(launch.runtime, launch.directory, args, launch.systemJvmArgs) }
    }

    /**
     * Starts a server that is a program of its own instead of a Java application (e.g. Pumpkin).
     * Android only starts programs directly that come with the app; any other [executable] is run
     * through [loader], the system's own program loader.
     * The server counts as running once a console line matches [done].
     */
    fun startNative(executable: File, directory: File, args: List<String>, done: Regex, loader: String? = null) {
        check(process == null) { "already running" }
        _state.value = ServerState.Starting
        append("> ${executable.name} ${args.joinToString(" ")}".trim())
        run(directory, done) {
            ProcessBuilder(listOfNotNull(loader, executable.absolutePath) + args).directory(directory).redirectErrorStream(true).apply {
                environment()["HOME"] = directory.absolutePath
                environment()["TMPDIR"] = directory.absolutePath
            }
        }
    }

    /**
     * Starts a program that is no Minecraft server (an app): [command] with [environment] in
     * [directory]. There is no line that tells such a program is up; it counts as running at once.
     */
    fun startCommand(
        command: List<String>, directory: File, environment: Map<String, String>, label: String,
        /** A command run by hand (e.g. `npm install`): however it ends, that is not a crash. */
        oneOff: Boolean = false,
    ) {
        check(process == null) { "already running" }
        this.oneOff = oneOff
        _state.value = ServerState.Starting
        append("> $label")
        run(directory, null) {
            ProcessBuilder(command).directory(directory).redirectErrorStream(true).apply { environment().putAll(environment) }
        }
    }

    @Volatile private var oneOff = false

    private fun run(directory: File, done: Regex?, builder: () -> ProcessBuilder) {
        val p = try {
            builder().start()
        } catch (e: Exception) {
            append("! could not start: ${e.message}")
            _state.value = ServerState.Crashed
            return
        }
        process = p
        startedAt = System.currentTimeMillis()
        if (done == null) _state.value = ServerState.Running
        // The console is also kept on disk, so a crash can be read after the app restarts.
        val log = File(directory, "logs/hostlet-console.log").apply { parentFile?.mkdirs() }
        reader = scope.launch(Dispatchers.IO) {
            log.bufferedWriter().use { file ->
              // Reading fails with an IOException when the process is killed meanwhile.
              runCatching { p.inputStream.bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    append(line)
                    file.write(line); file.newLine(); file.flush()
                    if (done != null && _state.value == ServerState.Starting && done.containsMatchIn(line)) {
                        _state.value = ServerState.Running
                    }
                }
              } }
            }
            val code = p.waitFor()
            append("> process exited with code $code")
            process = null
            startedAt = 0L
            val byHand = oneOff
            oneOff = false
            _state.update { if (it == ServerState.Stopping || byHand) ServerState.Stopped else if (code == 0) ServerState.Stopped else ServerState.Crashed }
        }
    }

    /** Sends a console command; `^C` sends SIGINT instead. */
    suspend fun send(command: String) = withContext(Dispatchers.IO) {
        val p = process ?: return@withContext
        if (command.trim() == CTRL_C) return@withContext interrupt(p)
        append("> $command")
        p.outputStream.write((command + "\n").toByteArray())
        p.outputStream.flush()
    }

    /**
     * Stops the server like a panel does with an egg's stop setting. Default `^C` sends SIGINT
     * (Ctrl+C): the JVM runs Minecraft's shutdown hook, which saves the worlds and stops cleanly,
     * whether or not the console reads its input. A custom console command can be configured
     * instead; without a reaction within [reactMs] the app falls back to `^C`. After [graceMs]
     * the process is killed.
     */
    suspend fun stop(stopCommand: String = DEFAULT_STOP, reactMs: Long = 10_000, graceMs: Long = 60_000) {
        val p = process ?: return
        _state.value = ServerState.Stopping
        val before = _console.value.size
        if (stopCommand.trim() == CTRL_C) {
            interrupt(p)
        } else {
            runCatching { send(stopCommand) }
            val reacted = withTimeoutOrNull(reactMs) {
                while (p.isAlive && _console.value.drop(before + 1).none { STOPPING.containsMatchIn(it) }) delay(200)
            } != null
            if (!reacted && p.isAlive) {
                append("> no reaction to \"$stopCommand\", sending ^C")
                interrupt(p)
            }
        }
        // waitFor() blocks; runInterruptible lets the timeout actually cancel it.
        val exited = withTimeoutOrNull(graceMs) { runInterruptible(Dispatchers.IO) { p.waitFor() } } != null
        if (!exited) {
            append("> server did not stop in time, killing it")
            pidOf(p)?.let { root -> descendants(root).forEach { android.os.Process.killProcess(it) } }
            p.destroyForcibly()
        }
        reader?.join()
    }

    /** Sends SIGINT (`^C`); falls back to SIGTERM when the pid is unknown. */
    private fun interrupt(p: Process) {
        append("> ^C")
        val pid = pidOf(p)
        if (pid != null) {
            // Like Ctrl+C in a terminal: the program and what it started (npm starts node, ...).
            descendants(pid).forEach { android.os.Process.sendSignal(it, SIGINT) }
            android.os.Process.sendSignal(pid, SIGINT)
        } else p.destroy()
    }

    /** Kills the process immediately (e.g. when the app is being torn down). */
    fun kill() {
        val p = process ?: return
        // A kill the user asked for is a stop, not a crash (no auto-restart).
        _state.value = ServerState.Stopping
        append("> killed")
        pidOf(p)?.let { root -> descendants(root).forEach { android.os.Process.killProcess(it) } }
        p.destroyForcibly()
    }

    /** A line of the app's own in the console (e.g. what it did before the start). */
    fun note(line: String) = append("> $line")

    private fun append(line: String) {
        _console.update { (it + line).takeLast(MAX_LINES) }
        _lines.tryEmit(line)
    }

    companion object {
        private const val MAX_LINES = 2000

        /** `unix_args.txt` of a modern Forge/NeoForge server, if the folder holds one. */
        fun forgeArgsFile(dir: File): File? =
            listOf("libraries/net/minecraftforge/forge", "libraries/net/neoforged/neoforge", "libraries/net/neoforged/forge")
                .map { File(dir, it) }.filter { it.isDirectory }
                .flatMap { base -> base.listFiles().orEmpty().map { File(it, "unix_args.txt") } }
                .filter { it.isFile }
                .maxByOrNull { it.parentFile!!.lastModified() }

        /** The jar to start in a server folder: `server.jar` if present, else the most likely one. */
        fun pickJar(dir: File): String? {
            val jars = dir.listFiles()?.filter { it.isFile && it.name.endsWith(".jar") }.orEmpty()
            return (jars.firstOrNull { it.name == "server.jar" }
                ?: jars.firstOrNull { it.name.contains("server", true) && !it.name.startsWith("minecraft_server") }
                ?: jars.singleOrNull())?.name
        }
        /** Every process started by [root], directly or not (only the app's own processes are visible). */
        fun descendants(root: Int): List<Int> {
            val parents = HashMap<Int, Int>()
            File("/proc").listFiles().orEmpty().forEach { dir ->
                val pid = dir.name.toIntOrNull() ?: return@forEach
                // "pid (name) state ppid ...": the name may contain spaces and brackets.
                val stat = runCatching { File(dir, "stat").readText() }.getOrNull() ?: return@forEach
                stat.substringAfterLast(')').trim().split(' ').getOrNull(1)?.toIntOrNull()?.let { parents[pid] = it }
            }
            val found = ArrayList<Int>()
            var layer = listOf(root)
            while (layer.isNotEmpty()) {
                layer = parents.filter { it.value in layer && it.key !in found && it.key != root }.keys.toList()
                found += layer
            }
            return found
        }

        const val CTRL_C = "^C"

        /**
         * Default stop setting: `^C` (SIGINT) for every software. It stops servers and proxies
         * alike through the JVM shutdown hook and does not depend on the console reading input.
         */
        const val DEFAULT_STOP = CTRL_C
        private const val SIGINT = 2

        /** The pid of a child process (`Process.pid()` is not available on every Android version). */
        fun pidOf(p: Process): Int? = runCatching {
            p.javaClass.getMethod("pid").invoke(p).let { (it as Number).toInt() }
        }.recoverCatching {
            p.javaClass.getDeclaredField("pid").apply { isAccessible = true }.getInt(p)
        }.getOrNull()

        private val STOPPING = Regex("(?i)stopping (the )?server|closing server|shutting down")
        private val DONE = Regex("""Done \(\d+[.,]\d+s\)!|Listening on /|Server started on /|Limbo server listening""")
    }
}
