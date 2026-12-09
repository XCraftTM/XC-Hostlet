package dev.xcrafttm.hostlet.runtime

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.tukaani.xz.XZInputStream
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.nio.file.Paths
import java.security.MessageDigest

/** A runtime made of packages: its folder (what the packages call their prefix) and its version. */
data class PackagedRuntime(val name: String, val version: String, val prefix: File) {
    val bin: File get() = File(prefix, "bin")
    val lib: File get() = File(prefix, "lib")
}

/**
 * Runtimes other than Java (Node.js, Python) come as packages built for Android by the Termux
 * project. A runtime is one package and everything it depends on, unpacked into a folder of its
 * own. The package list and each package's checksum come from Termux's repository; a package
 * whose checksum does not match is not installed.
 *
 * The programs in such a folder cannot be executed directly (Android only executes what comes
 * with an app); they are started through the system's program loader, see native/exec.
 */
class PackagedRuntimes(private val root: File, private val cache: File) {
    /** [depends]: each entry lists the packages of which one is enough ("nodejs | nodejs-lts"). */
    private data class Package(val name: String, val version: String, val depends: List<List<String>>, val file: String, val sha256: String, val size: Long)

    private val lock = Mutex()
    private var index: Map<String, Package>? = null

    private fun dir(name: String) = File(root, name)

    fun installed(name: String): PackagedRuntime? {
        val marker = File(dir(name), MARKER)
        if (!marker.isFile) return null
        return PackagedRuntime(name, marker.readText().trim(), File(dir(name), "usr"))
    }

    suspend fun remove(name: String) = lock.withLock { withContext(Dispatchers.IO) { dir(name).deleteRecursively() } }

    fun size(name: String): Long = dir(name).takeIf { it.isDirectory }?.walkTopDown()?.filter { it.isFile }?.sumOf { it.length() } ?: 0

    /** The version the repository offers of [name] right now. */
    suspend fun latest(name: String): String? = withContext(Dispatchers.IO) { runCatching { index(refresh = true)[name]?.version }.getOrNull() }

    /**
     * Installs the runtime [name] (a package name such as `nodejs-lts` or `python`) with [extra]
     * packages unless it is there; [fresh] replaces it with what the repository offers now.
     */
    suspend fun ensure(
        name: String, extra: List<String> = emptyList(), fresh: Boolean = false,
        /** Files (below the prefix) an installed runtime must have, or it is installed again. */
        needs: List<String> = emptyList(),
        progress: DownloadProgress = DownloadProgress { _, _ -> },
    ): PackagedRuntime =
        lock.withLock {
            installed(name)?.takeIf { r -> !fresh && needs.all { File(r.prefix, it).exists() } } ?: withContext(Dispatchers.IO) { install(name, extra, progress) }
        }

    private fun index(refresh: Boolean = false): Map<String, Package> {
        index?.takeIf { !refresh }?.let { return it }
        val file = File(cache, "packages-index")
        JavaRuntimes.download("$REPOSITORY/dists/stable/main/binary-$ARCH/Packages", file, DownloadProgress { _, _ -> })
        val map = HashMap<String, Package>()
        val fields = HashMap<String, String>()
        fun flush() {
            val name = fields["Package"]
            if (name != null) {
                val depends = (fields["Depends"].orEmpty() + "," + fields["Pre-Depends"].orEmpty()).split(',')
                    // "libfoo (>= 1.2) | libbar": the choices, without versions.
                    .map { choice -> choice.split('|').mapNotNull { it.trim().substringBefore(' ').substringBefore(':').takeIf(String::isNotEmpty) } }
                    .filter { it.isNotEmpty() }
                map[name] = Package(name, fields["Version"].orEmpty(), depends, fields["Filename"].orEmpty(), fields["SHA256"].orEmpty(), fields["Size"]?.toLongOrNull() ?: 0)
            }
            fields.clear()
        }
        file.bufferedReader().useLines { lines ->
            lines.forEach { line ->
                when {
                    line.isEmpty() -> flush()
                    line[0] == ' ' || line[0] == '\t' -> Unit
                    else -> { val i = line.indexOf(": "); if (i > 0) fields[line.substring(0, i)] = line.substring(i + 2) }
                }
            }
        }
        flush()
        file.delete()
        if (map.isEmpty()) throw IOException("the package list is empty")
        index = map
        return map
    }

    private fun install(name: String, extra: List<String>, progress: DownloadProgress): PackagedRuntime {
        val all = index(refresh = true)
        val wanted = LinkedHashSet<String>()
        val todo = ArrayDeque(listOf(name) + extra)
        while (todo.isNotEmpty()) {
            val p = todo.removeFirst()
            if (p in wanted) continue
            val pkg = all[p] ?: throw IOException("package $p is not in the repository")
            wanted += p
            // Of several choices: one that is being installed anyway, else the first that exists.
            val roots = setOf(name) + extra
            todo += pkg.depends.mapNotNull { choices -> choices.firstOrNull { it in wanted || it in roots } ?: choices.firstOrNull { it in all } }
        }
        val packages = wanted.map { all.getValue(it) }
        val total = packages.sumOf { it.size }
        var before = 0L

        val tmp = File(root, "$name.tmp").apply { deleteRecursively(); mkdirs() }
        val prefix = File(tmp, "usr").apply { mkdirs() }
        for (pkg in packages) {
            val deb = File(cache, "pkg-${pkg.name}.deb")
            JavaRuntimes.download("$REPOSITORY/${pkg.file}", deb, DownloadProgress { done, _ -> progress.onProgress(before + done, total) })
            if (pkg.sha256.isNotEmpty() && sha256(deb) != pkg.sha256.lowercase()) { deb.delete(); throw IOException("package ${pkg.name} is damaged (checksum)") }
            deb.inputStream().buffered().use { unpack(it, prefix, pkg.name) }
            deb.delete()
            before += pkg.size
        }
        File(prefix, "tmp").mkdirs()
        // The packages expect a shell of their own (Node.js starts commands with "<prefix>/bin/sh"): the system's.
        val shell = File(prefix, "bin/sh")
        if (!Files.exists(shell.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)) { shell.parentFile?.mkdirs(); Files.createSymbolicLink(shell.toPath(), Paths.get("/system/bin/sh")) }
        File(tmp, MARKER).writeText(all.getValue(name).version)
        val target = dir(name).apply { deleteRecursively() }
        if (!tmp.renameTo(target)) throw IOException("cannot move the runtime into place")
        return installed(name) ?: throw IOException("the runtime $name is incomplete")
    }

    /** A .deb is an `ar` archive; its member `data.tar.xz` holds the files. */
    private fun unpack(deb: InputStream, prefix: File, name: String) {
        val input = DataInputStream(deb)
        val magic = ByteArray(8).also(input::readFully)
        if (String(magic, Charsets.US_ASCII) != "!<arch>\n") throw IOException("package $name is not a .deb")
        while (true) {
            val header = ByteArray(60)
            // The archive simply ends after its last member.
            if (runCatching { input.readFully(header) }.isFailure) break
            val member = String(header, 0, 16, Charsets.US_ASCII).trim().trimEnd('/')
            val size = String(header, 48, 10, Charsets.US_ASCII).trim().toLong()
            if (member.startsWith("data.tar")) {
                if (!member.endsWith(".xz")) throw IOException("package $name uses a compression this app does not read ($member)")
                extract(TarArchiveInputStream(XZInputStream(Bounded(input, size))), prefix)
                return
            }
            var left = size + (size and 1)
            while (left > 0) { val n = input.skip(left); if (n <= 0) { input.readByte(); left-- } else left -= n }
        }
        throw IOException("package $name has no files")
    }

    /** Unpacks what lies below the packages' own install folder into [prefix]. */
    private fun extract(tar: TarArchiveInputStream, prefix: File) {
        val base = prefix.canonicalFile
        val inside = PACKAGED.trimStart('/') + "/"
        while (true) {
            val entry = tar.nextEntry ?: break
            val path = entry.name.removePrefix("./").trimStart('/')
            if (!path.startsWith(inside)) continue
            val relative = path.removePrefix(inside).trimEnd('/')
            if (relative.isEmpty()) continue
            val out = File(base, relative).let { File(it.parentFile!!.canonicalFile, it.name) }
            if (!out.path.startsWith(base.path + File.separator)) throw IOException("bad package entry ${entry.name}")
            when {
                entry.isDirectory -> out.mkdirs()
                entry.isSymbolicLink -> {
                    out.parentFile?.mkdirs()
                    // Links that name the original install folder point into ours. They are made
                    // relative: the folder is renamed once everything is unpacked.
                    val target = if (entry.linkName.startsWith(PACKAGED)) {
                        out.parentFile!!.toPath().relativize(File(base, entry.linkName.removePrefix(PACKAGED).trimStart('/')).toPath()).toString()
                    } else entry.linkName
                    Files.deleteIfExists(out.toPath())
                    Files.createSymbolicLink(out.toPath(), Paths.get(target))
                }
                entry.isLink -> {
                    // A second name of a file unpacked before.
                    val source = File(base, entry.linkName.removePrefix("./").trimStart('/').removePrefix(inside))
                    out.parentFile?.mkdirs()
                    if (source.isFile) source.copyTo(out, overwrite = true)
                }
                else -> {
                    out.parentFile?.mkdirs()
                    Files.deleteIfExists(out.toPath())
                    out.outputStream().use { tar.copyTo(it) }
                    if (entry.mode and 0b001_001_001 != 0) out.setExecutable(true, false)
                }
            }
        }
    }

    /** Reads at most [left] bytes of [input] and leaves it open. */
    private class Bounded(private val input: InputStream, private var left: Long) : InputStream() {
        override fun read(): Int = if (left <= 0) -1 else input.read().also { if (it >= 0) left-- }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (left <= 0) return -1
            val n = input.read(b, off, minOf(len.toLong(), left).toInt())
            if (n > 0) left -= n
            return n
        }
    }

    private fun sha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) { val n = input.read(buf); if (n < 0) break; md.update(buf, 0, n) }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val REPOSITORY = "https://packages.termux.dev/apt/termux-main"
        const val ARCH = "aarch64"
        /** Says a runtime is complete. Its name changes when runtimes unpacked by older versions must be replaced. */
        private const val MARKER = ".complete2"
        /** Where the packages believe they are installed. */
        const val PACKAGED = "/data/data/com.termux/files/usr"
    }
}
