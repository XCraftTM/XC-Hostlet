package dev.xcrafttm.hostlet.content

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** A plugin on market.pumpkinmc.org. */
@Serializable
data class MarketPlugin(
    val id: Long,
    val name: String = "",
    val version: String = "",
    @SerialName("api_version") val apiVersion: String? = null,
    val category: String = "",
    /** "free" or paid; only free ones can be installed from here. */
    val type: String = "free",
    val downloads: Long = 0,
    @SerialName("dev_name") val developer: String = "",
    @SerialName("preview_url") val icon: String? = null,
) {
    /** The file a plugin is stored as in the server's `plugins` folder. */
    val fileName: String get() = name.replace(Regex("[^A-Za-z0-9._-]+"), "_").ifBlank { "plugin-$id" } + ".wasm"
}

/** Pumpkin's plugin market: plugins are single `.wasm` files for the server's `plugins` folder. */
@Singleton
class PumpkinMarket @Inject constructor(private val http: HttpClient) {
    private val base = "https://market.pumpkinmc.org/api/v1/rest"

    suspend fun search(query: String, category: String? = null): List<MarketPlugin> =
        http.get("$base/plugins") {
            if (query.isNotBlank()) parameter("q", query.trim())
            if (!category.isNullOrBlank()) parameter("category", category)
            parameter("limit", 100)
        }.body()

    suspend fun download(plugin: MarketPlugin, folder: File): File = withContext(Dispatchers.IO) {
        folder.mkdirs()
        val target = File(folder, plugin.fileName)
        val tmp = File(folder, plugin.fileName + ".part")
        http.prepareGet("$base/plugins/${plugin.id}/download").execute { response ->
            if (!response.status.isSuccess()) throw IOException("HTTP ${response.status.value}")
            val channel = response.bodyAsChannel()
            tmp.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = channel.readAvailable(buf)
                    if (n < 0) break
                    if (n > 0) out.write(buf, 0, n)
                }
            }
        }
        target.delete()
        if (!tmp.renameTo(target)) throw IOException("cannot store ${plugin.fileName}")
        target
    }
}
