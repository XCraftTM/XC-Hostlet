package dev.xcrafttm.hostlet.servers

import dev.xcrafttm.hostlet.data.ServerEntity
import java.io.File
import java.security.SecureRandom

/**
 * Wires backend servers to a proxy:
 * - Velocity / Velocity-CTD ("modern forwarding"): Paper-family (`config/paper-global.yml`),
 *   Fabric/Quilt (`config/FabricProxy-Lite.toml` + FabricProxy-Lite mod), and Pumpkin (`pumpkin.toml`).
 * - BungeeCord / Waterfall (legacy forwarding): Paper-family, Spigot, and Bukkit hybrids (`spigot.yml`).
 */
object Connector {
    /** Software whose servers read `config/paper-global.yml` (Velocity modern forwarding built in). */
    private val PAPER_FAMILY = setOf("PAPER", "PURPUR", "LEAF", "FOLIA", "PUFFERFISH", "LEAVES", "DIVINEMC", "CANVAS", "PLUTO", "ASPAPER")

    /** Spigot & Bukkit hybrids supporting BungeeCord legacy forwarding via `spigot.yml`. */
    private val SPIGOT_FAMILY = setOf("SPIGOT", "MOHIST", "ARCLIGHT", "YOUER", "MAGMA")

    /** Modded loaders supporting Velocity modern forwarding via FabricProxy-Lite. */
    private val FABRIC_FAMILY = setOf("FABRIC", "QUILT")

    fun isVelocity(software: String) = software.uppercase().startsWith("VELOCITY")
    fun isBungee(software: String) = software.uppercase() in setOf("BUNGEECORD", "WATERFALL")

    fun isProxy(s: ServerEntity) = isVelocity(s.software) || isBungee(s.software)

    fun isBackend(s: ServerEntity): Boolean {
        val sw = s.software.uppercase()
        return sw in PAPER_FAMILY || sw in SPIGOT_FAMILY || sw in FABRIC_FAMILY || Pumpkin.isPumpkin(sw)
    }

    /** Whether [backend] can be wired behind [proxy]. */
    fun isCompatible(proxy: ServerEntity, backend: ServerEntity): Boolean {
        val sw = backend.software.uppercase()
        return when {
            isVelocity(proxy.software) -> sw in PAPER_FAMILY || sw in FABRIC_FAMILY || Pumpkin.isPumpkin(sw)
            isBungee(proxy.software) -> sw in PAPER_FAMILY || sw in SPIGOT_FAMILY
            else -> false
        }
    }

    /** The name of a backend inside the proxy (`/server <name>`). */
    fun serverName(s: ServerEntity): String =
        s.name.lowercase().map { if (it in 'a'..'z' || it in '0'..'9') it else '-' }.joinToString("")
            .replace(Regex("-+"), "-").trim('-').ifEmpty { "server" } + "-${s.id}"

    /** The proxy's forwarding secret (created before Velocity would create its own). */
    fun secret(proxyDir: File): String {
        val file = File(proxyDir, "forwarding.secret")
        file.takeIf { it.isFile }?.readText()?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        val chars = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
        val rnd = SecureRandom()
        val secret = (1..16).map { chars[rnd.nextInt(chars.length)] }.joinToString("")
        proxyDir.mkdirs()
        file.writeText(secret)
        return secret
    }

    /** Writes [backends] into the proxy's config (`velocity.toml` or BungeeCord `config.yml`). */
    fun applyProxy(proxy: ServerEntity, proxyDir: File, backends: List<ServerEntity>): Boolean = when {
        isBungee(proxy.software) -> applyBungeeProxy(proxyDir, backends)
        else -> applyProxy(proxyDir, backends)
    }

    /**
     * Writes the backends into `velocity.toml`. Returns false when the file does not exist yet
     * (Velocity creates it on its first start).
     */
    fun applyProxy(proxyDir: File, backends: List<ServerEntity>): Boolean {
        secret(proxyDir)
        val file = File(proxyDir, "velocity.toml")
        if (!file.isFile) return false
        val names = backends.map(::serverName)
        val servers = buildString {
            append("[servers]\n")
            backends.forEach { append("${serverName(it)} = \"127.0.0.1:${it.port}\"\n") }
            append("try = [${names.joinToString(", ") { "\"$it\"" }}]\n\n")
        }
        var text = replaceSection(file.readText(), "servers", servers)
        // The default forced hosts point at example servers that no longer exist.
        text = replaceSection(text, "forced-hosts", "[forced-hosts]\n\n")
        text = text.replace(Regex("(?m)^player-info-forwarding-mode\\s*=.*$"), "player-info-forwarding-mode = \"modern\"")
        file.writeText(text)
        return true
    }

    /**
     * Writes [backends] into BungeeCord/Waterfall's `config.yml` and enables `ip_forward`.
     * Returns false until BungeeCord has generated its full config (containing `servers:`).
     */
    fun applyBungeeProxy(proxyDir: File, backends: List<ServerEntity>): Boolean {
        val file = File(proxyDir, "config.yml")
        if (!file.isFile) return false
        val raw = file.readText()
        if (!Regex("(?m)^servers:\\s*$").containsMatchIn(raw)) return false
        val lines = raw.lines().toMutableList()

        // Enable ip_forward: true
        val ipFwdIdx = lines.indexOfFirst { it.trimStart().startsWith("ip_forward:") }
        if (ipFwdIdx >= 0) lines[ipFwdIdx] = "ip_forward: true" else lines += "ip_forward: true"

        // Replace top-level `servers:` section
        val serverLines = buildList {
            add("servers:")
            backends.forEach { b ->
                val n = serverName(b)
                add("  $n:")
                add("    motd: '${b.name.replace("'", "''")}'")
                add("    address: 127.0.0.1:${b.port}")
                add("    restricted: false")
            }
        }
        val srvStart = lines.indexOfFirst { it.trimEnd() == "servers:" }
        if (srvStart >= 0) {
            var end = srvStart + 1
            while (end < lines.size && (lines[end].startsWith(" ") || lines[end].isBlank())) end++
            repeat(end - srvStart) { lines.removeAt(srvStart) }
            lines.addAll(srvStart, serverLines)
        } else {
            lines.addAll(serverLines)
        }

        // Replace `priorities:` list under `listeners:` so players join the attached backends in order
        val prioIdx = lines.indexOfFirst { it.trimStart().startsWith("priorities:") }
        if (prioIdx >= 0 && backends.isNotEmpty()) {
            val indent = lines[prioIdx].takeWhile { it == ' ' }
            var end = prioIdx + 1
            while (end < lines.size && lines[end].startsWith("$indent-")) end++
            // Also handle 2-space indented list items (`  - lobby`)
            while (end < lines.size && lines[end].trimStart().startsWith("-") && lines[end].takeWhile { it == ' ' }.length >= indent.length) end++
            repeat(end - prioIdx) { lines.removeAt(prioIdx) }
            val prioLines = listOf("${indent}priorities:") + backends.map { "$indent- ${serverName(it)}" }
            lines.addAll(prioIdx, prioLines)
        }

        file.writeText(lines.joinToString("\n", postfix = "\n"))
        return true
    }

    /** Replaces the TOML table `[name]` (up to the next table) with [content]. */
    private fun replaceSection(text: String, name: String, content: String): String {
        val lines = text.lines()
        val start = lines.indexOfFirst { it.trim() == "[$name]" }
        if (start < 0) return text.trimEnd() + "\n\n" + content
        var end = start + 1
        while (end < lines.size && !lines[end].trimStart().startsWith("[")) end++
        return (lines.subList(0, start) + content.trimEnd('\n').lines() + "" + lines.subList(end, lines.size)).joinToString("\n")
    }

    /** Configures [backend] in [dir] to accept forwarded players from [proxy]. */
    fun applyBackend(backend: ServerEntity, dir: File, proxy: ServerEntity, proxyDir: File) {
        val sw = backend.software.uppercase()
        if (isBungee(proxy.software)) {
            if (File(dir, "config/paper-global.yml").isFile) patchPaper(dir, enabled = false, secret = "")
            patchSpigotBungee(dir, enabled = true)
            ServerProperties.update(File(dir, "server.properties"), mapOf("online-mode" to "false"))
            return
        }
        // Velocity modern forwarding
        val sec = secret(proxyDir)
        when {
            sw in PAPER_FAMILY -> applyBackend(dir, sec)
            sw in FABRIC_FAMILY -> applyFabricBackend(dir, sec)
            Pumpkin.isPumpkin(sw) -> applyPumpkinBackend(dir, sec)
        }
    }

    /** Makes a Paper-family server accept players from a Velocity proxy (and only from it). */
    fun applyBackend(dir: File, secret: String) {
        patchPaper(dir, enabled = true, secret = secret)
        if (File(dir, "spigot.yml").isFile) patchSpigotBungee(dir, enabled = false)
        // Players are authenticated by the proxy.
        ServerProperties.update(File(dir, "server.properties"), mapOf("online-mode" to "false"))
    }

    /** Configures FabricProxy-Lite (`config/FabricProxy-Lite.toml`) for Velocity modern forwarding. */
    fun applyFabricBackend(dir: File, secret: String) {
        val cfg = File(dir, "config/FabricProxy-Lite.toml")
        cfg.parentFile?.mkdirs()
        val escaped = secret.replace("\\", "\\\\").replace("\"", "\\\"")
        cfg.writeText(
            """
            # Managed by XC Hostlet for Velocity modern forwarding
            hackOnlineMode = false
            hackEarlySend = false
            hackMessageChain = true
            disconnectMessage = "This server requires you to connect with Velocity."
            secret = "$escaped"
            """.trimIndent() + "\n",
        )
        ServerProperties.update(File(dir, "server.properties"), mapOf("online-mode" to "false"))
    }

    /** Configures Pumpkin (`pumpkin.toml`) for Velocity modern forwarding. */
    fun applyPumpkinBackend(dir: File, secret: String) {
        val file = File(dir, "pumpkin.toml")
        Pumpkin.configure(
            file,
            mapOf(
                "networking" to mapOf("online_mode" to "false"),
                "proxy" to mapOf("enabled" to "true"),
                "proxy.velocity" to mapOf("enabled" to "true", "secret" to Pumpkin.quote(secret)),
            ),
        )
    }

    /** Detaches [server] from its proxy, restoring stand-alone online mode. */
    fun detachBackend(server: ServerEntity, dir: File) {
        if (Pumpkin.isPumpkin(server.software)) {
            val file = File(dir, "pumpkin.toml")
            if (file.isFile) {
                Pumpkin.configure(
                    file,
                    mapOf(
                        "networking" to mapOf("online_mode" to "true"),
                        "proxy" to mapOf("enabled" to "false"),
                        "proxy.velocity" to mapOf("enabled" to "false"),
                    ),
                )
            }
            return
        }
        detachBackend(dir)
    }

    /** Back to a normal stand-alone Java server. */
    fun detachBackend(dir: File) {
        if (File(dir, "config/paper-global.yml").isFile) patchPaper(dir, enabled = false, secret = "")
        if (File(dir, "spigot.yml").isFile) patchSpigotBungee(dir, enabled = false)
        File(dir, "config/FabricProxy-Lite.toml").takeIf { it.isFile }?.delete()
        if (File(dir, "server.properties").isFile) ServerProperties.update(File(dir, "server.properties"), mapOf("online-mode" to "true"))
    }

    private fun patchSpigotBungee(dir: File, enabled: Boolean) {
        val file = File(dir, "spigot.yml")
        if (!file.isFile) {
            file.parentFile?.mkdirs()
            file.writeText("settings:\n  bungeecord: $enabled\n")
            return
        }
        val lines = file.readLines().toMutableList()
        val settingsIdx = lines.indexOfFirst { it.trimEnd() == "settings:" }
        if (settingsIdx < 0) {
            lines += "settings:"
            lines += "  bungeecord: $enabled"
        } else {
            var bungeeIdx = -1
            var i = settingsIdx + 1
            while (i < lines.size && (lines[i].startsWith(" ") || lines[i].isBlank())) {
                if (lines[i].trimStart().startsWith("bungeecord:")) {
                    bungeeIdx = i
                    break
                }
                i++
            }
            if (bungeeIdx >= 0) lines[bungeeIdx] = "  bungeecord: $enabled"
            else lines.add(settingsIdx + 1, "  bungeecord: $enabled")
        }
        file.writeText(lines.joinToString("\n", postfix = "\n"))
    }

    private fun patchPaper(dir: File, enabled: Boolean, secret: String) {
        val file = File(dir, "config/paper-global.yml")
        val block = listOf("  velocity:", "    enabled: $enabled", "    online-mode: true", "    secret: '$secret'")
        if (!file.isFile) {
            // Paper fills in every other setting with its defaults on the first start.
            file.parentFile?.mkdirs()
            file.writeText((listOf("proxies:") + block).joinToString("\n", postfix = "\n"))
            return
        }
        val lines = file.readLines().toMutableList()
        val proxies = lines.indexOfFirst { it.startsWith("proxies:") }
        if (proxies < 0) {
            lines += "proxies:"; lines += block
        } else {
            var velocity = -1
            var i = proxies + 1
            while (i < lines.size && (lines[i].startsWith(" ") || lines[i].isBlank())) {
                if (lines[i].trimEnd() == "  velocity:") { velocity = i; break }
                i++
            }
            if (velocity < 0) lines.addAll(proxies + 1, block)
            else {
                var end = velocity + 1
                while (end < lines.size && (lines[end].startsWith("    ") || lines[end].isBlank())) end++
                repeat(end - velocity) { lines.removeAt(velocity) }
                lines.addAll(velocity, block)
            }
        }
        file.writeText(lines.joinToString("\n", postfix = "\n"))
    }
}
