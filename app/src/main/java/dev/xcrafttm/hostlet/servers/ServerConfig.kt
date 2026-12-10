package dev.xcrafttm.hostlet.servers

import android.content.Context
import dev.xcrafttm.hostlet.R
import dev.xcrafttm.hostlet.data.ServerEntity
import java.io.File
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.channels.UnresolvedAddressException

/** Writes what the app manages: EULA consent, port and MOTD. */
internal fun configureServer(server: ServerEntity, dir: File) {
    val limbo = dev.xcrafttm.hostlet.mcjars.Software.isLimbo(server.software)
    if (server.eulaAccepted && !server.proxy && !limbo) {
        File(dir, "eula.txt").writeText("# Accepted in XC Hostlet (https://aka.ms/MinecraftEULA)\neula=true\n")
    }
    if (limbo) {
        LimboConfig.setPort(dir, server.software, server.port)
        return
    }
    if (!server.proxy) {
        val file = File(dir, "server.properties")
        // The port is managed by the app; the MOTD only starts as the server's name.
        val values = mutableMapOf("server-port" to server.port.toString())
        if (ServerProperties.read(file)["motd"] == null) values["motd"] = server.name
        ServerProperties.update(file, values)
        return
    }
    ProxyConfig.setPort(dir, server.software, server.port)
}

/** Sets the listening port of lightweight Limbo servers in their config files. */
object LimboConfig {
    fun setPort(dir: File, software: String, port: Int) {
        when (software.uppercase()) {
            "NANOLIMBO" -> {
                val file = File(dir, "settings.yml")
                if (file.isFile) SoftwareConfigs.writeYamlPath(file, "bind.port", port.toString())
            }
            else -> {
                // LoohpLimbo reads server-port from server.properties.
                ServerProperties.update(File(dir, "server.properties"), mapOf("server-port" to port.toString()))
            }
        }
    }
}

/** An error in words a player-turned-host understands, where the cause is a common one. */
internal fun describeError(context: Context, e: Throwable): String = when {
    e is UnknownHostException -> context.getString(R.string.error_offline, e.message ?: "the server")
    e is ConnectException || e is UnresolvedAddressException -> context.getString(R.string.error_offline, e.message ?: "the server")
    e is SocketTimeoutException -> context.getString(R.string.error_timeout)
    e.message?.contains("ENOSPC") == true || e.message?.contains("No space left") == true -> context.getString(R.string.error_storage)
    else -> e.message ?: e.toString()
}

/** Sets the listening port of proxies in their config files. */
object ProxyConfig {
    fun setPort(dir: File, software: String, port: Int) {
        when (software.uppercase()) {
            "BUNGEECORD", "WATERFALL" -> {
                val file = File(dir, "config.yml")
                if (file.isFile) {
                    file.writeText(
                        file.readText()
                            .replace(Regex("(host:\\s*)([\\d.]+|\\[[^]]*]):\\d+"), "$1$2:$port")
                            .replace(Regex("(query_port:\\s*)\\d+"), "$1$port"),
                    )
                } else {
                    // BungeeCord fills in every missing key with its defaults on first start.
                    file.writeText("listeners:\n- host: 0.0.0.0:$port\n  query_port: $port\n")
                }
            }
            else -> {
                val file = File(dir, "velocity.toml")
                if (file.isFile) file.writeText(file.readText().replace(Regex("(?m)^bind\\s*=.*$"), "bind = \"0.0.0.0:$port\""))
            }
        }
    }
}

/** Reads and updates server.properties files, keeping their comments and order. */
object ServerProperties {
    /** Key/value pairs in file order (values unescaped). */
    fun read(file: File): LinkedHashMap<String, String> {
        val map = LinkedHashMap<String, String>()
        if (!file.isFile) return map
        for (line in file.readLines()) {
            val t = line.trimStart()
            if (t.isEmpty() || t.startsWith("#") || t.startsWith("!")) continue
            val i = t.indexOfFirst { it == '=' || it == ':' }
            if (i < 0) { map[t.trim()] = ""; continue }
            map[t.substring(0, i).trim()] = unescape(t.substring(i + 1).trimStart())
        }
        return map
    }

    private fun unescape(v: String) = buildString {
        var i = 0
        while (i < v.length) {
            val c = v[i]
            if (c == '\\' && i + 1 < v.length) {
                val n = v[i + 1]
                when (n) {
                    'u' -> if (i + 5 < v.length) { v.substring(i + 2, i + 6).toIntOrNull(16)?.let { append(it.toChar()) }; i += 6; continue }
                    'n' -> append('\n')
                    't' -> append('\t')
                    else -> append(n)
                }
                i += 2
            } else { append(c); i++ }
        }
    }

    fun update(file: File, values: Map<String, String>) {
        val lines = if (file.isFile) file.readLines().toMutableList() else mutableListOf("#Minecraft server properties")
        val remaining = values.toMutableMap()
        for (i in lines.indices) {
            val line = lines[i]
            if (line.startsWith("#") || '=' !in line) continue
            val key = line.substringBefore('=').trim()
            remaining.remove(key)?.let { lines[i] = "$key=${escape(it)}" }
        }
        remaining.forEach { (k, v) -> lines += "$k=${escape(v)}" }
        file.parentFile?.mkdirs()
        file.writeText(lines.joinToString("\n", postfix = "\n"))
    }

    /** Escapes like java.util.Properties (ISO-8859-1 file, \\uXXXX for the rest). */
    private fun escape(value: String) = buildString {
        for (c in value) when {
            c == '\\' -> append("\\\\")
            c == '\n' -> append("\\n")
            c.code in 0x20..0x7e -> append(c)
            else -> append("\\u%04x".format(c.code))
        }
    }
}
