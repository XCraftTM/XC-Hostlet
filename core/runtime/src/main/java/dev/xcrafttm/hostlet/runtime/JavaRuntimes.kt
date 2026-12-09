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
        var source = "packaged $asset"
        if (packaged != null) {
            // Progress counts the packed bytes read, like a download would.
            var done = 0L
            val counting = object : java.io.FilterInputStream(context.assets.open(asset)) {
                override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) { done += it; progress.onProgress(done, packaged) } }
            }
            counting.use { extractTarXz(it, tmp) }
        } else {
            val archive = File(context.cacheDir, "jre$major.tar.xz")
            source = fetchVerified(major, archive, progress)
            try {
                archive.inputStream().use { extractTarXz(it, tmp) }
            } finally {
                archive.delete()
            }
        }
        File(tmp, ".complete").writeText(source)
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

    /**
     * Downloads runtime [major] and checks it against the pinned SHA-256, so only the exact files
     * this version of the app was tested with are ever unpacked and run. The project's own mirror
     * comes first (its files never change); the original publisher is the fallback. Returns the
     * address used.
     */
    private fun fetchVerified(major: Int, archive: File, progress: DownloadProgress): String {
        val name = archiveName(major)
        val expected = CHECKSUMS[name] ?: throw IOException("no checksum known for $name")
        var failure: Exception? = null
        for (url in listOf("$MIRROR/$name", "$UPSTREAM/download_jre$major/$name")) {
            try {
                download(url, archive, progress)
                val actual = sha256(archive)
                if (actual == expected) return url
                failure = IOException("Java $major from ${URL(url).host} does not match its checksum (expected $expected, got $actual)")
            } catch (e: IOException) {
                // Keep a checksum failure: it says more than "not found" from the other address.
                if (failure == null || failure.message?.contains("checksum") != true) failure = e
            }
            archive.delete()
        }
        throw failure ?: IOException("cannot download Java $major")
    }

    companion object {
        // Prebuilt OpenJDK for Android (GPLv2 with Classpath Exception) by AngelAuraMC; the mirror
        // holds unmodified copies (release "runtimes-1" of this project).
        private const val MIRROR = "https://github.com/XCraftTM/XC-Hostlet/releases/download/runtimes-1"
        private const val UPSTREAM = "https://github.com/AngelAuraMC/angelauramc-openjdk-build/releases/download"

        /** SHA-256 of every runtime archive; the same list as runtimes/checksums.sha256. */
        private val CHECKSUMS = mapOf(
            "jre8-android-arm64.tar.xz" to "9a59124d9791957d55c68be664ab76831f336cf2e1e1cd4414220c6fdbf0e06d",
            "jre17-android-arm64.tar.xz" to "e162c860fe05ee4a4e4af7606437419879f6c748386a7b09fa77d10db6a64091",
            "jre21-android-arm64.tar.xz" to "8d41ec401ee59f7722df60ed991f81ad146e130452804bfdd8a05d3436f7bbfe",
            "jre25-android-arm64.tar.xz" to "d3eb7afe2240c26728a1bb440502c5f18ac3883e932d202dd7f0c9bcbbce4c37",
        )

        fun sha256(file: File): String {
            val digest = java.security.MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buf = ByteArray(64 * 1024)
                while (true) { val n = input.read(buf); if (n < 0) break; digest.update(buf, 0, n) }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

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
