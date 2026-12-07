package dev.xcrafttm.hostlet.servers

import dev.xcrafttm.hostlet.data.ServerEntity
import java.io.File
import java.security.SecureRandom

/**
 * Wires backend servers to a Velocity proxy ("modern forwarding"): the proxy lists the servers
 * and both sides share a secret, so players log in once at the proxy and backends only accept
 * connections that come through it.
 */
object Connector {
    /** Software whose servers read `config/paper-global.yml` (Velocity support built in). */
    private val PAPER_FAMILY = setOf("PAPER", "PURPUR", "LEAF", "FOLIA", "PUFFERFISH", "LEAVES", "DIVINEMC", "CANVAS", "PLUTO", "ASPAPER")

    fun isProxy(s: ServerEntity) = s.software.uppercase().startsWith("VELOCITY")
    fun isBackend(s: ServerEntity) = s.software.uppercase() in PAPER_FAMILY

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

    /**
     * Writes the backends into velocity.toml. Returns false when the file does not exist yet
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

    /** Replaces the TOML table `[name]` (up to the next table) with [content]. */
    private fun replaceSection(text: String, name: String, content: String): String {
        val lines = text.lines()
        val start = lines.indexOfFirst { it.trim() == "[$name]" }
        if (start < 0) return text.trimEnd() + "\n\n" + content
        var end = start + 1
        while (end < lines.size && !lines[end].trimStart().startsWith("[")) end++
        return (lines.subList(0, start) + content.trimEnd('\n').lines() + "" + lines.subList(end, lines.size)).joinToString("\n")
    }

    /** Makes a Paper-family server accept players from the proxy (and only from it). */
    fun applyBackend(dir: File, secret: String) {
        patchPaper(dir, enabled = true, secret = secret)
        // Players are authenticated by the proxy.
        ServerProperties.update(File(dir, "server.properties"), mapOf("online-mode" to "false"))
    }

    /** Back to a normal stand-alone server. */
    fun detachBackend(dir: File) {
        if (File(dir, "config/paper-global.yml").isFile) patchPaper(dir, enabled = false, secret = "")
        if (File(dir, "server.properties").isFile) ServerProperties.update(File(dir, "server.properties"), mapOf("online-mode" to "true"))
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
