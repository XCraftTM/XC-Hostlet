package dev.xcrafttm.hostlet.servers

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Pumpkin's official builds for Android, from its releases on GitHub. They are downloaded when a
 * server needs them and kept once per version in the app's files, so Pumpkin can be updated or
 * set back without updating the app.
 */
@Singleton
class PumpkinBuilds @Inject constructor(
    @ApplicationContext private val context: Context,
    private val http: HttpClient,
) {
    @Serializable private data class Asset(val name: String, @SerialName("browser_download_url") val url: String, val size: Long = 0, @SerialName("updated_at") val updated: String = "")
    @Serializable private data class Release(@SerialName("tag_name") val tag: String, val prerelease: Boolean = false, @SerialName("published_at") val published: String = "", val assets: List<Asset> = emptyList())

    /** One build that can be installed. */
    data class Build(val tag: String, val stable: Boolean, val published: String, val size: Long, internal val url: String, internal val checksums: String?) {
        /** "0.2.2+26.3-26.60" serves Minecraft 26.3; development builds do not say. */
        val minecraft: String? get() = tag.substringAfter('+', "").substringBefore('-').takeIf { it.isNotEmpty() }
    }

    private var cached: List<Build>? = null

    /** Builds that exist for this kind of device, releases first (newest first), then development builds. */
    suspend fun builds(refresh: Boolean = false): List<Build> {
        cached?.takeIf { !refresh }?.let { return it }
        val list = http.get("https://api.github.com/repos/Pumpkin-MC/Pumpkin/releases?per_page=30").body<List<Release>>().mapNotNull { r ->
            val asset = r.assets.firstOrNull { it.name == ASSET } ?: return@mapNotNull null
            // Development builds keep their tag and replace the file: its date is the build's.
            Build(r.tag, !r.prerelease, asset.updated.ifBlank { r.published }.take(10), asset.size, asset.url, r.assets.firstOrNull { it.name == "checksums.sha256" }?.url)
        }.sortedWith(compareByDescending<Build> { it.stable }.thenByDescending { it.published })
        cached = list
        return list
    }

    /** The build a server asks for: its exact tag, the release an older entry ("0.2.2") meant, else the newest release. */
    suspend fun resolve(wanted: String): Build {
        val all = builds()
        return all.firstOrNull { it.tag == wanted } ?: all.firstOrNull { wanted.isNotBlank() && it.tag.startsWith("$wanted+") }
            ?: all.firstOrNull { it.stable } ?: all.firstOrNull() ?: throw IOException("no Pumpkin build for Android found")
    }

    fun binary(tag: String) = File(context.filesDir, "pumpkin/${tag.replace(Regex("[^A-Za-z0-9._+-]"), "_")}/pumpkin")

    /** Downloads [build] unless it is there already (development builds are fetched anew when [fresh]). */
    suspend fun ensure(build: Build, fresh: Boolean = false, progress: (Long, Long) -> Unit = { _, _ -> }): File = withContext(Dispatchers.IO) {
        val target = binary(build.tag)
        if (target.isFile && target.length() > 0 && !(fresh && !build.stable)) return@withContext target
        target.parentFile?.mkdirs()
        val tmp = File(target.path + ".part")
        val md = MessageDigest.getInstance("SHA-256")
        http.prepareGet(build.url).execute { response ->
            if (!response.status.isSuccess()) throw IOException("HTTP ${response.status.value}")
            val channel = response.bodyAsChannel()
            tmp.outputStream().use { out ->
                val buf = ByteArray(256 * 1024)
                var done = 0L
                while (true) {
                    val n = channel.readAvailable(buf)
                    if (n < 0) break
                    if (n == 0) continue
                    out.write(buf, 0, n); md.update(buf, 0, n)
                    done += n
                    progress(done, build.size)
                }
            }
        }
        // Releases publish their checksums; a download that does not match is not kept.
        val sum = md.digest().joinToString("") { "%02x".format(it) }
        val expected = build.checksums?.let { url ->
            runCatching { http.get(url).bodyAsText().lineSequence().firstOrNull { it.trim().endsWith(ASSET) }?.trim()?.substringBefore(' ')?.lowercase() }.getOrNull()
        }
        if (expected != null && expected != sum) { tmp.delete(); throw IOException("the Pumpkin download is damaged (checksum)") }
        if (!tmp.renameTo(target)) { target.delete(); check(tmp.renameTo(target)) { "cannot store Pumpkin" } }
        target
    }

    /** Removes downloaded builds no server uses any more. */
    fun prune(used: Set<String>) {
        val keep = used.map { binary(it).parentFile?.name }.toSet()
        File(context.filesDir, "pumpkin").listFiles().orEmpty().filter { it.name !in keep }.forEach { it.deleteRecursively() }
    }

    companion object {
        const val ASSET = "pumpkin-aarch64-android"
    }
}
