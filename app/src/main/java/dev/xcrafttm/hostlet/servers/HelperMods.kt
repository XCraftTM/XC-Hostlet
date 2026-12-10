package dev.xcrafttm.hostlet.servers

/**
 * Selects the matching bundled CalagopusMcManager helper mod jar for Fabric/Quilt, NeoForge,
 * and Forge servers so modded servers get live player telemetry, gamemode sync, and actions
 * over the same `.mcmanager.sock` Unix socket bridge as Bukkit/Paper servers.
 */
object HelperMods {
    data class Entry(
        val platform: String,
        val minecraft: String,
        val min: String,
        val max: String,
    ) {
        val assetPath: String get() = "helper/mods/$platform-$minecraft.jar"
    }

    /** Bundled helper mod jars (from Calagopus Minecraft Server Manager). */
    val ENTRIES: List<Entry> = listOf(
        // Fabric / Quilt
        Entry("fabric", "1.16.5", "1.16.2", "1.16.5"),
        Entry("fabric", "1.17.1", "1.17", "1.17.1"),
        Entry("fabric", "1.18.2", "1.18.2", "1.18.2"),
        Entry("fabric", "1.19.2", "1.19.1", "1.19.2"),
        Entry("fabric", "1.19.4", "1.19.4", "1.19.4"),
        Entry("fabric", "1.20.1", "1.20", "1.20.1"),
        Entry("fabric", "1.20.2", "1.20.2", "1.20.2"),
        Entry("fabric", "1.20.4", "1.20.3", "1.20.4"),
        Entry("fabric", "1.20.6", "1.20.5", "1.20.6"),
        Entry("fabric", "1.21.1", "1.21", "1.21.1"),
        Entry("fabric", "1.21.3", "1.21.2", "1.21.3"),
        Entry("fabric", "1.21.4", "1.21.4", "1.21.4"),
        Entry("fabric", "1.21.5", "1.21.5", "1.21.5"),
        Entry("fabric", "1.21.8", "1.21.6", "1.21.8"),
        Entry("fabric", "1.21.10", "1.21.9", "1.21.10"),
        Entry("fabric", "1.21.11", "1.21.11", "1.21.11"),
        Entry("fabric", "26.1.2", "26.1", "26.1.99"),
        Entry("fabric", "26.2", "26.2", "26.2.99"),
        Entry("fabric", "26.3", "26.3", "26.3.99"),
        // NeoForge
        Entry("neoforge", "1.20.2", "1.20.2", "1.20.2"),
        Entry("neoforge", "1.20.4", "1.20.3", "1.20.4"),
        Entry("neoforge", "1.20.6", "1.20.5", "1.20.6"),
        Entry("neoforge", "1.21.1", "1.21", "1.21.1"),
        Entry("neoforge", "1.21.3", "1.21.2", "1.21.3"),
        Entry("neoforge", "1.21.4", "1.21.4", "1.21.4"),
        Entry("neoforge", "1.21.5", "1.21.5", "1.21.5"),
        Entry("neoforge", "1.21.8", "1.21.6", "1.21.8"),
        Entry("neoforge", "1.21.10", "1.21.9", "1.21.10"),
        Entry("neoforge", "1.21.11", "1.21.11", "1.21.11"),
        Entry("neoforge", "26.1.2", "26.1", "26.1.99"),
        Entry("neoforge", "26.2", "26.2", "26.2.99"),
        Entry("neoforge", "26.3", "26.3", "26.3.99"),
        // Forge
        Entry("forge", "1.16.5", "1.16.5", "1.16.5"),
        Entry("forge", "1.18.2", "1.18.2", "1.18.2"),
        Entry("forge", "1.19.2", "1.19.2", "1.19.2"),
        Entry("forge", "1.20.1", "1.20.1", "1.20.1"),
        Entry("forge", "1.20.2", "1.20.2", "1.20.2"),
        Entry("forge", "1.20.4", "1.20.4", "1.20.4"),
        Entry("forge", "1.20.6", "1.20.6", "1.20.6"),
        Entry("forge", "1.21", "1.21", "1.21"),
        Entry("forge", "1.21.1", "1.21.1", "1.21.1"),
        Entry("forge", "1.21.3", "1.21.3", "1.21.3"),
        Entry("forge", "1.21.4", "1.21.4", "1.21.4"),
        Entry("forge", "1.21.5", "1.21.5", "1.21.5"),
        Entry("forge", "1.21.6", "1.21.6", "1.21.6"),
        Entry("forge", "1.21.7", "1.21.7", "1.21.7"),
        Entry("forge", "1.21.8", "1.21.8", "1.21.8"),
        Entry("forge", "1.21.9", "1.21.9", "1.21.9"),
        Entry("forge", "1.21.10", "1.21.10", "1.21.10"),
        Entry("forge", "1.21.11", "1.21.11", "1.21.11"),
        Entry("forge", "26.1.2", "26.1.2", "26.1.2"),
        Entry("forge", "26.2", "26.2", "26.2.99"),
        Entry("forge", "26.3", "26.3", "26.3.99"),
    )

    /** Returns the helper mod entry for [platform] and Minecraft [version], or null when unsupported. */
    fun find(platform: Platform, version: String): Entry? {
        val key = when (platform) {
            Platform.Fabric -> "fabric"
            Platform.NeoForge -> "neoforge"
            Platform.Forge -> "forge"
            else -> return null
        }
        val parsed = parseVersion(version) ?: return null
        return ENTRIES.firstOrNull { entry ->
            if (entry.platform != key) return@firstOrNull false
            val lo = parseVersion(entry.min) ?: return@firstOrNull false
            val hi = parseVersion(entry.max) ?: return@firstOrNull false
            compareVersion(parsed, lo) >= 0 && compareVersion(parsed, hi) <= 0
        }
    }

    /** Parses numeric prefix of a Minecraft version (e.g. `"1.21.4"` -> `[1, 21, 4]`, `"26.2-rc1"` -> `[26, 2, 0]`). */
    internal fun parseVersion(raw: String): IntArray? {
        val clean = raw.trim().substringBefore('-').substringBefore('+').substringBefore(' ')
        if (clean.isEmpty()) return null
        val parts = clean.split('.')
        if (parts.isEmpty() || parts.size > 4) return null
        val nums = IntArray(3)
        for (i in 0 until minOf(parts.size, 3)) {
            nums[i] = parts[i].toIntOrNull() ?: return null
        }
        return nums
    }

    internal fun compareVersion(a: IntArray, b: IntArray): Int {
        for (i in 0 until 3) {
            if (a[i] != b[i]) return a[i].compareTo(b[i])
        }
        return 0
    }
}
