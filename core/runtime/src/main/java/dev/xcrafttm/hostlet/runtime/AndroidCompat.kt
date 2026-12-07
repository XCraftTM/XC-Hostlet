package dev.xcrafttm.hostlet.runtime

import android.content.Context
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile

/**
 * JVM flags for the places where servers assume a desktop Linux and would log errors on Android.
 *
 * - JNA (used by oshi, Paper's NUMA lookup, ...) ships a glibc build of its native part, which
 *   Android cannot load. JNA publishes Android builds too; the one matching the server's JNA
 *   version is downloaded once and JNA is pointed at it.
 * - Android hides hardware addresses, so Netty warns while it derives its machine id from them.
 * - spark's async-profiler is a glibc library, and spark warns about it as soon as it profiles.
 *   Its always-on background profiler is switched off (it also costs battery); `/spark profiler`
 *   still works. Hosts turn it back on with `-Dspark.backgroundProfiler=true`.
 * - Android has no udev, which oshi looks for.
 */
class AndroidCompat(context: Context) {
    private val jnaDir = File(context.filesDir, "native/jna")
    private val lock = Mutex()

    suspend fun jvmArgs(serverDir: File): List<String> = buildList {
        add("-Dio.netty.machineId=${machineId(serverDir)}")
        add("-Dspark.backgroundProfiler=false")
        add("-Doshi.os.linux.allowudev=false")
        // Without the library the server starts as before, only with the errors in its log.
        runCatching { jna(jnaVersion(serverDir)) }.getOrNull()?.let { add("-Djna.boot.library.path=${it.absolutePath}") }
    }

    /** Folder with the Android `libjnidispatch.so` of JNA [version]. */
    private suspend fun jna(version: String): File = lock.withLock {
        withContext(Dispatchers.IO) {
            val dir = File(jnaDir, version)
            val lib = File(dir, "libjnidispatch.so")
            if (lib.isFile) return@withContext dir
            val aar = File(jnaDir, "jna-$version.aar.part")
            try {
                JavaRuntimes.download("$MAVEN/$version/jna-$version.aar", aar) { _, _ -> }
                val abi = Build.SUPPORTED_ABIS.first()
                ZipFile(aar).use { zip ->
                    val entry = zip.getEntry("jni/$abi/libjnidispatch.so") ?: error("JNA $version has no build for $abi")
                    dir.mkdirs()
                    val part = File(dir, "libjnidispatch.so.part")
                    zip.getInputStream(entry).use { input -> part.outputStream().use { input.copyTo(it) } }
                    check(part.renameTo(lib)) { "cannot write ${lib.path}" }
                }
            } finally {
                aar.delete()
            }
            dir
        }
    }

    /** The JNA version among the server's libraries (they appear with the first start). */
    private fun jnaVersion(serverDir: File): String =
        File(serverDir, "libraries/net/java/dev/jna/jna").listFiles().orEmpty()
            .filter { v -> File(v, "jna-${v.name}.jar").isFile }
            .maxByOrNull { it.lastModified() }?.name ?: DEFAULT_JNA

    private fun machineId(serverDir: File): String =
        MessageDigest.getInstance("SHA-256").digest(serverDir.absolutePath.toByteArray())
            .take(8).joinToString(":") { "%02x".format(it) }

    private companion object {
        const val MAVEN = "https://repo1.maven.org/maven2/net/java/dev/jna/jna"
        const val DEFAULT_JNA = "5.17.0"
    }
}
