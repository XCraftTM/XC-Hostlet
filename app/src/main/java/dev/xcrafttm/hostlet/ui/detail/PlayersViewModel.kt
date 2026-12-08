package dev.xcrafttm.hostlet.ui.detail

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.xcrafttm.hostlet.ServerRoute
import dev.xcrafttm.hostlet.server.ServerState
import dev.xcrafttm.hostlet.servers.ServerManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import javax.inject.Inject

data class Player(
    val name: String,
    val online: Boolean = false,
    val op: Boolean = false,
    val whitelisted: Boolean = false,
    val banned: Boolean = false,
)

data class PlayersUi(val players: List<Player> = emptyList(), val running: Boolean = false, val whitelistOn: Boolean = false)

/**
 * Players of a server from its files (user cache, ops, whitelist, bans) plus who is online
 * (join/leave lines of the console). Changes go through console commands while the server runs.
 */
@HiltViewModel
class PlayersViewModel @Inject constructor(
    savedState: SavedStateHandle,
    @ApplicationContext context: Context,
    private val manager: ServerManager,
) : ViewModel() {
    private val id = savedState.toRoute<ServerRoute>().id
    private val dir = File(context.filesDir, "servers/$id")
    private val _ui = MutableStateFlow(PlayersUi())
    val ui: StateFlow<PlayersUi> = _ui

    init {
        viewModelScope.launch {
            while (isActive) {
                refresh()
                delay(2_500)
            }
        }
    }

    /** Pumpkin keeps its player lists in `data/`. */
    private val lists get() = File(dir, "data").takeIf { File(dir, "pumpkin.toml").isFile } ?: dir

    private fun names(file: String): Set<String> = runCatching {
        Json.parseToJsonElement(File(lists, file).readText()).jsonArray.mapNotNull { it.jsonObject["name"]?.jsonPrimitive?.content }.toSet()
    }.getOrDefault(emptySet())

    private suspend fun refresh() {
        val process = manager.process(id)
        val running = process.state.value == ServerState.Running
        val online = if (running) onlineFrom(process.console.value) else emptySet()
        val ui = withContext(Dispatchers.IO) {
            val ops = names("ops.json")
            val whitelist = names("whitelist.json")
            val banned = names("banned-players.json")
            val known = names("usercache.json")
            val all = (known + ops + whitelist + banned + online).sortedWith(compareBy({ it !in online }, { it.lowercase() }))
            val whitelistOn = runCatching { File(dir, "server.properties").readLines().any { it.trim() == "white-list=true" } }.getOrDefault(false) ||
                dev.xcrafttm.hostlet.servers.Pumpkin.read(File(dir, "pumpkin.toml"), "", "white_list") == "true"
            PlayersUi(all.map { Player(it, it in online, it in ops, it in whitelist, it in banned) }, running, whitelistOn)
        }
        _ui.value = ui
    }

    /** Replays join/leave lines since the last start. */
    private fun onlineFrom(console: List<String>): Set<String> {
        val online = LinkedHashSet<String>()
        for (raw in console) {
            val line = raw.replace(ANSI, "")
            JOIN.find(line)?.let { online += it.groupValues[1] }
            LEAVE.find(line)?.let { online -= it.groupValues[1] }
        }
        return online
    }

    /** What a player's save file says: how they are doing and where they were last. */
    data class Details(val health: Float?, val food: Int?, val level: Int?, val gamemode: Int?, val position: Triple<Int, Int, Int>?, val dimension: String?, val items: Int?, val lastSeen: Long?)

    private fun uuidOf(name: String): String? = runCatching {
        Json.parseToJsonElement(File(dir, "usercache.json").readText()).jsonArray
            .firstOrNull { it.jsonObject["name"]?.jsonPrimitive?.content.equals(name, ignoreCase = true) }?.jsonObject?.get("uuid")?.jsonPrimitive?.content
    }.getOrNull()

    /** Reads `<world>/playerdata/<uuid>.dat`; null when the player never joined or the server keeps no such file. */
    suspend fun details(name: String): Details? = withContext(Dispatchers.IO) {
        val uuid = uuidOf(name) ?: return@withContext null
        val world = dev.xcrafttm.hostlet.servers.ServerProperties.read(File(dir, "server.properties"))["level-name"]?.takeIf { it.isNotBlank() } ?: "world"
        val file = File(dir, "$world/playerdata/$uuid.dat").takeIf { it.isFile } ?: return@withContext null
        val nbt = dev.xcrafttm.hostlet.servers.Nbt.read(file) ?: return@withContext null
        val pos = (nbt["Pos"] as? List<*>)?.mapNotNull { (it as? Number)?.toInt() }?.takeIf { it.size == 3 }
        Details(
            health = (nbt["Health"] as? Number)?.toFloat(), food = (nbt["foodLevel"] as? Number)?.toInt(), level = (nbt["XpLevel"] as? Number)?.toInt(),
            gamemode = (nbt["playerGameType"] as? Number)?.toInt(), position = pos?.let { Triple(it[0], it[1], it[2]) },
            dimension = (nbt["Dimension"] as? String)?.substringAfter(':'), items = (nbt["Inventory"] as? List<*>)?.size, lastSeen = file.lastModified(),
        )
    }

    fun command(command: String) {
        manager.requestSend(id, command)
        viewModelScope.launch { delay(800); refresh() }
    }

    companion object {
        private val ANSI = Regex("\u001B\\[[;\\d]*m")
        private val JOIN = Regex("""(?:\]:|\]|\bINFO) +(?:\[[^\]]*\] )?(?:System chat: )?([A-Za-z0-9_.*]{1,17}) joined the game""")
        private val LEAVE = Regex("""(?:\]:|\]|\bINFO) +(?:\[[^\]]*\] )?(?:System chat: )?([A-Za-z0-9_.*]{1,17}) left the game""")
        fun validName(name: String) = Regex("^[A-Za-z0-9_.*]{1,17}$").matches(name)
    }
}
