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
import kotlinx.coroutines.flow.update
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
    val uuid: String? = null,
    /** When their save file was last written: the last time they were on the server. */
    val lastSeen: Long? = null,
    /** Time played, from the game's statistics; null when it has none for them yet. */
    val playSeconds: Long? = null,
    val banReason: String? = null,
)

data class PlayersUi(
    val players: List<Player> = emptyList(), val running: Boolean = false, val whitelistOn: Boolean = false,
    /** The helper plugin answers: live data and the extended actions are there. */
    val helper: Boolean = false,
    val tps: Double? = null, val mspt: Double? = null,
    val message: String? = null,
    val maxPlayers: Int? = null,
    /** False until the lists were read once (the difference between "loading" and "nobody yet"). */
    val loaded: Boolean = false,
)

/** A status effect on a player: [level] starts at 1, [seconds] is null for an endless one. */
data class PlayerEffect(val id: String, val level: Int, val seconds: Int?) {
    val label: String get() = id.substringAfter(':').replace('_', ' ')
}

/** What the game counted for one player (its statistics file). */
data class PlayerNumbers(
    val playSeconds: Long, val deaths: Long, val mobKills: Long, val playerKills: Long,
    val distanceMeters: Long, val jumps: Long, val damageDealt: Long, val damageTaken: Long,
    val blocksMined: Long, val itemsCrafted: Long, val itemsUsed: Long,
    /** The biggest numbers of each kind, as item or mob id and count. */
    val mined: List<Pair<String, Long>>, val crafted: List<Pair<String, Long>>, val killed: List<Pair<String, Long>>, val killedBy: List<Pair<String, Long>>,
)

/** An item stack as the helper reports it. */
data class PlayerItem(val slot: Int?, val id: String, val count: Int) {
    /** "minecraft:diamond_sword[...]" as "diamond sword". */
    val label: String get() = id.substringBefore('[').substringBefore('{').substringAfter(':').replace('_', ' ')
}

/** Everything known about one player right now: live from the helper, or from their save file. */
data class PlayerState(
    val live: Boolean,
    val uuid: String? = null,
    val health: Double? = null, val maxHealth: Double? = null, val food: Int? = null, val level: Int? = null,
    /** 0 survival, 1 creative, 2 adventure, 3 spectator */
    val gamemode: Int? = null,
    val position: Triple<Int, Int, Int>? = null, val dimension: String? = null,
    val ping: Int? = null, val ip: String? = null, val client: String? = null, val locale: String? = null,
    val firstPlayed: Long? = null, val lastSeen: Long? = null,
    val frozen: Boolean = false, val muted: Boolean = false, val mayFly: Boolean = false, val invulnerable: Boolean = false,
    val effects: Int = 0,
    val effectList: List<PlayerEffect> = emptyList(),
    val xpTotal: Int? = null, val score: Int? = null, val selectedSlot: Int? = null,
    /** Where they died last and where they respawn: position and dimension. */
    val death: Pair<Triple<Int, Int, Int>, String?>? = null, val spawn: Pair<Triple<Int, Int, Int>, String?>? = null,
    val inventory: List<PlayerItem> = emptyList(), val armor: List<PlayerItem> = emptyList(), val enderChest: List<PlayerItem> = emptyList(),
)

/**
 * Players of a server from its files (user cache, ops, whitelist, bans) plus who is online
 * (join/leave lines of the console). Changes go through console commands while the server runs.
 */
@HiltViewModel
class PlayersViewModel @Inject constructor(
    savedState: SavedStateHandle,
    @ApplicationContext context: Context,
    private val manager: ServerManager,
    private val bridge: dev.xcrafttm.hostlet.servers.Bridge,
) : ViewModel() {
    private val id = savedState.toRoute<ServerRoute>().id
    private val dir = File(context.filesDir, "servers/$id")
    private val _ui = MutableStateFlow(PlayersUi())
    val ui: StateFlow<PlayersUi> = _ui

    /** Live console lines of this server, used to react to in-game gamemode changes without the helper. */
    val console: StateFlow<List<String>> get() = manager.process(id).console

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

    /** Reads everything again right now (pull to refresh). */
    fun reload() = viewModelScope.launch { refresh() }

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
            val props = runCatching { properties() }.getOrDefault(emptyMap())
            val whitelistOn = props["white-list"] == "true" ||
                dev.xcrafttm.hostlet.servers.Pumpkin.read(File(dir, "pumpkin.toml"), "", "white_list") == "true"
            val ids = userCache()
            val reasons = banReasons()
            val world = worldDir()
            val saves = listOf(File(world, "players/data"), File(world, "playerdata"))
            PlayersUi(
                all.map { name ->
                    val uuid = liveUuids[name] ?: ids[name.lowercase()]
                    Player(
                        name, name in online, name in ops, name in whitelist, name in banned, uuid,
                        lastSeen = uuid?.let { u -> saves.map { File(it, "$u.dat") }.firstOrNull { it.isFile }?.lastModified() },
                        playSeconds = uuid?.let(::playSeconds), banReason = reasons[name.lowercase()],
                    )
                },
                running, whitelistOn, maxPlayers = props["max-players"]?.toIntOrNull(), loaded = true,
            )
        }
        // The helper knows the server's tick rate, and its list of who is online is exact.
        val server = if (running && bridge.available(dir)) runCatching { bridge.request(dir, "players").jsonObject }.getOrNull() else null
        val tps = server?.get("server")?.jsonObject?.get("tps")?.jsonArray?.firstOrNull()?.jsonPrimitive?.content?.toDoubleOrNull()
        val mspt = server?.get("server")?.jsonObject?.get("mspt")?.jsonPrimitive?.content?.toDoubleOrNull()
        server?.get("players")?.jsonArray?.forEach { p -> p.jsonObject["name"]?.jsonPrimitive?.content?.let { n -> p.jsonObject["uuid"]?.jsonPrimitive?.content?.let { u -> liveUuids[n] = u } } }
        _ui.value = ui.copy(helper = server != null, tps = tps, mspt = mspt, message = _ui.value.message)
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

    private val liveUuids = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** Lower-case name to id, from the server's own cache of who joined. */
    private fun userCache(): Map<String, String> = runCatching {
        Json.parseToJsonElement(File(dir, "usercache.json").readText()).jsonArray.mapNotNull { e ->
            val o = e.jsonObject
            (o["name"]?.jsonPrimitive?.content?.lowercase() ?: return@mapNotNull null) to (o["uuid"]?.jsonPrimitive?.content ?: return@mapNotNull null)
        }.toMap()
    }.getOrDefault(emptyMap())

    private fun banReasons(): Map<String, String> = runCatching {
        Json.parseToJsonElement(File(lists, "banned-players.json").readText()).jsonArray.mapNotNull { e ->
            val o = e.jsonObject
            (o["name"]?.jsonPrimitive?.content?.lowercase() ?: return@mapNotNull null) to (o["reason"]?.jsonPrimitive?.content ?: "")
        }.toMap()
    }.getOrDefault(emptyMap())

    private fun worldDir() = File(dir, runCatching { properties()["level-name"] }.getOrNull()?.takeIf { it.isNotBlank() } ?: "world")

    /** The player's statistics file: `players/stats` since Minecraft 26, `stats` before. */
    private fun statsFile(uuid: String): File? = worldDir().let { w -> listOf(File(w, "players/stats/$uuid.json"), File(w, "stats/$uuid.json")).firstOrNull { it.isFile } }

    /** Play time per statistics file, read again only when the file changed (the list refreshes often). */
    private val playCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, Long>>()

    private fun playSeconds(uuid: String): Long? {
        val file = statsFile(uuid) ?: return null
        playCache[uuid]?.takeIf { it.first == file.lastModified() }?.let { return it.second }
        val seconds = runCatching {
            val custom = Json.parseToJsonElement(file.readText()).jsonObject["stats"]?.jsonObject?.get("minecraft:custom")?.jsonObject
            fun n(k: String) = custom?.get("minecraft:$k")?.jsonPrimitive?.content?.toLongOrNull() ?: 0
            // Counted in game ticks, 20 a second ("play_one_minute" in old versions, despite its name).
            (n("play_time").takeIf { it > 0 } ?: n("play_one_minute")) / 20
        }.getOrNull() ?: return null
        playCache[uuid] = file.lastModified() to seconds
        return seconds
    }

    /** Everything the game counted for [name]; null when it has no statistics for them yet. */
    suspend fun numbers(name: String): PlayerNumbers? = withContext(Dispatchers.IO) {
        val file = uuidOf(name)?.let(::statsFile) ?: return@withContext null
        runCatching {
            val all = Json.parseToJsonElement(file.readText()).jsonObject["stats"]?.jsonObject ?: return@withContext null
            fun group(kind: String): Map<String, Long> = all["minecraft:$kind"]?.jsonObject.orEmpty().mapNotNull { (k, v) -> v.jsonPrimitive.content.toLongOrNull()?.let { k.substringAfter(':') to it } }.toMap()
            val custom = group("custom")
            fun c(k: String) = custom[k] ?: 0
            fun top(m: Map<String, Long>) = m.entries.sortedByDescending { it.value }.take(8).map { it.key to it.value }
            val mined = group("mined"); val crafted = group("crafted"); val killed = group("killed"); val killedBy = group("killed_by")
            PlayerNumbers(
                playSeconds = (c("play_time").takeIf { it > 0 } ?: c("play_one_minute")) / 20,
                deaths = c("deaths"), mobKills = c("mob_kills"), playerKills = c("player_kills"),
                // Every way of moving is counted on its own, in centimetres.
                distanceMeters = custom.filterKeys { it.endsWith("_one_cm") }.values.sum() / 100,
                jumps = c("jump"), damageDealt = c("damage_dealt") / 10, damageTaken = c("damage_taken") / 10,
                blocksMined = mined.values.sum(), itemsCrafted = crafted.values.sum(), itemsUsed = group("used").values.sum(),
                mined = top(mined), crafted = top(crafted), killed = top(killed), killedBy = top(killedBy),
            )
        }.getOrNull()
    }
    private val json = Json { ignoreUnknownKeys = true }

    private fun cachedUuid(name: String): String? = runCatching {
        Json.parseToJsonElement(File(dir, "usercache.json").readText()).jsonArray
            .firstOrNull { it.jsonObject["name"]?.jsonPrimitive?.content.equals(name, ignoreCase = true) }?.jsonObject?.get("uuid")?.jsonPrimitive?.content
    }.getOrNull()

    private fun properties() = dev.xcrafttm.hostlet.servers.ServerProperties.read(File(dir, "server.properties"))
    /** The player's save file: `players/data` since Minecraft 26, `playerdata` before. */
    private fun playerFile(uuid: String): File {
        val world = File(dir, properties()["level-name"]?.takeIf { it.isNotBlank() } ?: "world")
        return listOf(File(world, "players/data/$uuid.dat"), File(world, "playerdata/$uuid.dat")).let { c -> c.firstOrNull { it.isFile } ?: c.first() }
    }

    /** The player's id: known from the server, else worked out (offline mode) or asked from Mojang. */
    private fun uuidOf(name: String): String? = liveUuids[name] ?: cachedUuid(name) ?: runCatching {
        if (properties()["online-mode"] == "false") java.util.UUID.nameUUIDFromBytes("OfflinePlayer:$name".toByteArray()).toString()
        else {
            val c = java.net.URL("https://api.mojang.com/users/profiles/minecraft/$name").openConnection() as java.net.HttpURLConnection
            c.connectTimeout = 6000; c.readTimeout = 6000
            val id = Json.parseToJsonElement(c.inputStream.bufferedReader().readText()).jsonObject.getValue("id").jsonPrimitive.content
            "${id.substring(0, 8)}-${id.substring(8, 12)}-${id.substring(12, 16)}-${id.substring(16, 20)}-${id.substring(20)}"
        }
    }.getOrNull()

    private fun items(list: kotlinx.serialization.json.JsonElement?): List<PlayerItem> = list?.jsonArray.orEmpty().mapNotNull { e ->
        val o = e.jsonObject
        PlayerItem(o["slot"]?.jsonPrimitive?.content?.toIntOrNull(), o["item"]?.jsonPrimitive?.content ?: return@mapNotNull null, o["count"]?.jsonPrimitive?.content?.toIntOrNull() ?: 1)
    }

    /** The player's state: live from the helper while they are online, else from their save file. */
    suspend fun state(name: String): PlayerState? = withContext(Dispatchers.IO) {
        val uuid = uuidOf(name)
        if (uuid != null && _ui.value.helper) runCatching {
            val o = bridge.request(dir, "player", kotlinx.serialization.json.buildJsonObject { put("uuid", kotlinx.serialization.json.JsonPrimitive(uuid)) }).jsonObject
            fun num(k: String) = o[k]?.jsonPrimitive?.content?.toDoubleOrNull()
            fun text(k: String) = o[k]?.jsonPrimitive?.content
            val pos = o["pos"]?.jsonArray?.mapNotNull { it.jsonPrimitive.content.toDoubleOrNull()?.toInt() }
            val abilities = o["abilities"]?.jsonObject
            val eq = o["equipment"]?.jsonObject
            return@withContext PlayerState(
                live = true, uuid = uuid, health = num("health"), maxHealth = num("max_health"), food = num("food")?.toInt(), level = num("xp_level")?.toInt(),
                gamemode = parseGamemode(text("gamemode")),
                position = pos?.takeIf { it.size == 3 }?.let { Triple(it[0], it[1], it[2]) }, dimension = text("dimension")?.substringAfter(':'),
                ping = num("ping")?.toInt(), ip = text("ip"), client = text("client_brand"), locale = text("locale"),
                firstPlayed = num("first_played")?.toLong()?.takeIf { it > 0 }, lastSeen = System.currentTimeMillis(),
                frozen = text("frozen") == "true", muted = text("muted") == "true",
                mayFly = abilities?.get("may_fly")?.jsonPrimitive?.content == "true", invulnerable = abilities?.get("invulnerable")?.jsonPrimitive?.content == "true",
                effects = o["effects"]?.jsonArray?.size ?: 0,
                effectList = o["effects"]?.jsonArray.orEmpty().mapNotNull { e ->
                    val f = runCatching { e.jsonObject }.getOrNull() ?: return@mapNotNull null
                    val ticks = f["duration"]?.jsonPrimitive?.content?.toIntOrNull()
                    PlayerEffect(f["id"]?.jsonPrimitive?.content ?: f["type"]?.jsonPrimitive?.content ?: return@mapNotNull null, (f["amplifier"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0) + 1, ticks?.takeIf { it >= 0 }?.div(20))
                },
                xpTotal = num("xp_total")?.toInt(), score = num("score")?.toInt(), selectedSlot = num("selected_slot")?.toInt(),
                inventory = items(o["inventory"]),
                armor = listOf("head", "chest", "legs", "feet", "offhand").mapNotNull { k -> eq?.get(k)?.let { items(kotlinx.serialization.json.JsonArray(listOf(it))).firstOrNull() } },
                enderChest = items(o["ender_chest"]),
            )
        }
        val file = uuid?.let(::playerFile)?.takeIf { it.isFile }
        val consoleMode = if (_ui.value.running) liveGamemodeFrom(console.value, name) else null
        if (file == null) return@withContext uuid?.let { PlayerState(live = false, uuid = it, gamemode = consoleMode) }
        val nbt = dev.xcrafttm.hostlet.servers.Nbt.read(file) ?: return@withContext PlayerState(live = false, uuid = uuid, gamemode = consoleMode)
        val pos = (nbt["Pos"] as? List<*>)?.mapNotNull { (it as? Number)?.toInt() }?.takeIf { it.size == 3 }
        fun stacks(key: String) = (nbt[key] as? List<*>).orEmpty().mapNotNull { e ->
            val m = e as? Map<*, *> ?: return@mapNotNull null
            PlayerItem((m["Slot"] as? Number)?.toInt(), m["id"] as? String ?: return@mapNotNull null, ((m["count"] ?: m["Count"]) as? Number)?.toInt() ?: 1)
        }
        val all = stacks("Inventory")
        // Since 1.21.5 what is worn sits in its own compound, no longer in the inventory's high slots.
        val worn = (nbt["equipment"] as? Map<*, *>)?.let { eq ->
            listOf("head" to 103, "chest" to 102, "legs" to 101, "feet" to 100, "offhand" to -106).mapNotNull { (key, slot) ->
                val m = eq[key] as? Map<*, *> ?: return@mapNotNull null
                PlayerItem(slot, m["id"] as? String ?: return@mapNotNull null, ((m["count"] ?: m["Count"]) as? Number)?.toInt() ?: 1)
            }
        }.orEmpty()
        fun place(pos: Any?, dimension: Any?): Pair<Triple<Int, Int, Int>, String?>? {
            val p = when (pos) { is IntArray -> pos.toList(); is List<*> -> pos.mapNotNull { (it as? Number)?.toInt() }; else -> null }?.takeIf { it.size == 3 } ?: return null
            return Triple(p[0], p[1], p[2]) to (dimension as? String)?.substringAfter(':')
        }
        val effects = ((nbt["active_effects"] ?: nbt["ActiveEffects"]) as? List<*>).orEmpty().mapNotNull { e ->
            val m = e as? Map<*, *> ?: return@mapNotNull null
            val ticks = ((m["duration"] ?: m["Duration"]) as? Number)?.toInt()
            PlayerEffect((m["id"] ?: m["Id"])?.toString() ?: return@mapNotNull null, (((m["amplifier"] ?: m["Amplifier"]) as? Number)?.toInt() ?: 0) + 1, ticks?.takeIf { it >= 0 }?.div(20))
        }
        val respawn = nbt["respawn"] as? Map<*, *>
        val lastDeath = nbt["LastDeathLocation"] as? Map<*, *>
        PlayerState(
            effects = effects.size, effectList = effects,
            xpTotal = (nbt["XpTotal"] as? Number)?.toInt(), score = (nbt["Score"] as? Number)?.toInt(), selectedSlot = (nbt["SelectedItemSlot"] as? Number)?.toInt(),
            death = place(lastDeath?.get("pos"), lastDeath?.get("dimension")),
            spawn = place(respawn?.get("pos"), respawn?.get("dimension")) ?: (nbt["SpawnX"] as? Number)?.let { x -> place(listOf(x, nbt["SpawnY"], nbt["SpawnZ"]), nbt["SpawnDimension"]) },
            mayFly = ((nbt["abilities"] as? Map<*, *>)?.get("mayfly") as? Number)?.toInt() == 1,
            invulnerable = ((nbt["abilities"] as? Map<*, *>)?.get("invulnerable") as? Number)?.toInt() == 1,
            // Bukkit servers note when the player first and last played; the file's time is the fallback.
            firstPlayed = ((nbt["bukkit"] as? Map<*, *>)?.get("firstPlayed") as? Number)?.toLong()?.takeIf { it > 0 },
            live = false, uuid = uuid, health = (nbt["Health"] as? Number)?.toDouble(), maxHealth = 20.0, food = (nbt["foodLevel"] as? Number)?.toInt(),
            level = (nbt["XpLevel"] as? Number)?.toInt(), gamemode = consoleMode ?: (nbt["playerGameType"] as? Number)?.toInt(),
            position = pos?.let { Triple(it[0], it[1], it[2]) }, dimension = (nbt["Dimension"] as? String)?.substringAfter(':'),
            lastSeen = ((nbt["bukkit"] as? Map<*, *>)?.get("lastPlayed") as? Number)?.toLong()?.takeIf { it > 0 } ?: file.lastModified(),
            inventory = all.filter { (it.slot ?: 0) in 0..35 }, armor = worn.ifEmpty { all.filter { (it.slot ?: 0) !in 0..35 } }, enderChest = stacks("EnderItems"),
        )
    }

    private fun report(result: Result<*>) { result.exceptionOrNull()?.let { e -> _ui.update { it.copy(message = e.message ?: "$e") } } }
    fun clearMessage() = _ui.update { it.copy(message = null) }

    /** An action of the helper on an online player (heal, feed, kill, freeze, mute, kick with a reason, ...). */
    fun action(name: String, action: String, vararg extra: Pair<String, Any>) = viewModelScope.launch {
        val uuid = withContext(Dispatchers.IO) { uuidOf(name) } ?: return@launch report(Result.failure<Unit>(IllegalStateException("unknown player")))
        report(runCatching {
            bridge.request(dir, "player.action", kotlinx.serialization.json.buildJsonObject {
                put("uuid", kotlinx.serialization.json.JsonPrimitive(uuid)); put("name", kotlinx.serialization.json.JsonPrimitive(name))
                put("action", kotlinx.serialization.json.buildJsonObject {
                    put("action", kotlinx.serialization.json.JsonPrimitive(action))
                    extra.forEach { (k, v) ->
                        put(k, when (v) {
                            is Boolean -> kotlinx.serialization.json.JsonPrimitive(v); is Number -> kotlinx.serialization.json.JsonPrimitive(v)
                            // Messages are chat components.
                            else -> if (k == "message" || k == "title") kotlinx.serialization.json.buildJsonObject { put("text", kotlinx.serialization.json.JsonPrimitive(v.toString())) } else kotlinx.serialization.json.JsonPrimitive(v.toString())
                        })
                    }
                })
            })
        })
        refresh()
    }

    /** Changes values of an online player through the helper (game mode, flying, ...). */
    fun patch(name: String, vararg values: Pair<String, Any>) = viewModelScope.launch {
        patchNow(name, *values)
    }

    private suspend fun patchNow(name: String, vararg values: Pair<String, Any>) {
        val uuid = withContext(Dispatchers.IO) { uuidOf(name) } ?: return
        report(runCatching {
            bridge.request(dir, "player.update", kotlinx.serialization.json.buildJsonObject {
                put("uuid", kotlinx.serialization.json.JsonPrimitive(uuid))
                put("patch", kotlinx.serialization.json.buildJsonObject {
                    values.forEach { (k, v) -> put(k, when (v) { is Boolean -> kotlinx.serialization.json.JsonPrimitive(v); is Number -> kotlinx.serialization.json.JsonPrimitive(v); else -> kotlinx.serialization.json.JsonPrimitive(v.toString()) }) }
                })
            })
        })
    }

    /**
     * Changes a player's game mode and waits until the change is applied so the caller can refresh
     * immediately: uses the helper plugin when online with helper, console command otherwise, or
     * edits the player's save file directly when offline.
     */
    suspend fun setGamemode(name: String, modeIndex: Int, live: Boolean, helper: Boolean) {
        val mode = GAMEMODES.getOrNull(modeIndex) ?: return
        when {
            helper -> patchNow(name, "gamemode" to mode)
            live -> {
                manager.requestSend(id, "gamemode $mode $name")
                delay(400)
            }
            else -> editSaveNow(name) { it["playerGameType"] = modeIndex }
        }
    }

    fun clearInventory(name: String, target: String) = viewModelScope.launch {
        val uuid = withContext(Dispatchers.IO) { uuidOf(name) } ?: return@launch
        report(runCatching {
            bridge.request(dir, "player.inventory", kotlinx.serialization.json.buildJsonObject {
                put("uuid", kotlinx.serialization.json.JsonPrimitive(uuid))
                put("ops", kotlinx.serialization.json.JsonArray(listOf(kotlinx.serialization.json.buildJsonObject { put("op", kotlinx.serialization.json.JsonPrimitive("clear")); put("target", kotlinx.serialization.json.JsonPrimitive(target)) })))
            })
        })
    }

    // ------------------------------------------------------------- while the server is stopped

    /**
     * Edits the player's save file directly (only while the server is stopped; a running server
     * would overwrite it). [edit] changes the data in place and must keep every value's type.
     */
    fun editSave(name: String, edit: (MutableMap<String, Any?>) -> Unit) = viewModelScope.launch {
        editSaveNow(name, edit)
    }

    private suspend fun editSaveNow(name: String, edit: (MutableMap<String, Any?>) -> Unit) {
        report(runCatching {
            withContext(Dispatchers.IO) {
                // A server only reads the file when the player joins, and writes it while they play.
                check(_ui.value.players.none { it.name == name && it.online }) { "the player is online" }
                val file = uuidOf(name)?.let(::playerFile)?.takeIf { it.isFile } ?: error("this player has no save file yet")
                @Suppress("UNCHECKED_CAST")
                val nbt = (dev.xcrafttm.hostlet.servers.Nbt.read(file) ?: error("the save file cannot be read")) as MutableMap<String, Any?>
                edit(nbt)
                // The file's time is when the player was last on the server; an edit here is not a visit.
                val seen = file.lastModified()
                dev.xcrafttm.hostlet.servers.Nbt.write(file, nbt)
                file.setLastModified(seen)
            }
        })
    }

    fun offlineGamemode(name: String, mode: Int) = editSave(name) { it["playerGameType"] = mode }
    fun offlineHeal(name: String) = editSave(name) { it["Health"] = 20f; it["foodLevel"] = 20; if ("foodSaturationLevel" in it) it["foodSaturationLevel"] = 5f }
    fun offlineLevel(name: String, level: Int) = editSave(name) { it["XpLevel"] = level; if ("XpP" in it) it["XpP"] = 0f }
    fun offlineClear(name: String, enderChest: Boolean) = editSave(name) { it[if (enderChest) "EnderItems" else "Inventory"] = emptyList<Any?>() }

    /** Puts the player back at the world's spawn point (read from level.dat), in the overworld. */
    fun offlineToSpawn(name: String) = editSave(name) { nbt ->
        val world = properties()["level-name"]?.takeIf { it.isNotBlank() } ?: "world"
        val data = (dev.xcrafttm.hostlet.servers.Nbt.read(File(dir, "$world/level.dat"))?.get("Data") as? Map<*, *>) ?: error("the world's spawn point is unknown")
        // Newer worlds keep the spawn in a compound, older ones in three numbers.
        val spawn = (data["spawn"] as? Map<*, *>)?.get("pos") as? IntArray
        val x = spawn?.getOrNull(0) ?: (data["SpawnX"] as? Number)?.toInt() ?: error("the world's spawn point is unknown")
        val y = spawn?.getOrNull(1) ?: (data["SpawnY"] as? Number)?.toInt() ?: 80
        val z = spawn?.getOrNull(2) ?: (data["SpawnZ"] as? Number)?.toInt() ?: error("the world's spawn point is unknown")
        nbt["Pos"] = listOf(x + 0.5, y.toDouble() + 1, z + 0.5)
        nbt["Dimension"] = "minecraft:overworld"
        if ("Motion" in nbt) nbt["Motion"] = listOf(0.0, 0.0, 0.0)
        if ("FallDistance" in nbt) nbt["FallDistance"] = 0f
    }

    /** Deletes the player's save file: they start over (inventory, position, everything). */
    fun offlineReset(name: String) = viewModelScope.launch {
        report(runCatching { withContext(Dispatchers.IO) { check(_ui.value.players.none { it.name == name && it.online }) { "the player is online" }; uuidOf(name)?.let(::playerFile)?.delete() } })
    }

    /** Adds [name] to or removes them from ops.json, whitelist.json or banned-players.json (server stopped). */
    private suspend fun listed(file: String, name: String, on: Boolean, entry: (String) -> kotlinx.serialization.json.JsonObject) = withContext(Dispatchers.IO) {
        val f = File(lists, file)
        val current = runCatching { Json.parseToJsonElement(f.readText()).jsonArray.toList() }.getOrDefault(emptyList())
        val without = current.filter { !it.jsonObject["name"]?.jsonPrimitive?.content.equals(name, ignoreCase = true) }
        val new = if (on) without + entry(uuidOf(name) ?: error("could not find out $name's id")) else without
        f.writeText(Json { prettyPrint = true }.encodeToString(kotlinx.serialization.json.JsonArray.serializer(), kotlinx.serialization.json.JsonArray(new)))
    }

    private fun both(live: String, offline: suspend () -> Unit) = viewModelScope.launch {
        if (manager.isRunning(id)) manager.requestSend(id, live) else report(runCatching { offline() })
        delay(800); refresh()
    }

    fun setOp(name: String, on: Boolean) = both(if (on) "op $name" else "deop $name") {
        listed("ops.json", name, on) { uuid -> kotlinx.serialization.json.buildJsonObject { put("uuid", kotlinx.serialization.json.JsonPrimitive(uuid)); put("name", kotlinx.serialization.json.JsonPrimitive(name)); put("level", kotlinx.serialization.json.JsonPrimitive(4)); put("bypassesPlayerLimit", kotlinx.serialization.json.JsonPrimitive(false)) } }
    }

    fun setWhitelisted(name: String, on: Boolean) = both(if (on) "whitelist add $name" else "whitelist remove $name") {
        listed("whitelist.json", name, on) { uuid -> kotlinx.serialization.json.buildJsonObject { put("uuid", kotlinx.serialization.json.JsonPrimitive(uuid)); put("name", kotlinx.serialization.json.JsonPrimitive(name)) } }
    }

    fun setBanned(name: String, on: Boolean, reason: String) = both(if (on) "ban $name $reason".trim() else "pardon $name") {
        listed("banned-players.json", name, on) { uuid ->
            kotlinx.serialization.json.buildJsonObject {
                put("uuid", kotlinx.serialization.json.JsonPrimitive(uuid)); put("name", kotlinx.serialization.json.JsonPrimitive(name))
                put("created", kotlinx.serialization.json.JsonPrimitive(java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", java.util.Locale.US).format(java.util.Date())))
                put("source", kotlinx.serialization.json.JsonPrimitive("XC Hostlet")); put("expires", kotlinx.serialization.json.JsonPrimitive("forever"))
                put("reason", kotlinx.serialization.json.JsonPrimitive(reason.ifBlank { "Banned by an operator." }))
            }
        }
    }

    /** The world's spawn point from level.dat. */
    private fun worldSpawn(): Triple<Int, Int, Int>? = runCatching {
        val data = (dev.xcrafttm.hostlet.servers.Nbt.read(File(worldDir(), "level.dat"))?.get("Data") as? Map<*, *>) ?: return null
        val spawn = (data["spawn"] as? Map<*, *>)?.get("pos") as? IntArray
        Triple(
            spawn?.getOrNull(0) ?: (data["SpawnX"] as? Number)?.toInt() ?: return null,
            spawn?.getOrNull(1) ?: (data["SpawnY"] as? Number)?.toInt() ?: 80,
            spawn?.getOrNull(2) ?: (data["SpawnZ"] as? Number)?.toInt() ?: return null,
        )
    }.getOrNull()

    // --------------------------------------------- things done to players who are on the server
    // With the helper plugin these are its own, exact actions; without it plain commands do the same.

    fun heal(name: String) = if (_ui.value.helper) action(name, "heal") else viewModelScope.launch { command("effect give $name minecraft:instant_health 1 10 true") }
    fun feed(name: String) = if (_ui.value.helper) action(name, "feed") else viewModelScope.launch { command("effect give $name minecraft:saturation 1 20 true") }
    fun strike(name: String) = if (_ui.value.helper) action(name, "strike") else viewModelScope.launch { command("execute at $name run summon minecraft:lightning_bolt ~ ~ ~") }

    fun toSpawn(name: String) = if (_ui.value.helper) action(name, "teleport_to_spawn") else viewModelScope.launch {
        val spawn = withContext(Dispatchers.IO) { worldSpawn() } ?: return@launch report(Result.failure<Unit>(IllegalStateException("the world's spawn point is unknown")))
        command("execute in minecraft:overworld run tp $name ${spawn.first} ${spawn.second + 1} ${spawn.third}")
    }

    /** Chat text as a JSON string, safe to put into a command. */
    private fun quoted(text: String) = Json.encodeToString(kotlinx.serialization.json.JsonPrimitive.serializer(), kotlinx.serialization.json.JsonPrimitive(text.replace("\n", " ").trim()))

    /** A private line in the player's chat ([name] may be `@a` for everyone). */
    fun message(name: String, text: String) = command("""tellraw $name ["",{"text":"[Server] ","color":"aqua"},{"text":${quoted(text)}}]""")
    /** Big text in the middle of the screen. */
    fun title(name: String, text: String) = command("""title $name title {"text":${quoted(text)}}""")
    /** A line above the hotbar. */
    fun actionBar(name: String, text: String) = command("""title $name actionbar {"text":${quoted(text)}}""")

    fun teleport(name: String, x: Int, y: Int, z: Int, dimension: String?) =
        command((dimension?.let { "execute in minecraft:$it run " } ?: "") + "tp $name $x $y $z")
    fun teleportTo(name: String, other: String) = command("tp $name $other")
    fun give(name: String, item: String, count: Int) = command("give $name ${item.trim().lowercase().replace(' ', '_')} ${count.coerceIn(1, 6400)}")
    fun effect(name: String, id: String, seconds: Int, level: Int) = command("effect give $name minecraft:${id.trim().lowercase().replace(' ', '_').substringAfter(':')} ${seconds.coerceIn(1, 1_000_000)} ${(level - 1).coerceIn(0, 255)}")

    /** While the server is stopped: moves the player in their save file. */
    fun offlineTeleport(name: String, x: Int, y: Int, z: Int, dimension: String?) = editSave(name) { nbt ->
        nbt["Pos"] = listOf(x + 0.5, y.toDouble(), z + 0.5)
        if (dimension != null) nbt["Dimension"] = "minecraft:$dimension"
        if ("Motion" in nbt) nbt["Motion"] = listOf(0.0, 0.0, 0.0)
        if ("FallDistance" in nbt) nbt["FallDistance"] = 0f
    }

    /** Switches the whitelist on or off: a command while the server runs, its settings file otherwise. */
    fun setWhitelistOn(on: Boolean) = viewModelScope.launch {
        if (manager.isRunning(id)) {
            manager.requestSend(id, if (on) "whitelist on" else "whitelist off")
        } else report(runCatching {
            withContext(Dispatchers.IO) {
                val pumpkin = File(dir, "pumpkin.toml")
                if (pumpkin.isFile) dev.xcrafttm.hostlet.servers.Pumpkin.configure(pumpkin, mapOf("" to mapOf("white_list" to on.toString())))
                else dev.xcrafttm.hostlet.servers.ServerProperties.update(File(dir, "server.properties"), mapOf("white-list" to on.toString()))
            }
        })
        delay(800); refresh()
    }

    /** One step for several players at once (kick, op, whitelist, ban, ...). */
    fun bulk(names: Collection<String>, each: (String) -> Unit) = names.forEach(each)

    fun kick(name: String, reason: String) = command("kick $name ${reason.trim()}".trim())

    fun command(command: String) {
        manager.requestSend(id, command)
        viewModelScope.launch { delay(800); refresh() }
    }

    companion object {
        private val ANSI = Regex("\u001B\\[[;\\d]*m")
        private val JOIN = Regex("""(?:\]:|\]|\bINFO) +(?:\[[^\]]*\] )?(?:System chat: )?([A-Za-z0-9_.*]{1,17}) joined the game""")
        private val LEAVE = Regex("""(?:\]:|\]|\bINFO) +(?:\[[^\]]*\] )?(?:System chat: )?([A-Za-z0-9_.*]{1,17}) left the game""")
        private val GAMEMODES = listOf("survival", "creative", "adventure", "spectator")
        private val GM_OTHER = Regex("""Set ([A-Za-z0-9_.*]{1,17})'s game mode to (Survival|Creative|Adventure|Spectator)\b""", RegexOption.IGNORE_CASE)
        private val GM_OWN = Regex("""\[([A-Za-z0-9_.*]{1,17}): Set own game mode to (Survival|Creative|Adventure|Spectator)\b""", RegexOption.IGNORE_CASE)

        fun validName(name: String) = Regex("^[A-Za-z0-9_.*]{1,17}$").matches(name)

        /** Parses a game mode name (case-insensitive) or numeric id (0..3). */
        fun parseGamemode(raw: String?): Int? {
            val s = raw?.trim()?.lowercase() ?: return null
            return GAMEMODES.indexOf(s).takeIf { it >= 0 } ?: s.toIntOrNull()?.takeIf { it in 0..3 }
        }

        /** Most recent game mode logged in the server console for [name] during this session. */
        fun liveGamemodeFrom(console: List<String>, name: String): Int? {
            var mode: Int? = null
            for (raw in console) {
                val line = raw.replace(ANSI, "")
                GM_OTHER.find(line)?.let { m ->
                    if (m.groupValues[1].equals(name, ignoreCase = true)) mode = parseGamemode(m.groupValues[2])
                }
                GM_OWN.find(line)?.let { m ->
                    if (m.groupValues[1].equals(name, ignoreCase = true)) mode = parseGamemode(m.groupValues[2])
                }
            }
            return mode
        }
    }
}
