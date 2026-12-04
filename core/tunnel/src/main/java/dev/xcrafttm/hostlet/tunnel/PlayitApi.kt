package dev.xcrafttm.hostlet.tunnel

import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.IOException

/** A playit.gg API answer that wasn't "success" (e.g. "fail" with a reason, or "error"). */
class PlayitApiException(val status: String, val detail: String) : IOException("playit.gg: $status $detail")

/**
 * The part of playit.gg's HTTP API the app needs (same endpoints as the official agent):
 * claiming an agent into the user's account and managing its tunnels.
 */
class PlayitApi(private val http: HttpClient, val base: String = "https://api.playit.gg") {
    private val json = Json { ignoreUnknownKeys = true }

    private suspend fun call(path: String, body: JsonElement, secret: String? = null): JsonElement {
        val response = http.post("$base$path") {
            contentType(ContentType.Application.Json)
            secret?.let { header("Authorization", "Agent-Key $it") }
            setBody(body.toString())
        }
        val obj = json.parseToJsonElement(response.bodyAsText()).jsonObject
        val status = obj["status"]?.jsonPrimitive?.content ?: "unknown"
        val data = obj["data"] ?: JsonNull
        if (status != "success") throw PlayitApiException(status, data.toString())
        return data
    }

    /** Registers [code] for claiming; returns WaitingForUserVisit, WaitingForUser, UserAccepted or UserRejected. */
    suspend fun claimSetup(code: String, version: String): String =
        call("/claim/setup", buildJsonObject {
            put("code", code); put("agent_type", "self-managed"); put("version", version)
        }).jsonPrimitive.content

    /** The agent's secret key once the user accepted the claim. */
    suspend fun claimExchange(code: String): String =
        call("/claim/exchange", buildJsonObject { put("code", code) }).jsonObject.getValue("secret_key").jsonPrimitive.content

    suspend fun agentId(secret: String): String =
        call("/v1/agents/rundata", JsonObject(emptyMap()), secret).jsonObject.getValue("agent_id").jsonPrimitive.content

    /** Creates a Minecraft Java tunnel to 127.0.0.1:[localPort] on this agent; returns its id. */
    suspend fun createMinecraftTunnel(secret: String, agentId: String, localPort: Int, name: String): String =
        call("/v1/tunnels/create", buildJsonObject {
            put("ports", buildJsonObject { put("type", "tunnel-type"); put("details", "minecraft-java") })
            put("origin", buildJsonObject {
                put("type", "agent")
                put("data", buildJsonObject {
                    put("agent_id", agentId)
                    put("config", buildJsonObject {
                        put("fields", buildJsonArray {
                            add(buildJsonObject { put("name", "local_ip"); put("value", "127.0.0.1") })
                            add(buildJsonObject { put("name", "local_port"); put("value", localPort.toString()) })
                        })
                    })
                })
            })
            put("enabled", true)
            put("alloc", JsonNull)
            put("name", name)
            put("firewall_id", JsonNull)
        }, secret).jsonObject.getValue("id").jsonPrimitive.content

    suspend fun deleteTunnel(secret: String, tunnelId: String) {
        call("/tunnels/delete", buildJsonObject { put("tunnel_id", tunnelId) }, secret)
    }

    /** Points an existing tunnel at another local port. */
    suspend fun setTunnelPort(secret: String, tunnelId: String, agentId: String, localPort: Int) {
        call("/v1/tunnels/config", buildJsonObject {
            put("tunnel_id", tunnelId)
            put("new_agent_id", agentId)
            put("new_config", buildJsonObject {
                put("fields", buildJsonArray {
                    add(buildJsonObject { put("name", "local_ip"); put("value", "127.0.0.1") })
                    add(buildJsonObject { put("name", "local_port"); put("value", localPort.toString()) })
                })
            })
        }, secret)
    }

    companion object {
        /** The page where the user accepts the claim of [code]. */
        fun claimUrl(code: String) = "https://playit.gg/claim/$code"

        /** A new random claim code (10 hex characters, like the official agent). */
        fun newClaimCode(): String {
            val bytes = ByteArray(5).also { java.security.SecureRandom().nextBytes(it) }
            return bytes.joinToString("") { "%02x".format(it) }
        }

        /** Tunnel names must be ASCII and short. */
        fun tunnelName(name: String): String =
            name.map { if (it.code in 0x20..0x7e) it else '-' }.joinToString("").trim().take(40).ifBlank { "minecraft" }
    }
}
