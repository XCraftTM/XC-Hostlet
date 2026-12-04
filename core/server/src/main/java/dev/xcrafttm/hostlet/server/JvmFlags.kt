package dev.xcrafttm.hostlet.server

/** Ready-made JVM flag sets a host can pick per server, plus their own custom flags. */
enum class JvmFlagPreset(val label: String, val description: String) {
    None("None", "Only memory settings."),
    Aikar("Aikar's flags", "Tuned G1 garbage collector for Minecraft servers (mcflags.emc.gs)."),
    Velocity("Velocity flags", "Recommended flags for the Velocity proxy."),
    ;

    /**
     * Flags of this preset. `-XX:+AlwaysPreTouch` from the originals is left out: it commits the
     * whole heap at start, which on a phone takes RAM other apps need and gets the app killed.
     */
    fun flags(memoryMb: Int): List<String> = when (this) {
        None -> emptyList()
        Aikar -> {
            // Aikar's values for heaps above 12 GB differ; phones stay far below that.
            listOf(
                "-XX:+UseG1GC", "-XX:+ParallelRefProcEnabled", "-XX:MaxGCPauseMillis=200",
                "-XX:+UnlockExperimentalVMOptions", "-XX:+DisableExplicitGC",
                "-XX:G1NewSizePercent=30", "-XX:G1MaxNewSizePercent=40",
                "-XX:G1HeapRegionSize=${if (memoryMb < 4096) 4 else 8}M", "-XX:G1ReservePercent=20",
                "-XX:G1HeapWastePercent=5", "-XX:G1MixedGCCountTarget=4",
                "-XX:InitiatingHeapOccupancyPercent=15", "-XX:G1MixedGCLiveThresholdPercent=90",
                "-XX:G1RSetUpdatingPauseTimePercent=5", "-XX:SurvivorRatio=32",
                "-XX:+PerfDisableSharedMem", "-XX:MaxTenuringThreshold=1",
                "-Dusing.aikars.flags=https://mcflags.emc.gs", "-Daikars.new.flags=true",
            )
        }
        Velocity -> listOf(
            "-XX:+UseG1GC", "-XX:G1HeapRegionSize=4M", "-XX:+UnlockExperimentalVMOptions",
            "-XX:+ParallelRefProcEnabled", "-XX:MaxInlineLevel=15",
        )
    }

    companion object {
        /** Sensible default for a software type from mcjars (proxies get the Velocity flags). */
        fun defaultFor(software: String): JvmFlagPreset = when (software.uppercase()) {
            "VELOCITY", "BUNGEECORD", "WATERFALL" -> Velocity
            else -> Aikar
        }
    }
}

/** JVM and server arguments of one server, as the host configured them. */
data class JvmSettings(
    val memoryMb: Int,
    val preset: JvmFlagPreset = JvmFlagPreset.Aikar,
    /** Extra JVM flags, e.g. `-XX:+UseZGC -Dfoo=bar` (quotes group words). */
    val customJvmFlags: String = "",
    /** Arguments after the jar, e.g. `--port 25566`. `nogui` is always added for servers. */
    val serverArgs: String = "",
)

object JvmArgs {
    /**
     * Flags every server gets: a plain console without terminal control (servers read commands
     * from a pipe, not a terminal) and the Android runtimes accepted by Paper.
     */
    val base = listOf(
        "-Dterminal.jline=false", "-Dterminal.ansi=true", "-Djline.terminal=jline.UnsupportedTerminal",
        // The Android runtimes are "-internal" builds; Paper refuses those without this flag.
        "-DPaper.IgnoreJavaVersion=true",
    )

    /** Flags the host may not set themselves because the app manages them. */
    private val managed = listOf("-Xmx", "-Xms", "-jar", "-cp", "-classpath", "--class-path", "-Djava.io.tmpdir=", "-Djavax.net.ssl.trustStore")

    fun validateCustom(flags: List<String>): String? =
        flags.firstOrNull { f -> managed.any { f == it || f.startsWith(it) } }
            ?.let { "$it is managed by XC Hostlet" }
            ?: flags.firstOrNull { !it.startsWith("-") }?.let { "\"$it\" is not a JVM flag" }

    /** Splits a command line into words; single or double quotes group words. */
    fun split(line: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var quote: Char? = null
        var inWord = false
        for (c in line) {
            when {
                quote != null && c == quote -> quote = null
                quote != null -> cur.append(c)
                c == '"' || c == '\'' -> { quote = c; inWord = true }
                c.isWhitespace() -> if (inWord) { out += cur.toString(); cur.clear(); inWord = false }
                else -> { cur.append(c); inWord = true }
            }
        }
        if (inWord) out += cur.toString()
        return out
    }

    /** JVM arguments before `-jar` (without the ones the launcher adds). */
    fun jvm(settings: JvmSettings): List<String> = buildList {
        add("-Xms${minOf(512, settings.memoryMb)}M")
        add("-Xmx${settings.memoryMb}M")
        addAll(base)
        addAll(settings.preset.flags(settings.memoryMb))
        addAll(split(settings.customJvmFlags))
    }
}
