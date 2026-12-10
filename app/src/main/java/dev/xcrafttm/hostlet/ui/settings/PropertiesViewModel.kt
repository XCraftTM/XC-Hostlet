package dev.xcrafttm.hostlet.ui.settings

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.xcrafttm.hostlet.PropertiesRoute
import dev.xcrafttm.hostlet.data.ServerDao
import dev.xcrafttm.hostlet.servers.ServerManager
import dev.xcrafttm.hostlet.servers.ServerProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import javax.inject.Inject

enum class PropertyCategory { All, Gameplay, World, Access, Performance, Advanced }

/** What the extension's docs say about a key. */
data class PropertyDoc(val description: String?, val choices: List<String>?, val min: Int?, val max: Int?)

data class PropertyRow(val key: String, val value: String, val original: String, val doc: PropertyDoc?, val category: PropertyCategory = PropertyCategory.Advanced) {
    val changed get() = value != original
    val isBoolean get() = original == "true" || original == "false"
}

data class PropertiesUi(
    val rows: List<PropertyRow> = emptyList(),
    val search: String = "",
    val category: PropertyCategory = PropertyCategory.All,
    val loaded: Boolean = false,
    val missing: Boolean = false,
    val saved: Boolean = false,
) {
    val changed get() = rows.any { it.changed }
    val visible get() = rows.filter { row ->
        (category == PropertyCategory.All || row.category == category) &&
            (search.isBlank() || row.key.contains(search.trim(), true) || row.doc?.description?.contains(search.trim(), true) == true)
    }
}

@HiltViewModel
class PropertiesViewModel @Inject constructor(
    savedState: SavedStateHandle,
    @ApplicationContext private val context: Context,
    private val dao: ServerDao,
    private val manager: ServerManager,
) : ViewModel() {
    val id = savedState.toRoute<PropertiesRoute>().id
    private val _ui = MutableStateFlow(PropertiesUi())
    val ui: StateFlow<PropertiesUi> = _ui
    val running get() = manager.isRunning(id)

    /** Keys the app manages itself (set in the server settings). */
    val managed = setOf("server-port")

    init { load() }

    private fun file(dir: File) = File(dir, "server.properties")

    fun load() = viewModelScope.launch {
        val server = dao.get(id) ?: return@launch
        val docs = withContext(Dispatchers.IO) { loadDocs() }
        val values = withContext(Dispatchers.IO) { ServerProperties.read(file(server.directory(context))) }
        _ui.update {
            PropertiesUi(
                rows = values.map { (k, v) -> PropertyRow(k, v, v, docs[k], categorize(k)) },
                loaded = true,
                missing = values.isEmpty(),
                search = it.search,
                category = it.category,
            )
        }
    }

    private fun loadDocs(): Map<String, PropertyDoc> = runCatching {
        val json = Json.parseToJsonElement(context.assets.open("server-properties-docs.json").bufferedReader().readText()).jsonObject
        json.mapValues { (_, v) ->
            if (v is JsonPrimitive) PropertyDoc(v.contentOrNull, null, null, null)
            else {
                val o = v as JsonObject
                PropertyDoc(
                    o["desc"]?.jsonPrimitive?.contentOrNull,
                    o["choices"]?.jsonArray?.map { it.jsonPrimitive.content },
                    o["min"]?.jsonPrimitive?.intOrNull,
                    o["max"]?.jsonPrimitive?.intOrNull,
                )
            }
        }
    }.getOrDefault(emptyMap())

    fun setSearch(q: String) = _ui.update { it.copy(search = q) }
    fun setCategory(c: PropertyCategory) = _ui.update { it.copy(category = c) }
    fun reset(key: String) = _ui.update { ui ->
        ui.copy(rows = ui.rows.map { if (it.key == key) it.copy(value = it.original) else it }, saved = false)
    }

    fun set(key: String, value: String) = _ui.update { ui ->
        ui.copy(rows = ui.rows.map { if (it.key == key) it.copy(value = value) else it }, saved = false)
    }

    fun save() = viewModelScope.launch {
        val server = dao.get(id) ?: return@launch
        val changes = _ui.value.rows.filter { it.changed && it.key !in managed }.associate { it.key to it.value }
        if (changes.isEmpty()) return@launch
        withContext(Dispatchers.IO) { ServerProperties.update(file(server.directory(context)), changes) }
        manager.markRestartNeeded(id)
        _ui.update { ui -> ui.copy(rows = ui.rows.map { it.copy(original = it.value) }, saved = true) }
    }

    companion object {
        fun categorize(key: String): PropertyCategory = when {
            key in setOf("difficulty", "gamemode", "force-gamemode", "hardcore", "pvp", "allow-flight", "enable-command-block", "motd", "player-idle-timeout", "pause-when-empty-seconds") -> PropertyCategory.Gameplay
            key in setOf("level-name", "level-seed", "level-type", "generator-settings", "generate-structures", "allow-nether", "max-world-size", "spawn-animals", "spawn-monsters", "spawn-npcs", "spawn-protection") -> PropertyCategory.World
            key in setOf("online-mode", "white-list", "enforce-whitelist", "max-players", "op-permission-level", "function-permission-level", "enforce-secure-profile", "hide-online-players", "prevent-proxy-connections", "resource-pack", "resource-pack-id", "resource-pack-prompt", "resource-pack-sha1", "require-resource-pack") -> PropertyCategory.Access
            key in setOf("view-distance", "simulation-distance", "entity-broadcast-range-percentage", "max-tick-time", "network-compression-threshold", "rate-limit", "sync-chunk-writes", "region-file-compression", "max-chained-neighbor-updates") -> PropertyCategory.Performance
            else -> PropertyCategory.Advanced
        }
    }
}
