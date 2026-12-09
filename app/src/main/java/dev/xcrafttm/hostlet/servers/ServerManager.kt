package dev.xcrafttm.hostlet.servers

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.xcrafttm.hostlet.R
import dev.xcrafttm.hostlet.data.InstallState
import dev.xcrafttm.hostlet.data.ServerDao
import dev.xcrafttm.hostlet.data.ServerEntity
import dev.xcrafttm.hostlet.di.AppScope
import dev.xcrafttm.hostlet.mcjars.BuildInstaller
import dev.xcrafttm.hostlet.mcjars.McJarsClient
import dev.xcrafttm.hostlet.runtime.JavaLauncher
import dev.xcrafttm.hostlet.runtime.JavaRuntimes
import dev.xcrafttm.hostlet.runtime.NetworkSetup
import dev.xcrafttm.hostlet.server.JvmFlagPreset
import dev.xcrafttm.hostlet.server.JvmSettings
import dev.xcrafttm.hostlet.server.ServerLaunch
import dev.xcrafttm.hostlet.server.ServerProcess
import dev.xcrafttm.hostlet.server.ServerState
import dev.xcrafttm.hostlet.tunnel.Gateway
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** Progress of a server installation. */
data class InstallProgress(val phase: Phase, val message: String = "", val fraction: Float? = null) {
    enum class Phase { Java, Files, Configure }
}

/**
 * Owns every server's process, console and installation. Lives as long as the app process;
 * phase 3 binds it to a foreground service so servers keep running in the background.
 */
@Singleton
class ServerManager @Inject constructor(
    @ApplicationContext private val context: Context,
    @AppScope private val scope: CoroutineScope,
    private val dao: ServerDao,
    private val mcJars: McJarsClient,
    private val runtimes: JavaRuntimes,
    private val launcher: JavaLauncher,
    private val network: NetworkSetup,
    private val compat: dev.xcrafttm.hostlet.runtime.AndroidCompat,
    private val installer: BuildInstaller,
    val gateway: Gateway,
    val addons: Addons,
    private val schedules: dev.xcrafttm.hostlet.data.ScheduleDao,
    private val statDao: dev.xcrafttm.hostlet.data.StatDao,
    private val modpacks: dev.xcrafttm.hostlet.content.Modpacks,
    val pumpkinBuilds: PumpkinBuilds,
    val packaged: dev.xcrafttm.hostlet.runtime.PackagedRuntimes,
) {
    private val processes = HashMap<Long, ServerProcess>()

    private val _active = MutableStateFlow<List<Long>>(emptyList())
    /** Servers whose process is starting, running or stopping. */
    val active: StateFlow<List<Long>> = _active.asStateFlow()

    /** Crash times per server, for the auto-restart limit. */
    private val crashes = HashMap<Long, ArrayDeque<Long>>()

    private val _installs = MutableStateFlow<Map<Long, InstallProgress>>(emptyMap())
    val installs: StateFlow<Map<Long, InstallProgress>> = _installs.asStateFlow()

    private val _errors = MutableStateFlow<Map<Long, String>>(emptyMap())
    /** The last error per server when starting failed before the process ran. */
    val errors: StateFlow<Map<Long, String>> = _errors.asStateFlow()

    /** The process wrapper of [id] (created on first use, so its state can be observed). */
    @Synchronized
    fun process(id: Long): ServerProcess = processes.getOrPut(id) { ServerProcess(launcher, scope).also { watch(id, it) } }

    private val _sleeping = MutableStateFlow<Set<Long>>(emptySet())
    /** Servers that sleep: the process is stopped, a [WakeListener] holds the port. */
    val sleeping: StateFlow<Set<Long>> = _sleeping.asStateFlow()
    private val wakers = HashMap<Long, WakeListener>()

    /** Servers between "start requested" and the process running (runtime download, trust store). */
    private val preparing = java.util.concurrent.ConcurrentHashMap.newKeySet<Long>()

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
        if (names.isEmpty() || android.os.Build.VERSION.SDK_INT < 30) return@runCatching
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val exit = am.getHistoricalProcessExitReasons(context.packageName, 0, 1).firstOrNull() ?: return@runCatching
        val text = when (exit.reason) {
            android.app.ApplicationExitInfo.REASON_LOW_MEMORY -> R.string.exit_low_memory
            android.app.ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> R.string.exit_battery
            android.app.ApplicationExitInfo.REASON_USER_REQUESTED, android.app.ApplicationExitInfo.REASON_USER_STOPPED -> R.string.exit_user
            android.app.ApplicationExitInfo.REASON_CRASH, android.app.ApplicationExitInfo.REASON_CRASH_NATIVE, android.app.ApplicationExitInfo.REASON_ANR -> R.string.exit_crash
            android.app.ApplicationExitInfo.REASON_PACKAGE_UPDATED -> return@runCatching
            else -> R.string.exit_system
        }
        _lastExit.value = text to names
    }

    /**
     * Kills server processes left over from an earlier app process (the app was killed while
     * servers ran): nobody reads their console any more and they still hold their ports.
     */
    private fun killOrphans() = runCatching {
        val me = android.os.Process.myPid()
        File("/proc").listFiles { f -> f.name.all(Char::isDigit) }?.forEach { dir ->
            val pid = dir.name.toIntOrNull() ?: return@forEach
            if (pid == me) return@forEach
            val cmd = runCatching { File(dir, "cmdline").readText() }.getOrNull() ?: return@forEach
            if ("libhostletlaunch.so" in cmd) android.os.Process.killProcess(pid)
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

    /** An error in words a player-turned-host understands, where the cause is a common one. */
    private fun describe(e: Throwable): String = when {
        e is java.net.UnknownHostException -> context.getString(R.string.error_offline, e.message ?: "the server")
        e is java.net.ConnectException || e is java.nio.channels.UnresolvedAddressException -> context.getString(R.string.error_offline, e.message ?: "the server")
        e is java.net.SocketTimeoutException -> context.getString(R.string.error_timeout)
        e.message?.contains("ENOSPC") == true || e.message?.contains("No space left") == true -> context.getString(R.string.error_storage)
        else -> e.message ?: e.toString()
    }

    /** Tells about a crash when the app is not in front: what happened, and the reason when it is a known one. */
    private fun notifyCrash(server: ServerEntity, restarting: Boolean) { runCatching {
        val reason = Diagnosis.find(process(server.id).console.value)?.let { context.getString(it.text, it.detail) }
        val text = context.getString(if (restarting) R.string.notify_crashed else R.string.notify_crashed_stopped) + (reason?.let { " $it" } ?: "")
        val nm = context.getSystemService(android.app.NotificationManager::class.java)
        nm.createNotificationChannel(android.app.NotificationChannel(PROBLEMS, context.getString(R.string.channel_problems), android.app.NotificationManager.IMPORTANCE_DEFAULT))
        val open = android.app.PendingIntent.getActivity(
            context, 0, android.content.Intent(context, dev.xcrafttm.hostlet.MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP),
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT,
        )
        nm.notify(
            "crash/${server.id}".hashCode(),
            androidx.core.app.NotificationCompat.Builder(context, PROBLEMS).setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(server.name).setContentText(text).setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(open).setAutoCancel(true).build(),
        )
    } }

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
            modpack.copyTo(File(server.copy(id = id).directory(context), PENDING_PACK).apply { parentFile?.mkdirs() }, overwrite = true)
        }
        install(id)
        return id
    }

    /** (Re)installs the server's build into its folder; worlds and configs stay. */
    fun install(id: Long) = scope.launch {
        val server = dao.get(id) ?: return@launch
        dao.setInstallState(id, InstallState.Installing, null)
        try {
            if (Pumpkin.isPumpkin(server.software)) {
                // Pumpkin is one program file; the server's folder fills itself on the first start.
                check(Pumpkin.available(context)) { context.getString(R.string.error_pumpkin_device) }
                progress(id, InstallProgress(InstallProgress.Phase.Files, "Pumpkin"))
                val build = pumpkinBuilds.resolve(server.buildName)
                pumpkinBuilds.ensure(build, fresh = true) { done, total ->
                    progress(id, InstallProgress(InstallProgress.Phase.Files, "Pumpkin ${build.tag}", if (total > 0) done.toFloat() / total else null))
                }
                withContext(Dispatchers.IO) { server.directory(context).mkdirs() }
                dao.get(id)?.let { dao.update(it.copy(buildName = build.tag, version = build.minecraft ?: it.version)) }
                dao.setInstallState(id, InstallState.Ready, null)
                _installs.update { it - id }
                runCatching { pumpkinBuilds.prune(dao.all().filter { Pumpkin.isPumpkin(it.software) }.map { it.buildName }.toSet() + build.tag) }
                return@launch
            }
            if (Apps.isApp(server.software)) {
                val pkg = Apps.runtimePackage(server)
                val runtime = packaged.ensure(pkg, Apps.extras(server.software), fresh = server.installState == InstallState.Ready, needs = Apps.needs(server.software)) { done, total ->
                    progress(id, InstallProgress(InstallProgress.Phase.Java, Apps.name(server.software), if (total > 0) done.toFloat() / total else null))
                }
                val dir = server.directory(context)
                withContext(Dispatchers.IO) {
                    dir.mkdirs()
                    val source = File(dir, Apps.PENDING_SOURCE)
                    if (source.isFile) {
                        progress(id, InstallProgress(InstallProgress.Phase.Files, source.name))
                        Apps.unpack(source, dir)
                        source.delete()
                    }
                }
                dao.get(id)?.let { s ->
                    // The version is the runtime's without the packaging suffix ("24.23.0-1").
                    dao.update(s.copy(version = runtime.version.substringAfter(':').substringBefore('-'), serverArgs = s.serverArgs.ifBlank { Apps.presets(s.software, dir).first().command }))
                }
                dao.setInstallState(id, InstallState.Ready, null)
                _installs.update { it - id }
                return@launch
            }
            progress(id, InstallProgress(InstallProgress.Phase.Files, "mcjars.app"))
            val build = mcJars.builds(server.software, server.version).firstOrNull { it.uuid == server.buildUuid }
                ?: throw IOException(context.getString(R.string.error_build_missing, server.buildName, server.software, server.version))

            val major = runtimes.majorFor(server.requiredJava)
            runtimes.ensure(major) { done, total ->
                progress(id, InstallProgress(InstallProgress.Phase.Java, "Java $major", if (total > 0) done.toFloat() / total else null))
            }

            val dir = server.directory(context)
            installer.install(build, dir, object : BuildInstaller.Progress {
                override fun onStep(message: String) =
                    _installs.update { it + (id to (it[id] ?: InstallProgress(InstallProgress.Phase.Files)).copy(phase = InstallProgress.Phase.Files, message = message)) }
                override fun onSteps(done: Int, total: Int) =
                    _installs.update { it + (id to (it[id] ?: InstallProgress(InstallProgress.Phase.Files)).copy(phase = InstallProgress.Phase.Files, fraction = if (total > 0) done.toFloat() / total else null)) }
            })

            val pack = File(dir, PENDING_PACK)
            if (pack.isFile) {
                modpacks.apply(pack, dir) { done, total, name ->
                    progress(id, InstallProgress(InstallProgress.Phase.Files, name, if (total > 0) done.toFloat() / total else null))
                }
                pack.delete()
            }

            progress(id, InstallProgress(InstallProgress.Phase.Configure))
            withContext(Dispatchers.IO) { configure(server, dir) }
            dao.setInstallState(id, InstallState.Ready, null)
        } catch (e: Exception) {
            dao.setInstallState(id, InstallState.Failed, describe(e))
        } finally {
            _installs.update { it - id }
        }
    }

    /** Writes what the app manages: EULA consent, port and MOTD. */
    private fun configure(server: ServerEntity, dir: File) {
        if (server.eulaAccepted) File(dir, "eula.txt").writeText("# Accepted in XC Hostlet (https://aka.ms/MinecraftEULA)\neula=true\n")
        if (!server.proxy) {
            val file = File(dir, "server.properties")
            // The port is managed by the app; the MOTD only starts as the server's name.
            val values = mutableMapOf("server-port" to server.port.toString())
            if (ServerProperties.read(file)["motd"] == null) values["motd"] = server.name
            ServerProperties.update(file, values)
            return
        }
        ProxyConfig.setPort(dir, server.software, server.port)
    }

    /** Applies the server connector: a proxy gets its backends, a backend its proxy's secret. */
    private suspend fun connect(server: ServerEntity, dir: File): Boolean {
        val all = dao.all()
        return withContext(Dispatchers.IO) {
            if (Connector.isProxy(server)) {
                val backends = all.filter { it.proxyId == server.id }
                if (backends.isEmpty()) true else Connector.applyProxy(dir, backends)
            } else {
                all.firstOrNull { it.id == server.proxyId }?.let { proxy -> Connector.applyBackend(dir, Connector.secret(proxy.directory(context))) }
                true
            }
        }
    }

    /** Puts a server behind a proxy (or makes it stand-alone again with null). */
    suspend fun setProxy(id: Long, proxyId: Long?) {
        val server = dao.get(id) ?: return
        dao.setProxy(id, proxyId)
        if (proxyId == null) withContext(Dispatchers.IO) { Connector.detachBackend(server.directory(context)) }
    }

    /**
     * The auto-updater: installs the newest build for the server's Minecraft version when there
     * is one (like a panel egg that fetches the latest build at every start). The Minecraft
     * version itself never changes this way. Without a connection, or when anything fails, the
     * server starts with what it has.
     */
    private suspend fun updateBuild(server: ServerEntity, dir: File, process: ServerProcess): ServerEntity {
        val builds = kotlinx.coroutines.withTimeoutOrNull(15_000) { runCatching { mcJars.builds(server.software, server.version) }.getOrNull() } ?: return server
        val newest = builds.firstOrNull { !it.experimental } ?: builds.firstOrNull() ?: return server
        if (newest.uuid == server.buildUuid) return server
        // Only forward: the list is newest first, so a build below the current one is older.
        val current = builds.indexOfFirst { it.uuid == server.buildUuid }
        if (current >= 0 && current < builds.indexOf(newest)) return server
        process.note("updating ${server.software.lowercase()} ${server.version}: build ${server.buildName} -> ${newest.name}")
        return runCatching {
            installer.install(newest, dir, object : BuildInstaller.Progress {
                override fun onStep(message: String) = Unit
                override fun onSteps(done: Int, total: Int) = Unit
            })
            val updated = (dao.get(server.id) ?: server).copy(buildName = newest.name, buildUuid = newest.uuid, requiredJava = newest.java ?: server.requiredJava)
            dao.update(updated)
            updated
        }.getOrElse { e ->
            process.note(context.getString(R.string.note_update_failed, describe(e), server.buildName))
            server
        }
    }

    /** Refuses to start when the running servers and this one would need more memory than the device can spare. */
    private suspend fun checkMemory(server: ServerEntity) {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val info = android.app.ActivityManager.MemoryInfo().also(am::getMemoryInfo)
        val budget = (info.totalMem / (1024 * 1024)).toInt() - 1536
        var running = 0
        for (id in active.value) if (id != server.id) running += dao.get(id)?.memoryMb ?: 0
        check(running + server.memoryMb <= budget.coerceAtLeast(768)) {
            fun mb(v: Int) = dev.xcrafttm.hostlet.ui.common.formatMb(v)
            context.getString(R.string.error_memory, mb(running), mb(server.memoryMb), mb(budget.coerceAtLeast(768)))
        }
    }

    suspend fun start(id: Long) {
        val server = dao.get(id) ?: return
        val process = process(id)
        if (isRunning(id)) return
        endSleep(id)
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
            if (Apps.isApp(server.software)) {
                val dir = server.directory(context)
                val pkg = Apps.runtimePackage(server)
                val runtime = packaged.ensure(pkg, Apps.extras(server.software), needs = Apps.needs(server.software))
                val script = Apps.script(server, dir)
                process.startCommand(listOf("/system/bin/sh", "-c", script), dir, Apps.environment(context, server, runtime, dir), server.serverArgs.ifBlank { script })
                return
            }
            if (Pumpkin.isPumpkin(server.software)) {
                val dir = server.directory(context)
                addons.preparePumpkin(server, dir, publicPorts(server))
                val binary = pumpkinBuilds.binary(server.buildName).takeIf { it.isFile } ?: pumpkinBuilds.ensure(pumpkinBuilds.resolve(server.buildName))
                process.startNative(binary, dir, emptyList(), Pumpkin.DONE, loader = Pumpkin.LOADER)
                return
            }
            val dir = server.directory(context)
            val server = if (server.autoUpdate) updateBuild(server, dir, process) else server
            val runtime = runtimes.ensure(runtimes.majorFor(server.requiredJava))
            withContext(Dispatchers.IO) { configure(server, dir) }
            val connected = connect(server, dir)
            val jar = ServerProcess.pickJar(dir) ?: error(context.getString(R.string.error_no_jar))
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
            process.start(ServerLaunch(runtime, dir, jar, jvm, network.jvmArgs(runtime) + compat.jvmArgs(dir) + addonArgs))
            scope.launch { runCatching { addons.finishMap(server, dir) { command -> send(id, command) } } }
            if (Connector.isProxy(server)) {
                // A proxy brings its servers along.
                dao.all().filter { it.proxyId == id }.forEach { requestStart(it.id) }
                // velocity.toml only exists after the first start: apply the servers and restart once.
                if (!connected) scope.launch {
                    val up = kotlinx.coroutines.withTimeoutOrNull(180_000) { process.state.first { it == ServerState.Running || it == ServerState.Crashed || it == ServerState.Stopped } }
                    if (up == ServerState.Running) restart(id)
                }
            }
        } catch (e: Exception) {
            _errors.update { it + (id to describe(e)) }
        } finally {
            preparing -= id
            refreshActive(id)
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
        return kotlinx.coroutines.withTimeoutOrNull(12_000) {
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

    private fun progress(id: Long, p: InstallProgress) = _installs.update { it + (id to p) }

    companion object {
        /** Notification channel for crashes and low storage. */
        const val PROBLEMS = "problems"
        private const val MAX_RESTARTS = 3
        private const val CRASH_WINDOW_MS = 10 * 60_000L
        /** A modpack that still has to be put into a freshly created server. */
        private const val PENDING_PACK = ".hostlet/pack.mrpack"
    }
}

/** Sets the listening port of proxies in their config files. */
object ProxyConfig {
    fun setPort(dir: File, software: String, port: Int) {
        when (software.uppercase()) {
            "BUNGEECORD", "WATERFALL" -> {
                val file = File(dir, "config.yml")
                if (file.isFile) {
                    file.writeText(
                        file.readText()
                            .replace(Regex("(host:\\s*)([\\d.]+|\\[[^]]*]):\\d+"), "$1$2:$port")
                            .replace(Regex("(query_port:\\s*)\\d+"), "$1$port"),
                    )
                } else {
                    // BungeeCord fills in every missing key with its defaults on first start.
                    file.writeText("listeners:\n- host: 0.0.0.0:$port\n  query_port: $port\n")
                }
            }
            else -> {
                val file = File(dir, "velocity.toml")
                if (file.isFile) file.writeText(file.readText().replace(Regex("(?m)^bind\\s*=.*$"), "bind = \"0.0.0.0:$port\""))
            }
        }
    }
}

/** Reads and updates server.properties files, keeping their comments and order. */
object ServerProperties {
    /** Key/value pairs in file order (values unescaped). */
    fun read(file: File): LinkedHashMap<String, String> {
        val map = LinkedHashMap<String, String>()
        if (!file.isFile) return map
        for (line in file.readLines()) {
            val t = line.trimStart()
            if (t.isEmpty() || t.startsWith("#") || t.startsWith("!")) continue
            val i = t.indexOfFirst { it == '=' || it == ':' }
            if (i < 0) { map[t.trim()] = ""; continue }
            map[t.substring(0, i).trim()] = unescape(t.substring(i + 1).trimStart())
        }
        return map
    }

    private fun unescape(v: String) = buildString {
        var i = 0
        while (i < v.length) {
            val c = v[i]
            if (c == '\\' && i + 1 < v.length) {
                val n = v[i + 1]
                when (n) {
                    'u' -> if (i + 5 < v.length) { v.substring(i + 2, i + 6).toIntOrNull(16)?.let { append(it.toChar()) }; i += 6; continue }
                    'n' -> append('\n')
                    't' -> append('\t')
                    else -> append(n)
                }
                i += 2
            } else { append(c); i++ }
        }
    }

    fun update(file: File, values: Map<String, String>) {
        val lines = if (file.isFile) file.readLines().toMutableList() else mutableListOf("#Minecraft server properties")
        val remaining = values.toMutableMap()
        for (i in lines.indices) {
            val line = lines[i]
            if (line.startsWith("#") || '=' !in line) continue
            val key = line.substringBefore('=').trim()
            remaining.remove(key)?.let { lines[i] = "$key=${escape(it)}" }
        }
        remaining.forEach { (k, v) -> lines += "$k=${escape(v)}" }
        file.parentFile?.mkdirs()
        file.writeText(lines.joinToString("\n", postfix = "\n"))
    }

    /** Escapes like java.util.Properties (ISO-8859-1 file, \\uXXXX for the rest). */
    private fun escape(value: String) = buildString {
        for (c in value) when {
            c == '\\' -> append("\\\\")
            c == '\n' -> append("\\n")
            c.code in 0x20..0x7e -> append(c)
            else -> append("\\u%04x".format(c.code))
        }
    }
}
