package dev.xcrafttm.hostlet.mcjars

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Client for https://mcjars.app (server software, versions and builds with install steps). */
class McJarsClient(private val http: HttpClient, private val base: String = "https://mcjars.app") {

    /** Software types by category (`recommended`, `established`, …) and id (`PAPER`, …). */
    suspend fun types(): Map<String, Map<String, SoftwareType>> =
        http.get("$base/api/v2/types").body<TypesResponse>().types

    /** Every version of [type] with its Java version and newest build, by version id. */
    suspend fun versions(type: String): Map<String, VersionInfo> =
        http.get("$base/api/v2/builds/${type.uppercase().encodeURLPathPart()}").body<VersionsResponse>().builds

    /** Builds of one version, newest first. */
    suspend fun builds(type: String, version: String): List<Build> =
        http.get("$base/api/v2/builds/${type.uppercase().encodeURLPathPart()}/${version.encodeURLPathPart()}")
            .body<BuildsResponse>().builds

    /** The newest release version of [type] (by its newest build's date). */
    suspend fun latestRelease(type: String): Pair<String, VersionInfo>? =
        versions(type).entries.filter { it.value.type == "RELEASE" }
            .maxByOrNull { it.value.latest.created ?: "" }?.toPair()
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
)

@Serializable
data class VersionInfo(
    val type: String,
    val supported: Boolean = true,
    val java: Int = 21,
    val builds: Int = 0,
    val created: String? = null,
    val latest: Build,
)

@Serializable
data class Build(
    val id: Long,
    val type: String,
    val name: String,
    val versionId: String? = null,
    val projectVersionId: String? = null,
    val experimental: Boolean = false,
    val jarUrl: String? = null,
    val jarSize: Long? = null,
    val zipUrl: String? = null,
    val zipSize: Long? = null,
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
@Serializable private data class VersionsResponse(val builds: Map<String, VersionInfo>)
@Serializable private data class BuildsResponse(val builds: List<Build>)
