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

/** What the extension's docs say about a key. */
data class PropertyDoc(val description: String?, val choices: List<String>?, val min: Int?, val max: Int?)

data class PropertyRow(val key: String, val value: String, val original: String, val doc: PropertyDoc?) {
    val changed get() = value != original
    val isBoolean get() = original == "true" || original == "false"
}

data class PropertiesUi(
    val rows: List<PropertyRow> = emptyList(),
    val search: String = "",
    val loaded: Boolean = false,
    val missing: Boolean = false,
    val saved: Boolean = false,
) {
    val changed get() = rows.any { it.changed }
    val visible get() = rows.filter { search.isBlank() || it.key.contains(search.trim(), true) || it.doc?.description?.contains(search.trim(), true) == true }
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
                rows = values.map { (k, v) -> PropertyRow(k, v, v, docs[k]) },
                loaded = true,
                missing = values.isEmpty(),
                search = it.search,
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

    fun set(key: String, value: String) = _ui.update { ui ->
        ui.copy(rows = ui.rows.map { if (it.key == key) it.copy(value = value) else it }, saved = false)
    }

    fun save() = viewModelScope.launch {
        val server = dao.get(id) ?: return@launch
        val changes = _ui.value.rows.filter { it.changed && it.key !in managed }.associate { it.key to it.value }
        if (changes.isEmpty()) return@launch
        withContext(Dispatchers.IO) { ServerProperties.update(file(server.directory(context)), changes) }
        _ui.update { ui -> ui.copy(rows = ui.rows.map { it.copy(original = it.value) }, saved = true) }
    }
}
