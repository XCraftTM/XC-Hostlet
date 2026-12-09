package dev.xcrafttm.hostlet.runtime

import android.content.Context
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.tukaani.xz.XZInputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.nio.file.Paths

/** An installed Java runtime. */
data class JavaRuntime(val major: Int, val home: File, val libJli: File) {
    /**
     * Directories the dynamic linker needs besides what JLI loads by full path. The directory of
     * libjvm.so must not be listed: JLI then re-executes `bin/java`, which Android refuses.
     */
    val libraryPath: String
        get() = listOfNotNull(
            // lib/ (Java 9+) or lib/<arch>/ (Java 8), where libjava, libnet, libnio, … live
            home.walkTopDown().maxDepth(3).firstOrNull { it.name == "libjava.so" }?.parentFile,
            libJli.parentFile,
        ).distinct().joinToString(":") { it.absolutePath }
}

/** Progress of a runtime download: bytes so far and total (or -1 when unknown). */
fun interface DownloadProgress {
    fun onProgress(done: Long, total: Long)
}

/**
 * Manages Java runtimes built for Android (bionic). They are downloaded for the Java version a
 * server needs, so the app stays small. A build can carry them instead (assets `java/`, see
 * runtimes/fetch.sh and build.sh); a packaged runtime is unpacked without a download.
 */
class JavaRuntimes(private val context: Context) {
    private val root = File(context.filesDir, "runtimes")

    /** Runtime majors we can install, ascending. */
    val available = listOf(8, 17, 21, 25)

    /** The runtime major to use for a server that needs Java [required] (from mcjars). */
    fun majorFor(required: Int): Int =
        available.firstOrNull { it >= required } ?: available.last()

    fun installed(major: Int): JavaRuntime? {
        val home = File(root, "jre$major")
        if (!File(home, ".complete").isFile) return null
        val jli = findLibJli(home) ?: return null
        linkJavaBinary(home)
        patchSystemLookup(home)
        return JavaRuntime(major, home, jli)
    }

    /**
     * Makes `bin/java` a symlink to the launcher. Software that starts another JVM itself (server
     * starters, Forge installers, plugins) runs `java.home/bin/java`; Android refuses to execute
     * the real binary from app storage, but follows a symlink into the native library directory.
     * The child inherits HOSTLET_JLI, so it starts the same runtime. The link is refreshed because
     * the native library directory changes with app updates.
     */
    private fun linkJavaBinary(home: File) {
        val launcher = File(context.applicationInfo.nativeLibraryDir, "libhostletlaunch.so").absolutePath
        val javaBin = File(home, "bin/java").toPath()
        val current = runCatching { Files.readSymbolicLink(javaBin).toString() }.getOrNull()
        if (current == launcher) return
        Files.deleteIfExists(javaBin)
        javaBin.parent.toFile().mkdirs()
        Files.createSymbolicLink(javaBin, Paths.get(launcher))
    }

    /**
     * Replaces the runtime's `libsyslookup.so` (Java 21+) with the app's, which also has the
     * functions Android's C library lacks (see native/syslookup). Checked at every start because
     * the app's copy changes with app updates.
     */
    private fun patchSystemLookup(home: File) {
        val own = File(context.applicationInfo.nativeLibraryDir, "libhostletsyslookup.so")
        val target = home.walkTopDown().maxDepth(3).firstOrNull { it.isFile && it.name == "libsyslookup.so" } ?: return
        if (!own.isFile || (target.length() == own.length() && target.readBytes().contentEquals(own.readBytes()))) return
        runCatching { own.copyTo(target, overwrite = true) }
    }

    /** Deletes runtime [major]; a server that needs it downloads it again at its next start. */
    suspend fun remove(major: Int) = installLock.withLock { withContext(Dispatchers.IO) { File(root, "jre$major").deleteRecursively() } }

    /** Bytes runtime [major] takes on the phone (0 when it is not installed). */
    fun size(major: Int): Long = File(root, "jre$major").takeIf { it.isDirectory }?.walkTopDown()?.filter { it.isFile }?.sumOf { it.length() } ?: 0

    /** Installs runtime [major] if missing and returns it. */
    suspend fun ensure(major: Int, progress: DownloadProgress = DownloadProgress { _, _ -> }): JavaRuntime =
        // One install at a time: two servers needing the same runtime must not write it twice.
        installed(major) ?: installLock.withLock { installed(major) ?: withContext(Dispatchers.IO) { install(major, progress) } }

    private val installLock = Mutex()

    private fun install(major: Int, progress: DownloadProgress): JavaRuntime {
        root.mkdirs()
        val tmp = File(root, "jre$major.tmp").apply { deleteRecursively() }
        val asset = "java/${archiveName(major)}"
        val packaged = runCatching { context.assets.openFd(asset).use { it.length } }.getOrNull()
        if (packaged != null) {
            // Progress counts the packed bytes read, like a download would.
            var done = 0L
            val counting = object : java.io.FilterInputStream(context.assets.open(asset)) {
                override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) { done += it; progress.onProgress(done, packaged) } }
            }
            counting.use { extractTarXz(it, tmp) }
        } else {
            val archive = File(context.cacheDir, "jre$major.tar.xz")
            download(downloadUrl(major), archive, progress)
            archive.inputStream().use { extractTarXz(it, tmp) }
            archive.delete()
        }
        File(tmp, ".complete").writeText(if (packaged != null) "packaged $asset" else downloadUrl(major))
        val home = File(root, "jre$major").apply { deleteRecursively() }
        if (!tmp.renameTo(home)) throw IOException("cannot move runtime into place")
        return installed(major) ?: throw IOException("runtime $major has no libjli.so")
    }

    private fun archiveName(major: Int): String {
        val arch = when (val abi = Build.SUPPORTED_ABIS.first()) {
            "arm64-v8a" -> "arm64"
            "x86_64" -> "x86_64"
            else -> throw IOException("unsupported ABI $abi")
        }
        return "jre$major-android-$arch.tar.xz"
    }

    // Prebuilt OpenJDK for Android (GPLv2 with Classpath Exception).
    private fun downloadUrl(major: Int): String =
        "https://github.com/AngelAuraMC/angelauramc-openjdk-build/releases/download/download_jre$major/${archiveName(major)}"

    companion object {
        fun findLibJli(home: File): File? =
            home.walkTopDown().maxDepth(5).firstOrNull { it.isFile && it.name == "libjli.so" }

        fun download(url: String, target: File, progress: DownloadProgress) {
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.instanceFollowRedirects = true
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            try {
                if (conn.responseCode !in 200..299) throw IOException("HTTP ${conn.responseCode} for $url")
                val total = conn.contentLengthLong
                target.parentFile?.mkdirs()
                conn.inputStream.use { input ->
                    target.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        var done = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            progress.onProgress(done, total)
                        }
                    }
                }
            } finally {
                conn.disconnect()
            }
        }

        /** Extracts a .tar.xz into [dest], refusing entries that would escape it. */
        fun extractTarXz(archive: File, dest: File) = archive.inputStream().use { extractTarXz(it, dest) }

        fun extractTarXz(archive: java.io.InputStream, dest: File) {
            dest.mkdirs()
            val base = dest.canonicalFile
            TarArchiveInputStream(XZInputStream(archive.buffered())).use { tar ->
                while (true) {
                    val entry = tar.nextEntry ?: break
                    val out = File(dest, entry.name).canonicalFile
                    if (!out.path.startsWith(base.path)) throw IOException("bad tar entry ${entry.name}")
                    when {
                        entry.isDirectory -> out.mkdirs()
                        entry.isSymbolicLink -> {
                            out.parentFile?.mkdirs()
                            val link = File(out.parentFile, entry.linkName).canonicalFile
                            if (!link.path.startsWith(base.path)) throw IOException("bad link ${entry.name}")
                            java.nio.file.Files.createSymbolicLink(out.toPath(), java.nio.file.Paths.get(entry.linkName))
                        }
                        else -> {
                            out.parentFile?.mkdirs()
                            out.outputStream().use { tar.copyTo(it) }
                            if (entry.mode and 0b001_001_001 != 0) out.setExecutable(true, false)
                        }
                    }
                }
            }
        }
    }
}
