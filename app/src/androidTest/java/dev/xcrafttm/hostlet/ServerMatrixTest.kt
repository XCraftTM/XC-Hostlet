package dev.xcrafttm.hostlet

import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import dev.xcrafttm.hostlet.mcjars.BuildInstaller
import dev.xcrafttm.hostlet.mcjars.McJarsClient
import dev.xcrafttm.hostlet.runtime.JavaLauncher
import dev.xcrafttm.hostlet.runtime.JavaRuntimes
import dev.xcrafttm.hostlet.runtime.NetworkSetup
import dev.xcrafttm.hostlet.server.JvmFlagPreset
import dev.xcrafttm.hostlet.server.JvmSettings
import dev.xcrafttm.hostlet.server.ServerLaunch
import dev.xcrafttm.hostlet.server.ServerProcess
import dev.xcrafttm.hostlet.server.ServerState
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import java.io.File

/**
 * Installs, starts, commands and stops real servers inside the app process (same sandbox rules as
 * the app): console commands must work for every version and software, online lookups must
 * succeed and `^C` must stop cleanly.
 *
 * Run one case: am instrument -w -e cases PAPER:1.12.2,VELOCITY: dev.xcrafttm.hostlet.test/androidx.test.runner.AndroidJUnitRunner
 */
@RunWith(Parameterized::class)
class ServerMatrixTest(private val case: String) {

    companion object {
        private val DEFAULT = listOf(
            "VANILLA:1.8.9", "VANILLA:1.12.2", "VANILLA:1.16.5", "VANILLA:1.17.1", "VANILLA:1.20.1", "VANILLA:",
            "PAPER:1.8.8", "PAPER:1.16.5", "PAPER:1.20.4", "PURPUR:",
            "FABRIC:1.20.1", "FORGE:1.12.2", "FORGE:1.20.1", "FORGE:1.20.1:jar", "NEOFORGE:1.21.1",
            "VELOCITY:", "BUNGEECORD:",
        )

        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun cases(): List<String> =
            InstrumentationRegistry.getArguments().getString("cases")?.split(",")?.filter { it.isNotBlank() } ?: DEFAULT

        private val ANSI = Regex("\u001B\\[[;\\d]*m")
    }

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val http = HttpClient(OkHttp) {
        install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true; explicitNulls = false }) }
        install(HttpTimeout) { requestTimeoutMillis = 600_000; connectTimeoutMillis = 15_000 }
    }

    @Test
    fun installStartCommandStop(): Unit = runBlocking {
        // TYPE:VERSION[:jar] – ":jar" starts the build's jar even for Forge/NeoForge, which with
        // mcjars' starter means a JVM that starts the server JVM itself (bin/java -> launcher).
        val parts = case.split(":")
        val type = parts[0]
        val requested = parts.getOrElse(1) { "" }
        val forceJar = parts.getOrNull(2) == "jar"
        val mcJars = McJarsClient(http)
        val runtimes = JavaRuntimes(context)
        val launcher = JavaLauncher(context)
        val network = NetworkSetup(context, launcher)

        val info = if (requested.isBlank()) {
            mcJars.latestRelease(type) ?: error("no release for $type")
        } else {
            mcJars.version(type, requested) ?: error("$type has no version $requested")
        }
        val version = info.id
        val builds = mcJars.builds(type, version)
        val build = builds.firstOrNull { !it.experimental } ?: builds.first()
        val runtime = runtimes.ensure(runtimes.majorFor(build.java ?: info.java))
        val dir = File(context.filesDir, "servers/test-$type-$version${if (forceJar) "-jar" else ""}").apply { deleteRecursively() }
        BuildInstaller(http).install(build, dir)
        File(dir, "eula.txt").writeText("eula=true\n")
        val jar = ServerProcess.pickJar(dir) ?: error("no jar in ${dir.list()?.toList()}")

        val proxy = type in setOf("VELOCITY", "BUNGEECORD", "WATERFALL")
        val memory = if (type in setOf("FORGE", "NEOFORGE")) 2048 else 1536
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val server = ServerProcess(launcher, scope)
        val label = "$type $version (${build.name}, Java ${runtime.major})"
        try {
            server.start(ServerLaunch(runtime, dir, jar, JvmSettings(memory, JvmFlagPreset.defaultFor(type)), network.jvmArgs(runtime) + dev.xcrafttm.hostlet.runtime.AndroidCompat(context).jvmArgs(dir), forceJar))
            withTimeout(600_000) { server.state.first { it == ServerState.Running || it == ServerState.Crashed || it == ServerState.Stopped } }
            assertEquals("$label did not start", ServerState.Running, server.state.value)
            delay(3_000)

            val (command, expected) = when (type) {
                // glist exists in Velocity and BungeeCord/Waterfall
                "VELOCITY", "BUNGEECORD", "WATERFALL" -> "glist" to Regex("(?i)players? (are )?(currently )?(online|connected)|total players|there are \\d")
                else -> "whitelist add jeb_" to Regex("(?i)added .*jeb_.* to the white|jeb_ is already whitelisted|player is already whitelisted")
            }
            val from = server.console.value.size
            server.send(command)
            val answered = runCatching {
                withTimeout(45_000) {
                    server.console.first { lines -> lines.drop(from).any { expected.containsMatchIn(it.replace(ANSI, "")) } }
                }
            }.isSuccess
            val answer = server.console.value.drop(from + 1).take(5).joinToString(" | ") { it.replace(ANSI, "") }
            Log.i("ServerMatrix", "$label command '$command' -> $answer")
            assertTrue("$label: no expected answer to '$command', got: $answer", answered)

            server.stop() // ^C
            assertEquals("$label did not stop cleanly", ServerState.Stopped, server.state.value)
            assertTrue("$label had to be killed", server.console.value.none { "killing" in it })
            Log.i("ServerMatrix", "PASS $label${if (proxy) " (proxy)" else ""}")
        } finally {
            server.kill()
            File(dir, "logs/hostlet-console.log").takeIf { it.isFile }
                ?.copyTo(File(context.filesDir, "test-logs/$type-$version.log"), overwrite = true)
            dir.deleteRecursively()
        }
    }
}
