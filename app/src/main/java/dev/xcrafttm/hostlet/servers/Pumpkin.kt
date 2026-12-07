package dev.xcrafttm.hostlet.servers

import android.content.Context
import java.io.File

/**
 * Pumpkin: a Minecraft server written in Rust. It is a program of its own, not a Java
 * application, and Android only runs programs that come with the app, so its official Android
 * build is packaged as a native library (`libpumpkin.so`) and updated with the app.
 */
object Pumpkin {
    const val SOFTWARE = "PUMPKIN"
    /** The packaged release and the Minecraft version it serves. */
    const val RELEASE = "0.2.2"
    const val MINECRAFT = "26.3"

    fun isPumpkin(software: String) = software.uppercase() == SOFTWARE

    fun binary(context: Context) = File(context.applicationInfo.nativeLibraryDir, "libpumpkin.so")

    /** Whether this build of the app carries Pumpkin (it exists for arm64 only). */
    fun available(context: Context) = binary(context).isFile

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
}
