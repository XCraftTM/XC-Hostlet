package dev.xcrafttm.hostlet.servers

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.xcrafttm.hostlet.R
import dev.xcrafttm.hostlet.content.Modpacks
import dev.xcrafttm.hostlet.data.InstallState
import dev.xcrafttm.hostlet.data.ServerDao
import dev.xcrafttm.hostlet.data.ServerEntity
import dev.xcrafttm.hostlet.di.AppScope
import dev.xcrafttm.hostlet.mcjars.BuildInstaller
import dev.xcrafttm.hostlet.mcjars.McJarsClient
import dev.xcrafttm.hostlet.runtime.JavaRuntimes
import dev.xcrafttm.hostlet.runtime.PackagedRuntimes
import dev.xcrafttm.hostlet.server.ServerProcess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** Progress of a server installation. */
data class InstallProgress(val phase: Phase, val message: String = "", val fraction: Float? = null) {
    enum class Phase { Java, Files, Configure }
}

/**
 * Installs server software (mcjars, modpacks, Pumpkin, Node.js/Python apps), ensures their
 * runtimes and runs the pre-start build auto-updater.
 */
@Singleton
class ServerInstaller @Inject constructor(
    @ApplicationContext private val context: Context,
    @AppScope private val scope: CoroutineScope,
    private val dao: ServerDao,
    private val mcJars: McJarsClient,
    val runtimes: JavaRuntimes,
    private val installer: BuildInstaller,
    private val modpacks: Modpacks,
    val pumpkinBuilds: PumpkinBuilds,
    val packaged: PackagedRuntimes,
) {
    private val _installs = MutableStateFlow<Map<Long, InstallProgress>>(emptyMap())
    val installs: StateFlow<Map<Long, InstallProgress>> = _installs.asStateFlow()

    private fun progress(id: Long, p: InstallProgress) = _installs.update { it + (id to p) }

    /** (Re)installs the server's build into its folder; worlds and configs stay. */
    fun install(id: Long) = scope.launch {
        val server = dao.get(id) ?: return@launch
        dao.setInstallState(id, InstallState.Installing, null)
        try {
            if (Pumpkin.isPumpkin(server.software)) {
                installPumpkin(id, server)
                return@launch
            }
            if (Apps.isApp(server.software)) {
                installApp(id, server)
                return@launch
            }
            installJava(id, server)
        } catch (e: Exception) {
            dao.setInstallState(id, InstallState.Failed, describeError(context, e))
        } finally {
            _installs.update { it - id }
        }
    }

    private suspend fun installPumpkin(id: Long, server: ServerEntity) {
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
        runCatching { pumpkinBuilds.prune(dao.all().filter { Pumpkin.isPumpkin(it.software) }.map { it.buildName }.toSet() + build.tag) }
    }

    private suspend fun installApp(id: Long, server: ServerEntity) {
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
    }

    private suspend fun installJava(id: Long, server: ServerEntity) {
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
        withContext(Dispatchers.IO) { configureServer(server, dir) }
        dao.setInstallState(id, InstallState.Ready, null)
    }

    /**
     * The auto-updater: installs the newest build for the server's Minecraft version when there
     * is one (like a panel egg that fetches the latest build at every start). The Minecraft
     * version itself never changes this way. Without a connection, or when anything fails, the
     * server starts with what it has.
     */
    suspend fun updateBuild(server: ServerEntity, dir: File, process: ServerProcess): ServerEntity {
        val builds = withTimeoutOrNull(15_000) { runCatching { mcJars.builds(server.software, server.version) }.getOrNull() } ?: return server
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
            process.note(context.getString(R.string.note_update_failed, describeError(context, e), server.buildName))
            server
        }
    }

    companion object {
        /** A modpack that still has to be put into a freshly created server. */
        const val PENDING_PACK = ".hostlet/pack.mrpack"
    }
}
