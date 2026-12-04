package dev.xcrafttm.hostlet.mcjars

import io.ktor.client.HttpClient
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.zip.ZipInputStream

/**
 * Runs a build's installation steps from mcjars.app inside a server directory: `download`,
 * `unzip` and `remove`. Steps of one group run concurrently, groups in order. URLs must be https
 * and every path must stay inside the server directory.
 */
class BuildInstaller(private val http: HttpClient) {

    interface Progress {
        /** A step started, e.g. "Downloading server.jar". */
        fun onStep(message: String) {}
        /** [done] of [total] steps are finished. */
        fun onSteps(done: Int, total: Int) {}
    }

    suspend fun install(build: Build, serverDir: File, progress: Progress = object : Progress {}) {
        serverDir.mkdirs()
        val groups = build.installation.ifEmpty { throw IOException("build ${build.name} has no installation") }
        val total = groups.sumOf { it.size }
        var done = 0
        progress.onSteps(0, total)
        for (group in groups) coroutineScope {
            group.map { step -> async { run(step, serverDir, progress) } }.awaitAll()
            done += group.size
            progress.onSteps(done, total)
        }
    }

    private suspend fun run(step: InstallStep, dir: File, progress: Progress) {
        when (step.type) {
            "download" -> {
                val url = step.url?.takeIf { it.startsWith("https://") } ?: throw IOException("download without https URL")
                val target = safe(dir, step.file ?: throw IOException("download without file"))
                progress.onStep("Downloading ${target.name}")
                download(url, target)
            }
            "unzip" -> {
                val zip = safe(dir, step.file ?: throw IOException("unzip without file"))
                val dest = safe(dir, step.location ?: ".")
                progress.onStep("Extracting ${zip.name}")
                withContext(Dispatchers.IO) { unzip(zip, dest) }
            }
            "remove" -> {
                val target = safe(dir, step.location ?: throw IOException("remove without location"))
                if (target.canonicalPath == dir.canonicalPath) throw IOException("refusing to remove the server folder")
                withContext(Dispatchers.IO) { target.deleteRecursively() }
            }
            else -> throw IOException("unknown install step ${step.type}")
        }
    }

    private suspend fun download(url: String, target: File) {
        target.parentFile?.mkdirs()
        val tmp = File(target.path + ".part")
        http.prepareGet(url).execute { response ->
            if (!response.status.isSuccess()) throw IOException("HTTP ${response.status.value} for $url")
            val channel = response.bodyAsChannel()
            withContext(Dispatchers.IO) {
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = channel.readAvailable(buf)
                        if (n < 0) break
                        if (n > 0) out.write(buf, 0, n)
                    }
                }
            }
        }
        if (!tmp.renameTo(target)) {
            target.delete()
            if (!tmp.renameTo(target)) throw IOException("cannot write ${target.name}")
        }
    }

    companion object {
        /** Resolves [path] inside [dir], refusing anything that escapes it. */
        fun safe(dir: File, path: String): File {
            val base = dir.canonicalFile
            val f = File(base, path).canonicalFile
            if (f != base && !f.path.startsWith(base.path + File.separator)) throw IOException("path escapes server folder: $path")
            return f
        }

        fun unzip(zip: File, dest: File) {
            ZipInputStream(zip.inputStream().buffered()).use { zis ->
                while (true) {
                    val e = zis.nextEntry ?: break
                    val out = safe(dest, e.name)
                    if (e.isDirectory) out.mkdirs() else {
                        out.parentFile?.mkdirs()
                        out.outputStream().use { zis.copyTo(it) }
                    }
                }
            }
        }
    }
}
