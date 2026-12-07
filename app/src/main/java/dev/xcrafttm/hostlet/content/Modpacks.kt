package dev.xcrafttm.hostlet.content

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.util.zip.ZipFile

/** `modrinth.index.json` of a `.mrpack`. */
@Serializable
data class PackIndex(
    val name: String = "",
    val files: List<PackFile> = emptyList(),
    /** `minecraft` plus one loader: `fabric-loader`, `quilt-loader`, `forge` or `neoforge`. */
    val dependencies: Map<String, String> = emptyMap(),
) {
    val minecraft: String? get() = dependencies["minecraft"]

    /** The server software (mcjars id) and loader version this pack needs. */
    val loader: Pair<String, String>?
        get() = LOADERS.firstNotNullOfOrNull { (key, software) -> dependencies[key]?.let { software to it } }
}

/** Loader keys of the mrpack format and the server software (mcjars id) that runs them. */
private val LOADERS = listOf("fabric-loader" to "FABRIC", "quilt-loader" to "QUILT", "neoforge" to "NEOFORGE", "forge" to "FORGE")

@Serializable
data class PackFile(val path: String, val downloads: List<String> = emptyList(), val env: Map<String, String> = emptyMap(), val fileSize: Long = 0)

/** Modrinth modpacks (`.mrpack`): the mods a pack lists plus its config files, for the server side. */
class Modpacks(private val context: Context, private val modrinth: Modrinth) {
    private val json = Json { ignoreUnknownKeys = true }

    /** Downloads the pack file of [version] (cached). */
    suspend fun fetch(version: ProjectVersion): File {
        val file = version.files.firstOrNull { it.filename.endsWith(".mrpack") } ?: throw IOException("this version has no .mrpack file")
        val dir = File(context.cacheDir, "modpacks/${version.id}")
        File(dir, File(file.filename).name).takeIf { it.isFile && it.length() == file.size }?.let { return it }
        return modrinth.download(file, dir)
    }

    suspend fun index(pack: File): PackIndex = withContext(Dispatchers.IO) {
        ZipFile(pack).use { zip ->
            val entry = zip.getEntry("modrinth.index.json") ?: throw IOException("not a Modrinth modpack")
            json.decodeFromString<PackIndex>(zip.getInputStream(entry).bufferedReader().readText())
        }
    }

    /**
     * Puts the pack into the server folder [dir]: every file the server side needs is downloaded,
     * then the pack's own files (`overrides`, `server-overrides`) are copied over.
     */
    suspend fun apply(pack: File, dir: File, progress: (done: Int, total: Int, name: String) -> Unit) {
        val index = index(pack)
        val root = dir.canonicalFile
        fun target(path: String): File {
            val f = File(root, path).canonicalFile
            if (!f.path.startsWith(root.path + File.separator)) throw IOException("the pack writes outside the server folder: $path")
            return f
        }
        val files = index.files.filter { it.env["server"] != "unsupported" }
        files.forEachIndexed { i, f ->
            val out = target(f.path)
            progress(i, files.size, out.name)
            if (out.isFile && (f.fileSize == 0L || out.length() == f.fileSize)) return@forEachIndexed
            val url = f.downloads.firstOrNull { u -> ALLOWED.any { u.startsWith("https://$it/") } } ?: throw IOException("no allowed download for ${f.path}")
            val got = modrinth.download(VersionFile(url, out.name), out.parentFile ?: root)
            if (got != out) got.renameTo(out)
        }
        progress(files.size, files.size, "")
        withContext(Dispatchers.IO) {
            ZipFile(pack).use { zip ->
                // server-overrides win over overrides.
                for (prefix in listOf("overrides/", "server-overrides/")) {
                    for (e in zip.entries()) {
                        if (e.isDirectory || !e.name.startsWith(prefix)) continue
                        val out = target(e.name.removePrefix(prefix))
                        out.parentFile?.mkdirs()
                        zip.getInputStream(e).use { input -> out.outputStream().use { input.copyTo(it) } }
                    }
                }
            }
        }
    }

    private companion object {
        /** The hosts the mrpack format allows. */
        val ALLOWED = listOf("cdn.modrinth.com", "github.com", "raw.githubusercontent.com", "gitlab.com")
    }
}
