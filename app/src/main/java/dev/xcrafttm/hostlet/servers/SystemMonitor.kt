package dev.xcrafttm.hostlet.servers

import android.app.ActivityManager
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.xcrafttm.hostlet.data.ServerDao
import dev.xcrafttm.hostlet.server.CpuMonitor
import dev.xcrafttm.hostlet.server.ProcessStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import javax.inject.Inject
import javax.inject.Singleton

data class ServerStorage(val id: Long, val name: String, val filesBytes: Long, val backupBytes: Long, val clearableBytes: Long)
data class StorageUse(val servers: List<ServerStorage>, val freeBytes: Long, val totalBytes: Long) {
    val clearableBytes: Long get() = servers.sumOf { it.clearableBytes }
}

/** What one running server takes right now. */
data class ServerUse(val id: Long, val name: String, val cpuPercent: Float, val memoryMb: Int, val limitMb: Int)

data class SystemSnapshot(
    /** Load per core in percent; null when the device does not show it. */
    val cores: List<Float>?,
    val totalMb: Int,
    val availableMb: Int,
    val servers: List<ServerUse>,
) {
    val cpuPercent: Float? get() = cores?.takeIf { it.isNotEmpty() }?.average()?.toFloat()
    val usedMb: Int get() = totalMb - availableMb
    val serversMb: Int get() = servers.sumOf { it.memoryMb }.coerceAtMost(usedMb)
}

/** CPU and memory of the phone and of the running servers. */
@Singleton
class SystemMonitor @Inject constructor(
    @ApplicationContext private val context: Context,
    private val manager: ServerManager,
    private val dao: ServerDao,
) {
    private fun memory() = ActivityManager.MemoryInfo().also {
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(it)
    }

    val totalMb: Int get() = (memory().totalMem / MB).toInt()

    /** Memory Android can hand out right now without pushing other apps out. */
    val availableMb: Int get() = (memory().availMem / MB).toInt()

    /**
     * The most memory a server may be set to: what is free right now, in steps of 256 MB.
     * [keep] is the value a server already has, which stays selectable.
     */
    fun maxServerMemoryMb(keep: Int = 0): Int = maxOf(MIN_SERVER_MB, keep, availableMb / 256 * 256)

    // One sampler for the whole app: load is measured between two readings, so a sampler that
    // lives on has a real value at once whenever the overview opens (a new one starts at 0 %).
    private val cpu = CpuMonitor().also { it.sample() }
    private val stats = java.util.concurrent.ConcurrentHashMap<Long, ProcessStats>()
    @Volatile private var sampledAt = System.currentTimeMillis()

    /** The newest reading, shown until the next one arrives; null before the first. */
    @Volatile var last: SystemSnapshot? = null
        private set

    /** A fresh reading every two seconds while collected. */
    val snapshots: Flow<SystemSnapshot> = flow {
        while (true) {
            // Two readings right after each other say nothing: give the first one some room.
            (400 - (System.currentTimeMillis() - sampledAt)).takeIf { it > 0 }?.let { delay(it) }
            val active = manager.active.value
            stats.keys.retainAll(active.toSet())
            val servers = active.mapNotNull { id ->
                val pid = manager.process(id).pid ?: return@mapNotNull null
                val use = stats.getOrPut(id) { ProcessStats() }.sample(pid) ?: return@mapNotNull null
                val server = dao.get(id) ?: return@mapNotNull null
                ServerUse(id, server.name, use.cpuPercent, use.memoryMb, server.memoryMb)
            }
            val mem = memory()
            val snapshot = SystemSnapshot(synchronized(cpu) { cpu.sample() }, (mem.totalMem / MB).toInt(), (mem.availMem / MB).toInt(), servers)
            sampledAt = System.currentTimeMillis()
            last = snapshot
            emit(snapshot)
            delay(2000)
        }
    }.flowOn(Dispatchers.IO)

    /** What takes up space: every server's files and backups, and what can be cleared away. */
    suspend fun storage(): StorageUse = kotlinx.coroutines.withContext(Dispatchers.IO) {
        fun size(f: java.io.File): Long = if (!f.exists()) 0 else f.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        val servers = dao.all().map { s ->
            ServerStorage(s.id, s.name, size(s.directory(context)), size(java.io.File(context.filesDir, "backups/${s.id}")), junk(s.directory(context)).sumOf { it.length() })
        }
        val stat = android.os.StatFs(context.filesDir.path)
        StorageUse(servers, stat.availableBytes, stat.totalBytes)
    }

    /** Old compressed logs (older than a week), crash reports and leftovers of interrupted downloads. */
    private fun junk(dir: java.io.File): List<java.io.File> {
        val weekAgo = System.currentTimeMillis() - 7 * 24 * 60 * 60 * 1000L
        return buildList {
            java.io.File(dir, "logs").listFiles().orEmpty().filter { it.isFile && it.name.endsWith(".gz") && it.lastModified() < weekAgo }.let(::addAll)
            java.io.File(dir, "crash-reports").listFiles().orEmpty().filter { it.isFile }.let(::addAll)
            dir.walkTopDown().maxDepth(3).filter { it.isFile && (it.name.endsWith(".part") || it.name.endsWith(".upload")) }.let(::addAll)
        }
    }

    /** Deletes what [storage] counts as clearable; returns the bytes freed. */
    suspend fun cleanUp(): Long = kotlinx.coroutines.withContext(Dispatchers.IO) {
        var freed = 0L
        for (s in dao.all()) for (f in junk(s.directory(context))) { val n = f.length(); if (f.delete()) freed += n }
        // Temporary files of Java, unless a server is using them right now.
        if (manager.active.value.isEmpty()) java.io.File(context.cacheDir, "java-tmp").listFiles().orEmpty().forEach { f ->
            val n = f.walkTopDown().filter { it.isFile }.sumOf { it.length() }
            if (f.deleteRecursively()) freed += n
        }
        freed
    }

    companion object {
        private const val MB = 1024L * 1024
        const val MIN_SERVER_MB = 512
    }
}
