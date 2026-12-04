package dev.xcrafttm.hostlet.mcjars

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.http.encodeURLPathPart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Client for https://mcjars.app: server software, versions and builds with install steps.
 * Same endpoints and cache times as the Calagopus Minecraft Server Manager extension.
 */
class McJarsClient(private val http: HttpClient, private val base: String = "https://mcjars.app") {
    private val cache = HashMap<String, Pair<Long, Any>>()
    private val lock = Mutex()

    @Suppress("UNCHECKED_CAST")
    private suspend fun <T : Any> cached(key: String, ttlMs: Long, load: suspend () -> T): T {
        lock.withLock { cache[key]?.let { (at, v) -> if (System.currentTimeMillis() - at < ttlMs) return v as T } }
        val value = load()
        lock.withLock { cache[key] = System.currentTimeMillis() to value }
        return value
    }

    /** Software types by category (`recommended`, `established`, …) and id (`PAPER`, …). */
    suspend fun types(): Map<String, Map<String, SoftwareType>> = cached("types", HOUR) {
        http.get("$base/api/v2/types").body<TypesResponse>().types
    }

    /** One page of versions of [type], newest first. */
    suspend fun versionPage(type: String, page: Int, search: String = "", perPage: Int = 24): Page<Version> =
        cached("versions:$type:$page:$perPage:$search", 15 * MINUTE) {
            http.get("$base/api/v3/builds/types/${type.uppercase().encodeURLPathPart()}/versions") {
                parameter("page", page.coerceAtLeast(1)); parameter("per_page", perPage); parameter("search", search)
            }.body<VersionsV3>().versions
        }

    /**
     * Versions of [type], newest first; with [releasesOnly] snapshots are dropped (mcjars can't
     * filter by type, so all pages are read, like the extension does).
     */
    suspend fun versions(type: String, search: String = "", releasesOnly: Boolean = false): List<Version> {
        val all = mutableListOf<Version>()
        for (page in 1..20) {
            val p = versionPage(type, page, search, 100)
            all += p.data
            if (p.data.size < 100 || page * 100 >= p.total) break
        }
        return if (releasesOnly) all.filter { it.type == "RELEASE" } else all
    }

    /** Builds of one version, newest first. */
    suspend fun builds(type: String, version: String): List<Build> = cached("builds:$type:$version", 10 * MINUTE) {
        http.get("$base/api/v3/builds/types/${type.uppercase().encodeURLPathPart()}/versions/${version.encodeURLPathPart()}") {
            parameter("page", 1); parameter("per_page", 100)
        }.body<BuildsV3>().builds.data
    }

    /** The newest release version of [type]. */
    suspend fun latestRelease(type: String): Version? =
        versions(type, releasesOnly = true).maxByOrNull { it.latest?.created ?: it.created ?: "" }

    /** A version of [type] by id. */
    suspend fun version(type: String, id: String): Version? =
        versionPage(type, 1, id, 100).data.firstOrNull { it.id == id } ?: versions(type).firstOrNull { it.id == id }

    private companion object {
        const val MINUTE = 60_000L
        const val HOUR = 60 * MINUTE
    }
}

@Serializable
data class SoftwareType(
    val name: String,
    val icon: String? = null,
    val color: String? = null,
    val homepage: String? = null,
    val description: String? = null,
    val deprecated: Boolean = false,
    val experimental: Boolean = false,
    val categories: List<String> = emptyList(),
    val compatibility: List<String> = emptyList(),
    val builds: Int = 0,
    val versions: VersionCounts = VersionCounts(),
)

@Serializable
data class VersionCounts(val minecraft: Int = 0, val project: Int = 0)

@Serializable
data class Page<T>(val total: Int = 0, @SerialName("per_page") val perPage: Int = 0, val page: Int = 1, val data: List<T> = emptyList())

@Serializable
data class Version(
    val id: String,
    val type: String,
    val supported: Boolean = true,
    val java: Int = 21,
    val builds: Int = 0,
    val created: String? = null,
    val latest: Build? = null,
)

@Serializable
data class Build(
    val uuid: String,
    val type: String,
    val name: String,
    @SerialName("version_id") val versionId: String? = null,
    @SerialName("project_version_id") val projectVersionId: String? = null,
    val experimental: Boolean = false,
    val java: Int? = null,
    val installation: List<List<InstallStep>> = emptyList(),
    val changes: List<String> = emptyList(),
    val created: String? = null,
)

/** One install step; steps of one group may run concurrently, groups run in order. */
@Serializable
data class InstallStep(
    val type: String,
    val url: String? = null,
    val file: String? = null,
    val size: Long? = null,
    val location: String? = null,
)

@Serializable private data class TypesResponse(val types: Map<String, Map<String, SoftwareType>>)
@Serializable private data class VersionsV3(val versions: Page<Version>)
@Serializable private data class BuildsV3(val builds: Page<Build>)
