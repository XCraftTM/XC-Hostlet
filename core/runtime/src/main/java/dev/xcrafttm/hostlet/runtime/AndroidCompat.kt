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
 * - Android hides `/proc/stat` and `/proc/version` from apps and has no `/etc/os-release`. Stand-ins
 *   with what the app knows are written to a folder the launcher redirects those paths to.
 * - Android has no udev, which oshi looks for.
 */
class AndroidCompat(context: Context) {
    private val jnaDir = File(context.filesDir, "native/jna")
    private val sysroot = File(context.filesDir, SYSROOT)
    private val lock = Mutex()

    suspend fun jvmArgs(serverDir: File): List<String> = buildList {
        withContext(Dispatchers.IO) { runCatching { writeSystemFiles() } }
        add("-Dio.netty.machineId=${machineId(serverDir)}")
        add("-Dspark.backgroundProfiler=false")
        add("-Doshi.os.linux.allowudev=false")
        // Without the library the server starts as before, only with the errors in its log.
        runCatching { jna(jnaVersion(serverDir)) }.getOrNull()?.let { add("-Djna.boot.library.path=${it.absolutePath}") }
    }

    private fun writeSystemFiles() {
        fun write(path: String, text: String) = File(sysroot, path).apply { parentFile?.mkdirs() }.writeText(text)
        val release = Build.VERSION.RELEASE
        val device = "${Build.MANUFACTURER} ${Build.MODEL}"
        write(
            "etc/os-release",
            "NAME=\"Android\"\nVERSION=\"$release ($device)\"\nID=android\nVERSION_ID=\"$release\"\n" +
                "PRETTY_NAME=\"Android $release ($device)\"\nHOME_URL=\"https://www.android.com/\"\n",
        )
        write("etc/lsb-release", "DISTRIB_ID=Android\nDISTRIB_RELEASE=$release\nDISTRIB_DESCRIPTION=\"Android $release ($device)\"\n")
        write("proc/version", "Linux version ${System.getProperty("os.version")} (XC Hostlet) #1 SMP PREEMPT\n")
        // Android gives apps no CPU counters; the layout is real, the tick counts stay zero.
        val cpus = Runtime.getRuntime().availableProcessors()
        val boot = (System.currentTimeMillis() - android.os.SystemClock.elapsedRealtime()) / 1000
        write(
            "proc/stat",
            buildString {
                append("cpu  0 0 0 0 0 0 0 0 0 0\n")
                repeat(cpus) { append("cpu$it 0 0 0 0 0 0 0 0 0 0\n") }
                append("intr 0\nctxt 0\nbtime $boot\nprocesses 0\nprocs_running 1\nprocs_blocked 0\nsoftirq 0 0 0 0 0 0 0 0 0 0 0\n")
            },
        )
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

    companion object {
        /** Folder below the app's files with the stand-in system files. */
        const val SYSROOT = "sysroot"
        private const val MAVEN = "https://repo1.maven.org/maven2/net/java/dev/jna/jna"
        private const val DEFAULT_JNA = "5.17.0"
    }
}
