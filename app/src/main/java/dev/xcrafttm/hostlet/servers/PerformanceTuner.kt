package dev.xcrafttm.hostlet.servers

import java.io.File

/**
 * Phone-friendly server performance profiles. Adjusts view/simulation distance in
 * `server.properties` (or `pumpkin.toml`) and, on Bukkit/Paper/Leaf/Purpur servers, safely
 * tunes mob spawn limits in `bukkit.yml` and entity activation ranges in `spigot.yml`.
 */
enum class PerformanceProfile(
    val viewDistance: Int,
    val simulationDistance: Int,
    val monsters: Int,
    val animals: Int,
    val activationAnimals: Int,
    val activationMonsters: Int,
) {
    Cool(viewDistance = 6, simulationDistance = 4, monsters = 35, animals = 6, activationAnimals = 16, activationMonsters = 24),
    Balanced(viewDistance = 8, simulationDistance = 6, monsters = 50, animals = 8, activationAnimals = 24, activationMonsters = 32),
    Full(viewDistance = 12, simulationDistance = 8, monsters = 70, animals = 10, activationAnimals = 32, activationMonsters = 32),
    ;

    companion object {
        fun detect(viewDistance: Int, simulationDistance: Int?): PerformanceProfile = when {
            viewDistance <= 6 || (simulationDistance != null && simulationDistance <= 4) -> Cool
            viewDistance >= 11 -> Full
            else -> Balanced
        }
    }
}

object PerformanceTuner {
    /** Applies [profile] to [serverDir] for [software]. */
    fun apply(serverDir: File, software: String, profile: PerformanceProfile) {
        if (Pumpkin.isPumpkin(software)) {
            val toml = File(serverDir, "pumpkin.toml")
            if (toml.isFile) {
                Pumpkin.configure(
                    toml,
                    mapOf(
                        "networking.java" to mapOf(
                            "view_distance" to profile.viewDistance.toString(),
                            "simulation_distance" to profile.simulationDistance.toString(),
                        ),
                        "networking.bedrock" to mapOf(
                            "view_distance" to profile.viewDistance.toString(),
                            "simulation_distance" to profile.simulationDistance.toString(),
                        ),
                    ),
                )
            }
            return
        }
        val props = File(serverDir, "server.properties")
        ServerProperties.update(
            props,
            mapOf(
                "view-distance" to profile.viewDistance.toString(),
                "simulation-distance" to profile.simulationDistance.toString(),
            ),
        )
        if (Platform.of(software) == Platform.Bukkit) {
            patchYamlSection(
                File(serverDir, "bukkit.yml"),
                section = "spawn-limits",
                updates = mapOf(
                    "monsters" to profile.monsters.toString(),
                    "animals" to profile.animals.toString(),
                ),
            )
            patchYamlSection(
                File(serverDir, "spigot.yml"),
                section = "entity-activation-range",
                updates = mapOf(
                    "animals" to profile.activationAnimals.toString(),
                    "monsters" to profile.activationMonsters.toString(),
                ),
            )
        }
    }

    /**
     * Updates existing scalar keys under a named YAML section without disturbing comments or
     * unrelated keys. Does nothing if the file does not exist yet.
     */
    internal fun patchYamlSection(file: File, section: String, updates: Map<String, String>) {
        if (!file.isFile) return
        val lines = file.readLines()
        val out = ArrayList<String>(lines.size)
        var sectionIndent = -1
        for (line in lines) {
            val trimmed = line.trim()
            val indent = line.takeWhile { it == ' ' }.length
            if (trimmed.isNotEmpty() && !trimmed.startsWith("#")) {
                if (sectionIndent >= 0 && indent <= sectionIndent) {
                    sectionIndent = -1
                }
                if (trimmed == "$section:") {
                    sectionIndent = indent
                    out += line
                    continue
                }
                if (sectionIndent >= 0) {
                    val colon = trimmed.indexOf(':')
                    if (colon > 0) {
                        val key = trimmed.substring(0, colon).trim()
                        val replacement = updates[key]
                        if (replacement != null) {
                            out += " ".repeat(indent) + "$key: $replacement"
                            continue
                        }
                    }
                }
            }
            out += line
        }
        file.writeText(out.joinToString("\n") + "\n")
    }
}
