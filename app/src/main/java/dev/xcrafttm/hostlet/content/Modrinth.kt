package dev.xcrafttm.hostlet.content

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.prepareGet
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.io.IOException

@Serializable
data class Hit(
    @SerialName("project_id") val id: String,
    val slug: String = "",
    val title: String = "",
    val description: String = "",
    val author: String = "",
    @SerialName("icon_url") val icon: String? = null,
    val downloads: Long = 0,
)

@Serializable private data class SearchResult(val hits: List<Hit> = emptyList(), @SerialName("total_hits") val total: Int = 0)

@Serializable
data class VersionFile(val url: String, val filename: String, val primary: Boolean = false, val size: Long = 0, val hashes: Map<String, String> = emptyMap())

@Serializable
data class Dependency(@SerialName("project_id") val projectId: String? = null, @SerialName("dependency_type") val type: String = "")

@Serializable
data class ProjectVersion(
    val id: String,
    @SerialName("project_id") val projectId: String,
    val name: String = "",
    @SerialName("version_number") val number: String = "",
    @SerialName("date_published") val published: String = "",
    val files: List<VersionFile> = emptyList(),
    val dependencies: List<Dependency> = emptyList(),
    @SerialName("game_versions") val gameVersions: List<String> = emptyList(),
    val loaders: List<String> = emptyList(),
    val changelog: String? = null,
    @SerialName("version_type") val type: String = "release",
) {
    val file: VersionFile? get() = files.firstOrNull { it.primary } ?: files.firstOrNull()
}

@Serializable
data class Project(
    val id: String, val slug: String = "", val title: String = "", val description: String = "",
    @SerialName("icon_url") val icon: String? = null,
    /** Long description (Markdown). */
    val body: String = "",
    val downloads: Long = 0,
    val categories: List<String> = emptyList(),
    @SerialName("source_url") val source: String? = null,
)

@Serializable
data class Category(val name: String, @SerialName("project_type") val projectType: String = "", val header: String = "")

/** Client for https://modrinth.com (plugins, mods, datapacks). */
class Modrinth(private val http: HttpClient) {
    private val base = "https://api.modrinth.com/v2"

    private fun array(values: List<String>) = JsonArray(values.map(::JsonPrimitive)).toString()

    /** [type]: plugin, mod or datapack. Empty [loaders]/[gameVersion] don't filter. */
    suspend fun search(
        query: String, type: String, loaders: List<String>, gameVersion: String?,
        /** relevance, downloads, follows, newest or updated */
        sort: String = "relevance",
        /** Every category must match. */
        categories: List<String> = emptyList(),
        offset: Int = 0,
        /** Only projects that run on servers (for modpacks). */
        serverSide: Boolean = false,
    ): List<Hit> = searchPage(query, type, loaders, gameVersion, sort, categories, offset, serverSide).first

    /** Like [search], with the number of all hits: results come in pages of [PAGE]. */
    suspend fun searchPage(
        query: String, type: String, loaders: List<String>, gameVersion: String?, sort: String = "relevance",
        categories: List<String> = emptyList(), offset: Int = 0, serverSide: Boolean = false,
    ): Pair<List<Hit>, Int> {
        val facets = buildList {
            add(listOf("project_type:$type"))
            if (loaders.isNotEmpty() && type != "datapack") add(loaders.map { "categories:$it" })
            if (!gameVersion.isNullOrBlank()) add(listOf("versions:$gameVersion"))
            categories.forEach { add(listOf("categories:$it")) }
            if (serverSide) add(listOf("server_side:required", "server_side:optional"))
        }
        return http.get("$base/search") {
            parameter("query", query); parameter("limit", PAGE); parameter("offset", offset)
            parameter("index", sort)
            parameter("facets", JsonArray(facets.map { f -> JsonArray(f.map(::JsonPrimitive)) }).toString())
        }.body<SearchResult>().let { it.hits to it.total }
    }

    /** Versions of a project that fit, newest first. */
    suspend fun versions(projectId: String, loaders: List<String>, gameVersion: String?): List<ProjectVersion> =
        http.get("$base/project/$projectId/version") {
            if (loaders.isNotEmpty()) parameter("loaders", array(loaders))
            if (!gameVersion.isNullOrBlank()) parameter("game_versions", array(listOf(gameVersion)))
        }.body()

    suspend fun project(id: String): Project = http.get("$base/project/$id").body()

    companion object {
        /** Search results per page. */
        const val PAGE = 20
        val json = Json { ignoreUnknownKeys = true }

        private val VARIANT = Regex("[-+_ ](paper|spigot|bukkit|purpur|folia|fabric|forge|neoforge|quilt|velocity|bungeecord|waterfall)$", RegexOption.IGNORE_CASE)

        /** A version number without the platform a variant is for: "5.30-paper" and "5.30-spigot" are one release. */
        fun release(number: String): String = VARIANT.replace(number.trim(), "")

        /** How well [version] fits a server whose loaders are [loaders], most specific first (lower is better). */
        fun rank(version: ProjectVersion, loaders: List<String>): Int =
            version.loaders.map { loaders.indexOf(it.lowercase()) }.filter { it >= 0 }.minOrNull() ?: Int.MAX_VALUE

        /**
         * The version to install from [versions] (newest first): the newest release, and of its
         * variants the one built for the server's own platform. Many plugins publish a Paper and a
         * Spigot build of the same release; a Paper server should get the Paper one.
         */
        fun preferred(versions: List<ProjectVersion>, loaders: List<String>): ProjectVersion? {
            val newest = versions.firstOrNull() ?: return null
            return versions.filter { release(it.number) == release(newest.number) }.minByOrNull { rank(it, loaders) } ?: newest
        }

        /** [versions] with the variants of each release ordered by how well they fit the server. */
        fun ordered(versions: List<ProjectVersion>, loaders: List<String>): List<ProjectVersion> {
            val order = versions.map { release(it.number) }.distinct()
            return versions.sortedWith(compareBy({ order.indexOf(release(it.number)) }, { rank(it, loaders) }))
        }
    }

    /** Content categories (adventure, economy, ...), without loaders and other tag groups. */
    suspend fun categories(): List<String> =
        http.get("$base/tag/category").body<List<Category>>().filter { it.projectType == "mod" && it.header == "categories" }.map { it.name }.distinct()

    suspend fun projects(ids: Collection<String>): List<Project> =
        if (ids.isEmpty()) emptyList() else http.get("$base/projects") { parameter("ids", array(ids.toList())) }.body()

    /** Which versions the files with these SHA-1 hashes are. */
    suspend fun identify(sha1: Collection<String>): Map<String, ProjectVersion> =
        if (sha1.isEmpty()) emptyMap() else http.post("$base/version_files") {
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject { put("hashes", JsonArray(sha1.map(::JsonPrimitive))); put("algorithm", "sha1") }.toString())
        }.body()

    /** The newest fitting version for each file (by SHA-1). */
    suspend fun latest(sha1: Collection<String>, loaders: List<String>, gameVersion: String?): Map<String, ProjectVersion> =
        if (sha1.isEmpty()) emptyMap() else runCatching {
            http.post("$base/version_files/update") {
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject {
                    put("hashes", JsonArray(sha1.map(::JsonPrimitive))); put("algorithm", "sha1")
                    put("loaders", JsonArray(loaders.map(::JsonPrimitive)))
                    put("game_versions", JsonArray(listOfNotNull(gameVersion?.takeIf { it.isNotBlank() }).map(::JsonPrimitive)))
                }.toString())
            }.body<Map<String, ProjectVersion>>()
        }.getOrDefault(emptyMap())

    suspend fun download(file: VersionFile, dir: File): File {
        require(file.url.startsWith("https://")) { "not an https download" }
        val name = File(file.filename).name
        dir.mkdirs()
        val target = File(dir, name)
        val tmp = File(dir, "$name.part")
        http.prepareGet(file.url).execute { response ->
            if (!response.status.isSuccess()) throw IOException("HTTP ${response.status.value}")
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
        target.delete()
        if (!tmp.renameTo(target)) throw IOException("cannot write $name")
        return target
    }

}
