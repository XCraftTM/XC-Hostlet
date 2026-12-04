package dev.xcrafttm.hostlet.server

import java.io.File

/** CPU and memory of a process, read from /proc. */
data class ProcessUsage(
    /** CPU use in percent of the whole device (all cores = 100). */
    val cpuPercent: Float,
    /** Resident memory in MB. */
    val memoryMb: Int,
)

/** Samples /proc/<pid> twice to compute CPU usage between calls. */
class ProcessStats {
    private var lastTicks = -1L
    private var lastTime = 0L
    private val clockTicks = 100L // USER_HZ on Android/Linux
    private val cores = Runtime.getRuntime().availableProcessors()

    fun sample(pid: Int): ProcessUsage? {
        val stat = runCatching { File("/proc/$pid/stat").readText() }.getOrNull() ?: return null
        // Fields after the command name (which may contain spaces) start after the last ')'.
        val fields = stat.substringAfterLast(')').trim().split(' ')
        val ticks = (fields.getOrNull(11)?.toLongOrNull() ?: 0) + (fields.getOrNull(12)?.toLongOrNull() ?: 0)
        val now = System.nanoTime()
        val cpu = if (lastTicks >= 0 && now > lastTime) {
            val seconds = (now - lastTime) / 1e9
            ((ticks - lastTicks).toDouble() / clockTicks / seconds / cores * 100).toFloat().coerceIn(0f, 100f)
        } else 0f
        lastTicks = ticks
        lastTime = now
        val rssKb = runCatching {
            File("/proc/$pid/status").readLines().firstOrNull { it.startsWith("VmRSS:") }
                ?.split(Regex("\\s+"))?.getOrNull(1)?.toLongOrNull()
        }.getOrNull() ?: 0
        return ProcessUsage(cpu, (rssKb / 1024).toInt())
    }
}
