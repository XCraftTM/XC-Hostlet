package dev.xcrafttm.hostlet.runtime

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Result of one network check (see native/tools). */
data class NetCheck(val ok: Boolean, val name: String, val host: String, val detail: String, val millis: Long)

/**
 * Makes sure servers can reach Mojang/Microsoft (login, skins), library repositories and
 * downloads over HTTPS.
 *
 * The runtimes ship their own CA list, which ages. Before a server starts, a trust store is built
 * *with the server's runtime* from its CA list plus Android's current system CAs (updated by
 * Android itself), and the server is pointed at it.
 */
class NetworkSetup(private val context: Context, private val launcher: JavaLauncher) {
    private val toolsJar = File(context.filesDir, "tools/hostlet-tools.jar")
    private val stores = File(context.filesDir, "truststores")

    /** Android's system CA folders (the APEX one is updated through Play system updates). */
    private val caDirs = listOf("/apex/com.android.conscrypt/cacerts", "/system/etc/security/cacerts")
        .map(::File).filter { it.isDirectory }

    /** JVM flags that point [runtime] at an up-to-date trust store. */
    suspend fun jvmArgs(runtime: JavaRuntime): List<String> {
        val store = trustStore(runtime)
        return listOf(
            "-Djavax.net.ssl.trustStore=${store.absolutePath}",
            "-Djavax.net.ssl.trustStoreType=JKS",
            "-Djavax.net.ssl.trustStorePassword=changeit",
        )
    }

    suspend fun trustStore(runtime: JavaRuntime): File {
        val store = File(stores, "jre${runtime.major}.jks")
        val stamp = File(stores, "jre${runtime.major}.stamp")
        val fingerprint = fingerprint(runtime)
        if (store.isFile && stamp.isFile && stamp.readText() == fingerprint) return store
        stores.mkdirs()
        val output = runTool(runtime, listOf("truststore", store.absolutePath) + caDirs.map { it.absolutePath })
        if (!store.isFile) throw IOException("trust store not created: $output")
        stamp.writeText(fingerprint)
        return store
    }

    /** Checks DNS + HTTPS to every service a server needs, from inside [runtime]. */
    suspend fun check(runtime: JavaRuntime): List<NetCheck> {
        val out = runTool(runtime, listOf("netcheck"), jvmArgs(runtime))
        return out.lines().mapNotNull { line ->
            val parts = line.trim().split(" ")
            if (parts.size < 5 || parts[0] !in setOf("OK", "FAIL")) return@mapNotNull null
            NetCheck(
                ok = parts[0] == "OK", name = parts[1], host = parts[2],
                detail = parts.subList(3, parts.size - 1).joinToString(" "),
                millis = parts.last().toLongOrNull() ?: 0,
            )
        }
    }

    private fun fingerprint(runtime: JavaRuntime): String {
        val cas = caDirs.flatMap { d -> d.listFiles().orEmpty().map { "${it.name}:${it.length()}" } }.sorted()
        return "${runtime.home.lastModified()}|${tools().length()}|${cas.hashCode()}|${cas.size}"
    }

    /** Copies the tools jar out of the APK when missing or from another app version. */
    private fun tools(): File {
        val version = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        val stamp = File(toolsJar.path + ".version")
        if (!toolsJar.isFile || !stamp.isFile || stamp.readText() != version.toString()) {
            toolsJar.parentFile?.mkdirs()
            context.assets.open("hostlet-tools.jar").use { input -> toolsJar.outputStream().use { input.copyTo(it) } }
            stamp.writeText(version.toString())
        }
        return toolsJar
    }

    private suspend fun runTool(runtime: JavaRuntime, args: List<String>, jvm: List<String> = emptyList()): String =
        runInterruptible(Dispatchers.IO) {
            val work = File(context.cacheDir, "tools").apply { mkdirs() }
            val p = launcher.processBuilder(runtime, work, jvm + listOf("-Xmx64M", "-cp", tools().absolutePath, "dev.xcrafttm.hostlet.tools.Tools") + args).start()
            val out = p.inputStream.bufferedReader().readText()
            if (!p.waitFor(3, TimeUnit.MINUTES)) {
                p.destroyForcibly()
                throw IOException("tool timed out")
            }
            out
        }
}
