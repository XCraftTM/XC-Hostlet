package dev.xcrafttm.hostlet.servers

import android.content.Context
import java.io.File

/**
 * Pumpkin: a Minecraft server written in Rust. It is a program of its own, not a Java
 * application. Its official Android builds are downloaded per version (see [PumpkinBuilds]) and
 * started through the system's program loader.
 */
object Pumpkin {
    const val SOFTWARE = "PUMPKIN"
    /** What a new server is called until the newest release is known. */
    const val MINECRAFT = "26.3"
    /** Android's loader for 64-bit programs: it runs a program file that is not part of the app. */
    const val LOADER = "/system/bin/linker64"

    fun isPumpkin(software: String) = software.uppercase() == SOFTWARE

    /** Pumpkin publishes Android builds for 64-bit ARM only. */
    @Suppress("UNUSED_PARAMETER")
    fun available(context: Context) = "arm64-v8a" in android.os.Build.SUPPORTED_ABIS && File(LOADER).exists()

    /** Console line that tells the server is up. */
    val DONE = Regex("""(?i)started server|server is now running|done \(""")

    /**
     * Sets `key = value` lines in `pumpkin.toml`, section by section (`"networking.java"` to its
     * keys). Everything else in the file stays as it is; missing sections and keys are added, and
     * Pumpkin fills in the rest with its defaults.
     */
    fun configure(file: File, values: Map<String, Map<String, String>>) {
        val lines = if (file.isFile) file.readLines().toMutableList() else mutableListOf()
        for ((section, keys) in values) {
            var start = if (section.isEmpty()) 0 else lines.indexOfFirst { it.trim() == "[$section]" } + 1
            if (start == 0 && section.isNotEmpty()) {
                if (lines.isNotEmpty() && lines.last().isNotBlank()) lines += ""
                lines += "[$section]"
                start = lines.size
            }
            var end = (start until lines.size).firstOrNull { lines[it].trimStart().startsWith("[") } ?: lines.size
            for ((key, value) in keys) {
                val at = (start until end).firstOrNull { lines[it].substringBefore('=').trim() == key && '=' in lines[it] }
                if (at != null) lines[at] = "$key = $value" else { lines.add(start, "$key = $value"); end++ }
            }
        }
        file.parentFile?.mkdirs()
        file.writeText(lines.joinToString("\n") + "\n")
    }

    fun quote(text: String) = "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    /** The value of `key` in `section` of `pumpkin.toml`, without quotes; null when absent. */
    fun read(file: File, section: String, key: String): String? {
        if (!file.isFile) return null
        var current = ""
        for (line in file.readLines()) {
            val t = line.trim()
            if (t.startsWith("[")) { current = t.trim('[', ']'); continue }
            if (current == section && t.substringBefore('=').trim() == key && '=' in t) return t.substringAfter('=').trim().trim('"')
        }
        return null
    }

    /** A plugin Pumpkin did not load because nobody granted what it asks for. */
    data class PermissionRequest(val plugin: String, val permissions: List<Pair<String, String>>)

    private val REQUEST = Regex("""Plugin "(.+?)" \(.*?\) requests the following permissions:""")
    private val PERMISSION = Regex("""^\s+- ([A-Za-z0-9_.*-]+): ?(.*)$""")
    private val DENIED = Regex("""Permission denied for plugin "(.+?)"""")
    private val ANSI = Regex("\u001B\\[[;\\d]*m")

    /**
     * Plugins the server skipped in its current run because their permissions were not granted.
     * Pumpkin would ask on a terminal; the app shows the request instead and writes the answer
     * into `pumpkin.toml`.
     */
    fun permissionRequests(console: List<String>): List<PermissionRequest> {
        val start = console.indexOfLast { "Starting Pumpkin" in it }.coerceAtLeast(0)
        val requested = LinkedHashMap<String, MutableList<Pair<String, String>>>()
        val denied = HashSet<String>()
        var current: MutableList<Pair<String, String>>? = null
        for (raw in console.subList(start, console.size)) {
            val line = raw.replace(ANSI, "")
            REQUEST.find(line)?.let { current = requested.getOrPut(it.groupValues[1]) { mutableListOf() }.also { l -> l.clear() }; return@let }
            val p = PERMISSION.find(line)
            if (p != null && current != null) { current!!.add(p.groupValues[1] to p.groupValues[2]); continue }
            if (REQUEST.find(line) == null) current = null
            DENIED.find(line)?.let { denied += it.groupValues[1] }
        }
        return requested.filterKeys { it in denied }.map { PermissionRequest(it.key, it.value) }
    }

    /** Grants [permissions] to [plugin] for good. */
    fun allow(file: File, plugin: String, permissions: List<String>) {
        val key = if (Regex("^[A-Za-z0-9_-]+$").matches(plugin)) plugin else quote(plugin)
        configure(file, mapOf("plugins.overrides.$key" to mapOf("allowed_permissions" to permissions.joinToString(", ", "[", "]") { quote(it) })))
    }
}
