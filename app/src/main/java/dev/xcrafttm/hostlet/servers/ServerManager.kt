package dev.xcrafttm.hostlet.servers

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import androidx.core.app.NotificationCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.xcrafttm.hostlet.MainActivity
import dev.xcrafttm.hostlet.R
import dev.xcrafttm.hostlet.data.InstallState
import dev.xcrafttm.hostlet.data.ScheduleDao
import dev.xcrafttm.hostlet.data.ServerDao
import dev.xcrafttm.hostlet.data.ServerEntity
import dev.xcrafttm.hostlet.data.StatDao
import dev.xcrafttm.hostlet.di.AppScope
import dev.xcrafttm.hostlet.runtime.AndroidCompat
import dev.xcrafttm.hostlet.runtime.JavaLauncher
import dev.xcrafttm.hostlet.runtime.NetworkSetup
import dev.xcrafttm.hostlet.runtime.PackagedRuntimes
import dev.xcrafttm.hostlet.server.JvmFlagPreset
import dev.xcrafttm.hostlet.server.JvmSettings
import dev.xcrafttm.hostlet.server.ServerLaunch
import dev.xcrafttm.hostlet.server.ServerProcess
import dev.xcrafttm.hostlet.server.ServerState
import dev.xcrafttm.hostlet.tunnel.Gateway
import dev.xcrafttm.hostlet.ui.common.formatMb
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Owns every server's process, console and lifecycle (start, stop, sleep, crash recovery,
 * deletion). Installation and build updates are delegated to [ServerInstaller].
 */
@Singleton
class ServerManager @Inject constructor(
    @ApplicationContext private val context: Context,
    @AppScope private val scope: CoroutineScope,
    private val dao: ServerDao,
    private val launcher: JavaLauncher,
    private val network: NetworkSetup,
    private val compat: AndroidCompat,
    val gateway: Gateway,
    val addons: Addons,
    private val schedules: ScheduleDao,
    private val statDao: StatDao,
    private val serverInstaller: ServerInstaller,
) {
    private val processes = HashMap<Long, ServerProcess>()

    private val _active = MutableStateFlow<List<Long>>(emptyList())
    /** Servers whose process is starting, running or stopping. */
    val active: StateFlow<List<Long>> = _active.asStateFlow()

    /** Crash times per server, for the auto-restart limit. */
    private val crashes = HashMap<Long, ArrayDeque<Long>>()

    val installs: StateFlow<Map<Long, InstallProgress>> get() = serverInstaller.installs
    val pumpkinBuilds: PumpkinBuilds get() = serverInstaller.pumpkinBuilds
    val packaged: PackagedRuntimes get() = serverInstaller.packaged

    private val _errors = MutableStateFlow<Map<Long, String>>(emptyMap())
    /** The last error per server when starting failed before the process ran. */
    val errors: StateFlow<Map<Long, String>> = _errors.asStateFlow()

    private val _restartNeeded = MutableStateFlow<Set<Long>>(emptySet())
    /** Running servers whose configuration or add-ons were changed and need a restart to apply. */
    val restartNeeded: StateFlow<Set<Long>> = _restartNeeded.asStateFlow()
    fun markRestartNeeded(id: Long) { if (isRunning(id)) _restartNeeded.update { it + id } }
    fun clearRestartNeeded(id: Long) { _restartNeeded.update { it - id } }

    /** The process wrapper of [id] (created on first use, so its state can be observed). */
    @Synchronized
    fun process(id: Long): ServerProcess = processes.getOrPut(id) { ServerProcess(launcher, scope).also { watch(id, it) } }

    private val _sleeping = MutableStateFlow<Set<Long>>(emptySet())
    /** Servers that sleep: the process is stopped, a [WakeListener] holds the port. */
    val sleeping: StateFlow<Set<Long>> = _sleeping.asStateFlow()
    private val wakers = HashMap<Long, WakeListener>()

    /** Servers between "start requested" and the process running (runtime download, trust store). */
    private val preparing = ConcurrentHashMap.newKeySet<Long>()

    private val _lastExit = MutableStateFlow<Pair<Int, String>?>(null)
    /** Why Android ended the app while servers ran, last time (text resource, server names). */
    val lastExit: StateFlow<Pair<Int, String>?> = _lastExit.asStateFlow()
    fun dismissLastExit() { _lastExit.value = null }

    init {
        killOrphans()
        checkLastExit()
    }

    /** Remembers which servers run, so the next app start can tell when they were cut off. */
    fun noteRunning(names: List<String>) {
        val prefs = context.getSharedPreferences("state", Context.MODE_PRIVATE)
        val value = names.joinToString(", ")
        if (prefs.getString("running", "") != value) prefs.edit().putString("running", value).apply()
    }

    private fun checkLastExit() = runCatching {
        val prefs = context.getSharedPreferences("state", Context.MODE_PRIVATE)
        val names = prefs.getString("running", "").orEmpty()
        prefs.edit().remove("running").apply()
        if (names.isEmpty() || Build.VERSION.SDK_INT < 30) return@runCatching
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val exit = am.getHistoricalProcessExitReasons(context.packageName, 0, 1).firstOrNull() ?: return@runCatching
        val text = when (exit.reason) {
            ApplicationExitInfo.REASON_LOW_MEMORY -> R.string.exit_low_memory
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> R.string.exit_battery
            ApplicationExitInfo.REASON_USER_REQUESTED, ApplicationExitInfo.REASON_USER_STOPPED -> R.string.exit_user
            ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE, ApplicationExitInfo.REASON_ANR -> R.string.exit_crash
            ApplicationExitInfo.REASON_PACKAGE_UPDATED -> return@runCatching
            else -> R.string.exit_system
        }
        _lastExit.value = text to names
    }

    /**
     * Kills server processes left over from an earlier app process (the app was killed while
     * servers ran): nobody reads their console any more and they still hold their ports.
     */
    private fun killOrphans() = runCatching {
        val me = Process.myPid()
        File("/proc").listFiles { f -> f.name.all(Char::isDigit) }?.forEach { dir ->
            val pid = dir.name.toIntOrNull() ?: return@forEach
            if (pid == me) return@forEach
            val cmd = runCatching { File(dir, "cmdline").readText() }.getOrNull() ?: return@forEach
            if ("libhostletlaunch.so" in cmd) Process.killProcess(pid)
        }
    }

    /** Tracks which servers are active (for the service) and restarts crashed ones. */
    private fun watch(id: Long, process: ServerProcess) = scope.launch {
        var previous = ServerState.Stopped
        process.state.collect { state ->
            refreshActive(id, state)
            if (state == ServerState.Crashed && previous != ServerState.Crashed) onCrash(id)
            previous = state
        }
    }

    /** A server is active (keeps the service alive) while it prepares, runs, stops or sleeps. */
    private fun refreshActive(id: Long, state: ServerState = process(id).state.value) {
        val active = id in preparing || id in _sleeping.value || state == ServerState.Starting || state == ServerState.Running || state == ServerState.Stopping
        _active.update { list -> if (active) (if (id in list) list else list + id) else list - id }
    }

    /**
     * Puts a running server to sleep: it saves and stops, which frees its memory, while its
     * address keeps answering. The first player who tries to join wakes it.
     */
    suspend fun sleep(id: Long) {
        val server = dao.get(id) ?: return
        if (server.proxy || process(id).state.value != ServerState.Running) return
        _sleeping.update { it + id }
        stopProcess(id)
        val listener = WakeListener(
            server.port,
            context.getString(R.string.sleep_motd, server.name),
            context.getString(R.string.sleep_waking),
        ) { requestStart(id) }
        val ok = process(id).state.value == ServerState.Stopped && id in _sleeping.value && runCatching { listener.start() }.isSuccess
        if (ok) synchronized(wakers) { wakers[id] = listener } else {
            listener.close()
            _sleeping.update { it - id }
        }
        refreshActive(id)
    }

    /** Ends a server's sleep without starting it; true when it was asleep. */
    private fun endSleep(id: Long): Boolean {
        synchronized(wakers) { wakers.remove(id) }?.close()
        val was = id in _sleeping.value
        _sleeping.update { it - id }
        return was
    }

    private suspend fun onCrash(id: Long) {
        val server = dao.get(id) ?: return
        if (!server.autoRestart) { notifyCrash(server, restarting = false); return }
        val now = System.currentTimeMillis()
        val recent = synchronized(crashes) {
            crashes.getOrPut(id) { ArrayDeque() }.apply {
                addLast(now)
                while (isNotEmpty() && now - first() > CRASH_WINDOW_MS) removeFirst()
            }.size
        }
        if (recent > MAX_RESTARTS) {
            _errors.update { it + (id to context.getString(R.string.error_crash_loop, recent)) }
            notifyCrash(server, restarting = false)
            return
        }
        notifyCrash(server, restarting = true)
        delay(5_000)
        if (process(id).state.value == ServerState.Crashed) start(id)
    }

    /** Tells about a crash when the app is not in front: what happened, and the reason when it is a known one. */
    private fun notifyCrash(server: ServerEntity, restarting: Boolean) {
        runCatching {
            val reason = Diagnosis.find(process(server.id).console.value)?.let { context.getString(it.text, it.detail) }
            val text = context.getString(if (restarting) R.string.notify_crashed else R.string.notify_crashed_stopped) + (reason?.let { " $it" } ?: "")
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(PROBLEMS, context.getString(R.string.channel_problems), NotificationManager.IMPORTANCE_DEFAULT))
            val open = PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            nm.notify(
                "crash/${server.id}".hashCode(),
                NotificationCompat.Builder(context, PROBLEMS).setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle(server.name).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
                    .setContentIntent(open).setAutoCancel(true).build(),
            )
        }
    }

    fun isRunning(id: Long) = process(id).state.value.let { it != ServerState.Stopped && it != ServerState.Crashed }

    /** Creates the server entry and installs it in the background. Returns its id. */
    suspend fun create(server: ServerEntity, modpack: File? = null, source: File? = null): Long {
        val id = dao.insert(server.copy(installState = InstallState.Installing))
        // An app's project archive waits like a modpack does.
        if (source != null) withContext(Dispatchers.IO) {
            source.copyTo(File(server.copy(id = id).directory(context), Apps.PENDING_SOURCE).apply { parentFile?.mkdirs() }, overwrite = true)
            source.delete()
        }
        // The pack waits in the server's folder until the server itself is installed.
        if (modpack != null) withContext(Dispatchers.IO) {
            modpack.copyTo(File(server.copy(id = id).directory(context), ServerInstaller.PENDING_PACK).apply { parentFile?.mkdirs() }, overwrite = true)
        }
        install(id)
        return id
    }

    /** (Re)installs the server's build into its folder; worlds and configs stay. */
    fun install(id: Long) = serverInstaller.install(id)

    /** Applies the server connector: a proxy gets its backends, a backend its proxy's forwarding config. */
    private suspend fun connect(server: ServerEntity, dir: File): Boolean {
        val all = dao.all()
        return withContext(Dispatchers.IO) {
            if (Connector.isProxy(server)) {
                val backends = all.filter { it.proxyId == server.id && Connector.isCompatible(server, it) }
                if (backends.isEmpty()) true else Connector.applyProxy(server, dir, backends)
            } else {
                all.firstOrNull { it.id == server.proxyId }?.let { proxy ->
                    if (Connector.isCompatible(proxy, server)) Connector.applyBackend(server, dir, proxy, proxy.directory(context))
                }
                true
            }
        }
    }

    /** Puts a server behind a proxy (or makes it stand-alone again with null). */
    suspend fun setProxy(id: Long, proxyId: Long?) {
        val server = dao.get(id) ?: return
        if (proxyId != null) {
            val proxy = dao.get(proxyId) ?: return
            if (!Connector.isCompatible(proxy, server)) return
        }
        dao.setProxy(id, proxyId)
        if (proxyId == null) withContext(Dispatchers.IO) { Connector.detachBackend(server, server.directory(context)) }
    }

    /** Refuses to start when the running servers and this one would need more memory than the device can spare. */
    private suspend fun checkMemory(server: ServerEntity) {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = ActivityManager.MemoryInfo().also(am::getMemoryInfo)
        val budget = (info.totalMem / (1024 * 1024)).toInt() - 1536
        var running = 0
        for (id in active.value) if (id != server.id) running += dao.get(id)?.memoryMb ?: 0
        check(running + server.memoryMb <= budget.coerceAtLeast(768)) {
            context.getString(R.string.error_memory, formatMb(running), formatMb(server.memoryMb), formatMb(budget.coerceAtLeast(768)))
        }
    }

    suspend fun start(id: Long) {
        val server = dao.get(id) ?: return
        val process = process(id)
        if (isRunning(id)) return
        endSleep(id)
        clearRestartNeeded(id)
        _errors.update { it - id }
        try {
            check(server.installState == InstallState.Ready) { context.getString(R.string.error_not_installed) }
            checkMemory(server)
            // The service keeps the app (and so the server) alive in the background. The server
            // counts as active from now on, or the service would stop itself before it runs.
            preparing += id
            context.getSharedPreferences("ui", Context.MODE_PRIVATE).edit().putLong(HostletTile.LAST_SERVER, id).apply()
            _active.update { if (id in it) it else it + id }
            ServerService.start(context)
            when {
                Apps.isApp(server.software) -> startApp(server, process)
                Pumpkin.isPumpkin(server.software) -> startPumpkin(server, process)
                else -> startJava(id, server, process)
            }
        } catch (e: Exception) {
            _errors.update { it + (id to describeError(context, e)) }
        } finally {
            preparing -= id
            refreshActive(id)
        }
    }

    private suspend fun startApp(server: ServerEntity, process: ServerProcess) {
        val dir = server.directory(context)
        val pkg = Apps.runtimePackage(server)
        val runtime = packaged.ensure(pkg, Apps.extras(server.software), needs = Apps.needs(server.software))
        val script = Apps.script(server, dir)
        process.startCommand(listOf("/system/bin/sh", "-c", script), dir, Apps.environment(context, server, runtime, dir), server.serverArgs.ifBlank { script })
    }

    private suspend fun startPumpkin(server: ServerEntity, process: ServerProcess) {
        val dir = server.directory(context)
        addons.preparePumpkin(server, dir, publicPorts(server))
        connect(server, dir)
        val binary = pumpkinBuilds.binary(server.buildName).takeIf { it.isFile } ?: pumpkinBuilds.ensure(pumpkinBuilds.resolve(server.buildName))
        process.startNative(binary, dir, emptyList(), Pumpkin.DONE, loader = Pumpkin.LOADER)
    }

    private suspend fun startJava(id: Long, initial: ServerEntity, process: ServerProcess) {
        val dir = initial.directory(context)
        val server = if (initial.autoUpdate) serverInstaller.updateBuild(initial, dir, process) else initial
        val runtime = serverInstaller.runtimes.ensure(serverInstaller.runtimes.majorFor(server.requiredJava))
        withContext(Dispatchers.IO) { configureServer(server, dir) }
        val connected = connect(server, dir)
        val jar = ServerProcess.pickJar(dir) ?: if (ServerProcess.forgeArgsFile(dir) != null) "" else error(context.getString(R.string.error_no_jar))
        val jvm = JvmSettings(
            memoryMb = server.memoryMb,
            preset = runCatching { JvmFlagPreset.valueOf(server.jvmPreset) }.getOrDefault(JvmFlagPreset.Aikar),
            customJvmFlags = server.customJvmFlags,
            // Velocity takes its port on the command line (velocity.toml is created on first start)
            serverArgs = if (server.software.uppercase().startsWith("VELOCITY") && "--port" !in server.serverArgs) {
                "${server.serverArgs} --port ${server.port}".trim()
            } else server.serverArgs,
        )
        val addonArgs = addons.prepare(server, dir, publicPorts(server))
        addons.takeNotes(id).forEach(process::note)
        val appendNogui = !server.proxy && !dev.xcrafttm.hostlet.mcjars.Software.isLimbo(server.software)
        process.start(ServerLaunch(runtime, dir, jar, jvm, network.jvmArgs(runtime) + compat.jvmArgs(dir) + addonArgs, appendNogui = appendNogui))
        scope.launch { runCatching { addons.finishMap(server, dir) { command -> send(id, command) } } }
        if (Connector.isProxy(server)) {
            // A proxy brings its servers along.
            dao.all().filter { it.proxyId == id }.forEach { requestStart(it.id) }
            // velocity.toml only exists after the first start: apply the servers and restart once.
            if (!connected) scope.launch {
                val up = withTimeoutOrNull(180_000) { process.state.first { it == ServerState.Running || it == ServerState.Crashed || it == ServerState.Stopped } }
                if (up == ServerState.Running) restart(id)
            }
        }
    }

    /**
     * The server's extra ports at the gateway. They are needed before the server starts (it tells
     * players where to send voice and Bedrock traffic), so this waits a moment for the tunnel,
     * which the service opens as soon as the server counts as active.
     */
    private suspend fun publicPorts(server: ServerEntity): Map<String, Int> {
        val name = server.gatewayName ?: return emptyMap()
        val wanted = addons.forwards(server).keys
        if (wanted.isEmpty()) return emptyMap()
        return withTimeoutOrNull(12_000) {
            gateway.tunnels.first { t -> t[name]?.forwards?.keys?.containsAll(wanted) == true }[name]?.forwards
        } ?: gateway.tunnels.value[name]?.forwards.orEmpty()
    }

    suspend fun stop(id: Long) {
        // Stopping a sleeping server only gives up its address.
        if (endSleep(id)) return refreshActive(id)
        stopProcess(id)
    }

    private suspend fun stopProcess(id: Long) {
        val server = dao.get(id)
        process(id).stop(server?.stopCommand?.ifBlank { null } ?: ServerProcess.DEFAULT_STOP)
    }

    suspend fun restart(id: Long) {
        stopProcess(id)
        start(id)
    }

    suspend fun send(id: Long, command: String) {
        if (isRunning(id)) return process(id).send(command)
        // A stopped app's console is a command line: npm, pip, node, python with the app's environment.
        val server = dao.get(id) ?: return
        if (Apps.isApp(server.software) && server.installState == InstallState.Ready && command.trim() != ServerProcess.CTRL_C) runOnce(server, command.trim())
    }

    /** Runs one command in an app's folder, with its runtime and environment, and shows it in the console. */
    private suspend fun runOnce(server: ServerEntity, command: String) {
        val dir = server.directory(context)
        val process = process(server.id)
        runCatching {
            val runtime = packaged.ensure(Apps.runtimePackage(server), Apps.extras(server.software), needs = Apps.needs(server.software))
            process.startCommand(listOf("/system/bin/sh", "-c", command), dir, Apps.environment(context, server, runtime, dir), "$ $command", oneOff = true)
        }.onFailure { process.note("could not run: ${it.message ?: it}") }
    }

    /** Stops the server and deletes it with all its files. */
    suspend fun delete(id: Long) {
        val server = dao.get(id) ?: return
        endSleep(id)
        if (isRunning(id)) stop(id)
        schedules.deleteFor(id)
        statDao.deleteFor(id)
        withContext(Dispatchers.IO) {
            server.directory(context).deleteRecursively()
            File(context.filesDir, "backups/$id").deleteRecursively()
        }
        dao.delete(id)
        dao.clearProxy(id)
        synchronized(this) { processes.remove(id) }
    }

    // Fire-and-forget variants for the UI: they keep running when the screen goes away.
    fun requestStart(id: Long) = scope.launch { start(id) }
    fun requestStop(id: Long) = scope.launch { stop(id) }
    fun requestRestart(id: Long) = scope.launch { restart(id) }
    fun requestSend(id: Long, command: String) = scope.launch { send(id, command) }
    fun requestDelete(id: Long) = scope.launch { delete(id) }
    fun requestSleep(id: Long) = scope.launch { sleep(id) }
    fun requestStopAll() = scope.launch { active.value.map { id -> scope.launch { stop(id) } }.forEach { it.join() } }

    /** A port no other server uses, starting at [preferred]. */
    suspend fun freePort(preferred: Int): Int {
        val used = dao.all().map { it.port }.toSet()
        var port = preferred
        while (port in used) port++
        return port
    }

    companion object {
        /** Notification channel for crashes and low storage. */
        const val PROBLEMS = "problems"
        private const val MAX_RESTARTS = 3
        private const val CRASH_WINDOW_MS = 10 * 60_000L
    }
}
