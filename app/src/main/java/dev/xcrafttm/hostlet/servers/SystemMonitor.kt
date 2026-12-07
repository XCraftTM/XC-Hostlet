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

    /** A fresh reading every two seconds while collected. */
    val snapshots: Flow<SystemSnapshot> = flow {
        val cpu = CpuMonitor()
        val stats = HashMap<Long, ProcessStats>()
        while (true) {
            val active = manager.active.value
            stats.keys.retainAll(active.toSet())
            val servers = active.mapNotNull { id ->
                val pid = manager.process(id).pid ?: return@mapNotNull null
                val use = stats.getOrPut(id) { ProcessStats() }.sample(pid) ?: return@mapNotNull null
                val server = dao.get(id) ?: return@mapNotNull null
                ServerUse(id, server.name, use.cpuPercent, use.memoryMb, server.memoryMb)
            }
            val mem = memory()
            emit(SystemSnapshot(cpu.sample(), (mem.totalMem / MB).toInt(), (mem.availMem / MB).toInt(), servers))
            delay(2000)
        }
    }.flowOn(Dispatchers.IO)

    companion object {
        private const val MB = 1024L * 1024
        const val MIN_SERVER_MB = 512
    }
}
