package dev.xcrafttm.hostlet.servers

import android.content.Context
import dev.xcrafttm.hostlet.data.ServerEntity
import dev.xcrafttm.hostlet.runtime.PackagedRuntime
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.util.zip.ZipInputStream

/**
 * Apps: programs that are not Minecraft servers but run the same way, e.g. a Discord bot. An
 * app is a folder with the project's files, a runtime (Node.js or Python, see PackagedRuntimes)
 * and a start command. The server entry carries them like this:
 *
 * - `software`: [NODE] or [PYTHON]
 * - `buildUuid`: the runtime's package (`nodejs-lts`, `nodejs`, `python`), `buildName` its label
 * - `version`: the installed runtime's version
 * - `serverArgs`: the start command, `appEnv` the environment (`NAME=value` lines),
 *   `appInstall` whether dependencies are installed before the start
 */
object Apps {
    const val NODE = "NODEJS"
    const val PYTHON = "PYTHON"

    /** A runtime that can be chosen: its package and what the user reads. */
    data class Channel(val pkg: String, val label: String)

    fun isApp(software: String) = software.uppercase().let { it == NODE || it == PYTHON }

    fun name(software: String) = when (software.uppercase()) { NODE -> "Node.js"; PYTHON -> "Python"; else -> software }

    fun channels(software: String): List<Channel> = when (software.uppercase()) {
        NODE -> listOf(Channel("nodejs-lts", "LTS"), Channel("nodejs", "Current"))
        PYTHON -> listOf(Channel("python", "3"))
        else -> emptyList()
    }

    /** Packages a runtime needs besides its own. */
    fun extras(software: String) = if (software.uppercase() == PYTHON) listOf("python-pip") else listOf("npm")

    /** What a complete runtime has; one installed without it (an older app version) is installed again. */
    fun needs(software: String) = if (software.uppercase() == PYTHON) listOf("bin/pip", "bin/sh") else listOf("bin/npm", "bin/sh")

    fun runtimePackage(server: ServerEntity) = server.buildUuid.ifBlank { channels(server.software).first().pkg }

    /** A start command with what it is for. */
    data class Preset(val command: String, val note: String = "")

    private fun packageJson(dir: File) = runCatching { Json.parseToJsonElement(File(dir, "package.json").readText()).jsonObject }.getOrNull()

    /** Start commands that fit the files in [dir], the best guess first. */
    fun presets(software: String, dir: File): List<Preset> = when (software.uppercase()) {
        NODE -> buildList {
            val pkg = packageJson(dir)
            val scripts = pkg?.get("scripts")?.let { runCatching { it.jsonObject }.getOrNull() }
            if (scripts?.containsKey("start") == true) add(Preset("npm run start", scripts["start"]?.jsonPrimitive?.content.orEmpty()))
            val main = pkg?.get("main")?.let { runCatching { it.jsonPrimitive.content }.getOrNull() }?.takeIf { File(dir, it).isFile }
            val entry = main ?: listOf("index.js", "bot.js", "main.js", "app.js", "server.js", "src/index.js", "index.mjs").firstOrNull { File(dir, it).isFile } ?: "index.js"
            add(Preset("node $entry"))
            scripts?.keys?.filter { it != "start" && it in setOf("dev", "serve", "bot", "prod", "production") }?.forEach { add(Preset("npm run $it", scripts[it]?.jsonPrimitive?.content.orEmpty())) }
            if (scripts?.containsKey("start") != true) add(Preset("npm run start"))
        }
        PYTHON -> buildList {
            val entry = listOf("main.py", "bot.py", "app.py", "run.py", "start.py", "__main__.py", "src/main.py").firstOrNull { File(dir, it).isFile } ?: "main.py"
            add(Preset("python $entry"))
            add(Preset("python -m ${entry.removeSuffix(".py").replace('/', '.')}"))
        }
        else -> emptyList()
    }.distinctBy { it.command }

    /** What installs the project's dependencies, when the project names some. */
    fun installCommand(software: String, dir: File): Pair<String, String>? = when (software.uppercase()) {
        NODE -> if (File(dir, "package.json").isFile) "npm install --no-audit --no-fund" to "package.json" else null
        PYTHON -> if (File(dir, "requirements.txt").isFile) "pip install -r requirements.txt" to "requirements.txt" else null
        else -> null
    }

    /** `NAME=value` lines; empty lines and lines starting with `#` do not count. */
    fun parseEnv(text: String): Map<String, String> = text.lineSequence().map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("#") && it.indexOf('=') > 0 }
        .associate { it.substringBefore('=').trim() to it.substringAfter('=').trim().removeSurrounding("\"").removeSurrounding("'") }

    fun validEnvName(name: String) = Regex("^[A-Za-z_][A-Za-z0-9_]*$").matches(name)

    /** Everything the program and what it starts (npm, pip, scripts) need to find their way. */
    fun environment(context: Context, server: ServerEntity, runtime: PackagedRuntime, dir: File): Map<String, String> = buildMap {
        val cache = File(context.cacheDir, "apps").apply { mkdirs() }
        val tmp = File(dir, ".tmp").apply { mkdirs() }
        put("PATH", listOf(File(dir, "node_modules/.bin"), File(dir, ".local/bin"), runtime.bin).joinToString(":") { it.absolutePath } + ":/system/bin")
        put("LD_LIBRARY_PATH", runtime.lib.absolutePath)
        // See native/exec: programs in app storage are started through the system's loader.
        put("LD_PRELOAD", File(context.applicationInfo.nativeLibraryDir, "libhostletexec.so").absolutePath)
        put("HOSTLET_PREFIX", runtime.prefix.absolutePath)
        put("PREFIX", runtime.prefix.absolutePath)
        put("HOME", dir.absolutePath)
        put("TMPDIR", tmp.absolutePath)
        put("LANG", "en_US.UTF-8")
        put("TZ", java.util.TimeZone.getDefault().id)
        put("SSL_CERT_FILE", File(runtime.prefix, "etc/tls/cert.pem").absolutePath)
        put("PORT", server.port.toString())
        when (server.software.uppercase()) {
            NODE -> {
                put("NODE_OPTIONS", "--max-old-space-size=${server.memoryMb}")
                put("npm_config_cache", File(cache, "npm").absolutePath)
                put("npm_config_update_notifier", "false")
                put("npm_config_fund", "false")
                // Packages with parts in C would need a compiler; ones that offer a fallback use it.
                put("npm_config_build_from_source", "false")
            }
            PYTHON -> {
                put("PYTHONHOME", runtime.prefix.absolutePath)
                put("PYTHONUSERBASE", File(dir, ".local").absolutePath)
                put("PYTHONUNBUFFERED", "1")
                put("PIP_USER", "1")
                put("PIP_CACHE_DIR", File(cache, "pip").absolutePath)
                put("PIP_DISABLE_PIP_VERSION_CHECK", "1")
                put("PIP_BREAK_SYSTEM_PACKAGES", "1")
                // The packaged pip comes without its own certificate list; the runtime's is used.
                put("PIP_CERT", File(runtime.prefix, "etc/tls/cert.pem").absolutePath)
                // There is no C compiler on the phone: libraries that can do without their fast parts do so.
                listOf("AIOHTTP", "MULTIDICT", "YARL", "FROZENLIST", "PROPCACHE").forEach { put("${it}_NO_EXTENSIONS", "1") }
            }
        }
        putAll(parseEnv(server.appEnv))
    }

    /** The shell line that installs dependencies when they changed and then starts the program. */
    fun script(server: ServerEntity, dir: File): String = buildString {
        val command = server.serverArgs.trim().ifEmpty { presets(server.software, dir).first().command }
        val install = if (server.appInstall) installCommand(server.software, dir) else null
        if (install != null) {
            val (run, manifest) = install
            append("if [ ! -e $DEPS_MARK ] || [ $manifest -nt $DEPS_MARK ]; then echo '> $run'; $run && touch $DEPS_MARK || exit 1; fi; ")
        }
        // A plain command replaces the shell, so signals reach the program itself.
        val plain = command.none { it in "&|;<>\$`(){}\n" } && !command.substringBefore(' ').contains('=')
        append(if (plain) "exec $command" else command)
    }

    /** Unpacks a project archive into [dir]; a single top folder ("my-bot-main/") is left out. */
    fun unpack(zip: File, dir: File) {
        val base = dir.canonicalFile
        val names = java.util.zip.ZipFile(zip).use { z -> z.entries().asSequence().map { it.name }.toList() }
        val top = names.map { it.substringBefore('/') }.distinct().singleOrNull()?.takeIf { t -> names.any { it.startsWith("$t/") } }
        ZipInputStream(zip.inputStream().buffered()).use { input ->
            while (true) {
                val e = input.nextEntry ?: break
                val name = (if (top != null) e.name.removePrefix("$top/") else e.name).trimStart('/')
                if (name.isEmpty() || name.startsWith("__MACOSX/")) continue
                val out = File(base, name).canonicalFile
                if (!out.path.startsWith(base.path + File.separator)) throw java.io.IOException("bad entry ${e.name}")
                if (e.isDirectory) out.mkdirs() else { out.parentFile?.mkdirs(); out.outputStream().use { input.copyTo(it) } }
            }
        }
    }

    /** Touched after dependencies were installed; older than the manifest means "install again". */
    const val DEPS_MARK = ".hostlet-deps"
    /** A project archive waiting in the app's folder until the runtime is installed. */
    const val PENDING_SOURCE = ".hostlet-source.zip"
}
