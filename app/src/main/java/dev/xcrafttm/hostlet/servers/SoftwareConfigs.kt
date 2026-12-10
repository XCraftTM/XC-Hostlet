package dev.xcrafttm.hostlet.servers

import java.io.File

/**
 * Software-specific configuration toggles (Leaf, Purpur, Paper-family, Pumpkin) with
 * comment-preserving nested YAML and TOML patching.
 */
object SoftwareConfigs {
    enum class Format { Yaml, Toml }

    data class Option(
        val id: String,
        val file: String,
        val format: Format,
        /** Dotted YAML path (e.g. `"async.async-pathfinding.enabled"`) or TOML `"section::key"`. */
        val path: String,
        val defaultOn: Boolean,
        val onValue: String = "true",
        val offValue: String = "false",
    )

    private val PAPER_FAMILY = setOf(
        "PAPER", "LEAF", "PURPUR", "PUFFERFISH", "LEAVES", "DIVINEMC", "PLUTO", "ASPAPER", "FOLIA", "CANVAS",
    )

    /** Returns the software-specific tuning options relevant to [software]. */
    fun optionsFor(software: String): List<Option> = buildList {
        val sw = software.uppercase()
        if (sw == "LEAF") {
            add(Option("leaf_async_pathfinding", "config/leaf-global.yml", Format.Yaml, "async.async-pathfinding.enabled", defaultOn = false))
            add(Option("leaf_async_mob_spawning", "config/leaf-global.yml", Format.Yaml, "async.async-mob-spawning.enabled", defaultOn = false))
            add(Option("leaf_async_playerdata", "config/leaf-global.yml", Format.Yaml, "async.async-playerdata-save.enabled", defaultOn = false))
        }
        if (sw == "PURPUR") {
            add(Option("purpur_silk_spawners", "purpur.yml", Format.Yaml, "world-settings.default.blocks.spawner.silk-touch.enabled", defaultOn = false))
            add(Option("purpur_infinite_lava", "purpur.yml", Format.Yaml, "world-settings.default.blocks.lava.infinite-source", defaultOn = false))
            add(Option("purpur_anvil_colors", "purpur.yml", Format.Yaml, "world-settings.default.blocks.anvil.allow-colors", defaultOn = false))
            add(Option("purpur_big_enderchest", "purpur.yml", Format.Yaml, "world-settings.default.blocks.ender_chest.six-rows", defaultOn = false))
        }
        if (sw in PAPER_FAMILY) {
            add(Option("paper_anti_xray", "config/paper-world-defaults.yml", Format.Yaml, "anticheat.anti-xray.enabled", defaultOn = false))
            add(Option("paper_optimize_explosions", "config/paper-world-defaults.yml", Format.Yaml, "environment.optimize-explosions", defaultOn = false))
            add(
                Option(
                    id = "paper_fast_redstone",
                    file = "config/paper-world-defaults.yml",
                    format = Format.Yaml,
                    path = "misc.redstone-implementation",
                    defaultOn = false,
                    onValue = "ALTERNATE_CURRENT",
                    offValue = "VANILLA",
                ),
            )
        }
        if (Pumpkin.isPumpkin(sw)) {
            add(Option("pumpkin_encryption", "pumpkin.toml", Format.Toml, "networking::encryption", defaultOn = true))
            add(Option("pumpkin_compression", "pumpkin.toml", Format.Toml, "networking.compression::enabled", defaultOn = true))
            add(Option("pumpkin_rcon", "pumpkin.toml", Format.Toml, "networking.rcon::enabled", defaultOn = false))
            add(Option("pumpkin_query", "pumpkin.toml", Format.Toml, "networking.query::enabled", defaultOn = false))
        }
    }

    /** Reads current toggle states for [software] from [dir]. */
    fun readAll(dir: File, software: String): Map<String, Boolean> =
        optionsFor(software).associate { opt -> opt.id to read(dir, opt) }

    fun read(dir: File, opt: Option): Boolean {
        val file = File(dir, opt.file)
        val raw = when (opt.format) {
            Format.Yaml -> readYamlPath(file, opt.path)
            Format.Toml -> {
                val section = opt.path.substringBefore("::", "")
                val key = opt.path.substringAfter("::")
                Pumpkin.read(file, section, key)
            }
        } ?: return opt.defaultOn
        val clean = raw.trim().removeSurrounding("\"").removeSurrounding("'")
        return when {
            clean.equals(opt.onValue, ignoreCase = true) -> true
            clean.equals(opt.offValue, ignoreCase = true) -> false
            else -> opt.defaultOn
        }
    }

    fun write(dir: File, opt: Option, enabled: Boolean) {
        val file = File(dir, opt.file)
        val value = if (enabled) opt.onValue else opt.offValue
        when (opt.format) {
            Format.Yaml -> writeYamlPath(file, opt.path, value)
            Format.Toml -> {
                val section = opt.path.substringBefore("::", "")
                val key = opt.path.substringAfter("::")
                Pumpkin.configure(file, mapOf(section to mapOf(key to value)))
            }
        }
    }

    /** Reads a scalar value at dotted [path] in a YAML file, or null if absent. */
    fun readYamlPath(file: File, path: String): String? {
        if (!file.isFile) return null
        val target = path.split('.')
        val stack = ArrayList<Pair<Int, String>>()
        for (raw in file.readLines()) {
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("-")) continue
            val colon = trimmed.indexOf(':')
            if (colon <= 0) continue
            val indent = raw.takeWhile { it == ' ' }.length
            val key = trimmed.substring(0, colon).trim().removeSurrounding("\"").removeSurrounding("'")
            val rest = trimmed.substring(colon + 1).trim()
            while (stack.isNotEmpty() && stack.last().first >= indent) stack.removeAt(stack.lastIndex)
            stack += indent to key
            if (stack.size == target.size && stack.indices.all { stack[it].second == target[it] }) {
                if (rest.isEmpty()) return null
                // Strip trailing inline comments outside quotes
                val noComment = stripInlineComment(rest)
                return noComment.ifEmpty { null }
            }
        }
        return null
    }

    /**
     * Updates a scalar at dotted [path] in [file], preserving comments and unrelated keys.
     * Creates missing parent sections cleanly when the file is new or partial.
     */
    fun writeYamlPath(file: File, path: String, value: String) {
        val target = path.split('.')
        val lines = if (file.isFile) file.readLines().toMutableList() else mutableListOf()
        val stack = ArrayList<Pair<Int, String>>()
        var deepestDepth = 0
        var deepestLine = -1
        var deepestIndent = -2

        for (i in lines.indices) {
            val raw = lines[i]
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("-")) continue
            val colon = trimmed.indexOf(':')
            if (colon <= 0) continue
            val indent = raw.takeWhile { it == ' ' }.length
            val key = trimmed.substring(0, colon).trim().removeSurrounding("\"").removeSurrounding("'")
            while (stack.isNotEmpty() && stack.last().first >= indent) stack.removeAt(stack.lastIndex)
            stack += indent to key

            // Exact match -> update in place
            if (stack.size == target.size && stack.indices.all { stack[it].second == target[it] }) {
                val prefix = " ".repeat(indent)
                lines[i] = "$prefix${target.last()}: $value"
                file.parentFile?.mkdirs()
                file.writeText(lines.joinToString("\n", postfix = "\n"))
                return
            }

            // Track deepest matching ancestor so we can insert right beneath it
            if (stack.size < target.size && stack.indices.all { stack[it].second == target[it] }) {
                if (stack.size >= deepestDepth) {
                    deepestDepth = stack.size
                    deepestLine = i
                    deepestIndent = indent
                }
            }
        }

        val insertLines = buildList {
            for (d in deepestDepth until target.size) {
                val indent = if (deepestDepth == 0) "  ".repeat(d) else " ".repeat(deepestIndent + 2 * (d - deepestDepth + 1))
                if (d == target.lastIndex) add("$indent${target[d]}: $value")
                else add("$indent${target[d]}:")
            }
        }

        if (deepestLine >= 0) {
            lines.addAll(deepestLine + 1, insertLines)
        } else {
            lines.addAll(insertLines)
        }
        file.parentFile?.mkdirs()
        file.writeText(lines.joinToString("\n", postfix = "\n"))
    }

    private fun stripInlineComment(value: String): String {
        var inSingle = false
        var inDouble = false
        for (i in value.indices) {
            when (value[i]) {
                '\'' -> if (!inDouble) inSingle = !inSingle
                '"' -> if (!inSingle) inDouble = !inDouble
                '#' -> if (!inSingle && !inDouble && (i == 0 || value[i - 1].isWhitespace())) return value.substring(0, i).trim()
            }
        }
        return value.trim()
    }
}
