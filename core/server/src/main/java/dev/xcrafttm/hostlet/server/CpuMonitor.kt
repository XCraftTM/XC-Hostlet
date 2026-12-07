package dev.xcrafttm.hostlet.server

import java.io.File

/**
 * Load of every CPU core of the device.
 *
 * Android hides `/proc/stat` from apps, so the load is derived from how long each core sat in its
 * idle states (`cpuidle`), which the kernel still shows on most devices. That counter only moves
 * when a core leaves an idle state, so a core that slept through a whole interval looks the same
 * as one that never rested; the clock frequency tells them apart (a sleeping core sits at its
 * lowest). The numbers are therefore good estimates, not exact counters.
 */
class CpuMonitor {
    private val cores: List<File> = File("/sys/devices/system/cpu").listFiles { f -> f.isDirectory && CORE.matches(f.name) }
        .orEmpty().sortedBy { it.name.removePrefix("cpu").toInt() }
    private var lastIdle: LongArray? = null
    private var lastTime = 0L

    /** Load per core in percent since the previous call; null when the device does not show it. */
    fun sample(): List<Float>? {
        if (cores.isEmpty()) return null
        val idle = LongArray(cores.size)
        for ((i, core) in cores.withIndex()) {
            val states = File(core, "cpuidle").listFiles { f -> f.name.startsWith("state") }.orEmpty()
            if (states.isEmpty()) return null
            idle[i] = states.sumOf { read(File(it, "time")) ?: return null }
        }
        val now = System.nanoTime()
        val previous = lastIdle
        val micros = (now - lastTime) / 1000
        lastIdle = idle
        lastTime = now
        if (previous == null || micros <= 0) return List(cores.size) { 0f }
        return cores.mapIndexed { i, core ->
            val rested = idle[i] - previous[i]
            when {
                read(File(core, "online")) == 0L -> 0f
                rested <= 0 -> if (atLowestFrequency(core)) 0f else 100f
                else -> ((1 - rested.toDouble() / micros) * 100).toFloat().coerceIn(0f, 100f)
            }
        }
    }

    private fun atLowestFrequency(core: File): Boolean {
        val now = read(File(core, "cpufreq/scaling_cur_freq")) ?: return true
        val min = read(File(core, "cpufreq/cpuinfo_min_freq")) ?: return true
        return now <= min
    }

    private fun read(file: File): Long? = runCatching { file.readText().trim().toLong() }.getOrNull()

    private companion object {
        val CORE = Regex("cpu\\d+")
    }
}
