package dev.xcrafttm.hostlet.servers

import java.io.File

/**
 * Curated Minecraft gamerules that matter most to casual/friends servers, read from and written
 * to `<world>/level.dat` (`Data.GameRules`) while stopped, or applied live via `/gamerule`.
 */
data class GameruleState(
    val keepInventory: Boolean = false,
    val mobGriefing: Boolean = true,
    val playersSleepingPercentage: Int = 100,
    val doDaylightCycle: Boolean = true,
    val doWeatherCycle: Boolean = true,
    val doFireTick: Boolean = true,
    val doImmediateRespawn: Boolean = false,
    /** False until a world `level.dat` exists on disk. */
    val available: Boolean = false,
)

object Gamerules {
    fun levelDat(serverDir: File): File {
        val levelName = ServerProperties.read(File(serverDir, "server.properties"))["level-name"]?.takeIf { it.isNotBlank() } ?: "world"
        return File(serverDir, "$levelName/level.dat")
    }

    fun read(serverDir: File): GameruleState {
        val file = levelDat(serverDir)
        if (!file.isFile) return GameruleState(available = false)
        val root = Nbt.read(file) ?: return GameruleState(available = false)
        val data = root["Data"] as? Map<*, *> ?: return GameruleState(available = false)
        val rules = data["GameRules"] as? Map<*, *> ?: emptyMap<Any, Any>()
        fun bool(key: String, default: Boolean): Boolean = rules[key]?.toString()?.lowercase()?.let {
            when (it) {
                "true" -> true
                "false" -> false
                else -> null
            }
        } ?: default
        fun int(key: String, default: Int): Int = rules[key]?.toString()?.toIntOrNull() ?: default
        return GameruleState(
            keepInventory = bool("keepInventory", false),
            mobGriefing = bool("mobGriefing", true),
            playersSleepingPercentage = int("playersSleepingPercentage", 100),
            doDaylightCycle = bool("doDaylightCycle", true),
            doWeatherCycle = bool("doWeatherCycle", true),
            doFireTick = bool("doFireTick", true),
            doImmediateRespawn = bool("doImmediateRespawn", false),
            available = true,
        )
    }

    /** Writes [updates] into `<world>/level.dat` (`Data.GameRules`); returns true if written. */
    @Suppress("UNCHECKED_CAST")
    fun writeOffline(serverDir: File, updates: Map<String, String>): Boolean {
        val file = levelDat(serverDir)
        if (!file.isFile) return false
        val root = (Nbt.read(file) as? MutableMap<String, Any?>) ?: return false
        val data = (root["Data"] as? MutableMap<String, Any?>) ?: return false
        val rules = (data["GameRules"] as? MutableMap<String, Any?>) ?: LinkedHashMap<String, Any?>().also { data["GameRules"] = it }
        for ((k, v) in updates) rules[k] = v
        Nbt.write(file, root)
        return true
    }
}
