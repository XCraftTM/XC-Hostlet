package dev.xcrafttm.hostlet.ui.detail

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.FormatBold
import androidx.compose.material.icons.rounded.FormatClear
import androidx.compose.material.icons.rounded.FormatItalic
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.xcrafttm.hostlet.R
import dev.xcrafttm.hostlet.ServerRoute
import dev.xcrafttm.hostlet.server.ServerState
import dev.xcrafttm.hostlet.servers.ServerManager
import dev.xcrafttm.hostlet.servers.ServerProperties
import dev.xcrafttm.hostlet.ui.common.Choice as ExpressiveChoice
import dev.xcrafttm.hostlet.ui.common.GroupSwitch
import dev.xcrafttm.hostlet.ui.common.Grouped
import dev.xcrafttm.hostlet.ui.common.HCard
import dev.xcrafttm.hostlet.ui.common.Tone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

data class GameplayUi(
    val loaded: Boolean = false,
    val motd: TextFieldValue = TextFieldValue(""),
    val savedMotd: String = "",
    val difficulty: String = "easy",
    val gamemode: String = "survival",
    val pvp: Boolean = true,
    val hardcore: Boolean = false,
    val flight: Boolean = false,
    val maxPlayers: Int = 20,
    val viewDistance: Int = 10,
    /** Something was changed that only applies after a restart. */
    val needsRestart: Boolean = false,
)

/** The settings players notice, read from and written to `server.properties`. */
@HiltViewModel
class GameplayViewModel @Inject constructor(
    savedState: SavedStateHandle,
    @ApplicationContext context: Context,
    private val manager: ServerManager,
    private val dao: dev.xcrafttm.hostlet.data.ServerDao,
) : ViewModel() {
    private val id = savedState.toRoute<ServerRoute>().id
    private val file = File(context.filesDir, "servers/$id/server.properties")
    /** Pumpkin has the same settings under other names in `pumpkin.toml`. */
    private val pumpkin: File? = File(context.filesDir, "servers/$id/pumpkin.toml").takeIf { dev.xcrafttm.hostlet.servers.Pumpkin.isPumpkin(runCatching { kotlinx.coroutines.runBlocking { dao.get(id)?.software } }.getOrNull().orEmpty()) }
    val isPumpkin: Boolean get() = pumpkin != null

    /** Where a `server.properties` key lives in `pumpkin.toml`, and how its value is written there. */
    private fun pumpkinKey(key: String, value: String): Triple<List<String>, String, String>? {
        val q: (String) -> String = { dev.xcrafttm.hostlet.servers.Pumpkin.quote(it) }
        val cap = value.replaceFirstChar { it.uppercase() }
        return when (key) {
            "motd" -> Triple(listOf("networking.java", "networking.bedrock"), "motd", q(value))
            "difficulty" -> Triple(listOf(""), "default_difficulty", q(cap))
            "gamemode" -> Triple(listOf(""), "default_gamemode", q(cap))
            "hardcore" -> Triple(listOf(""), "hardcore", value)
            "pvp" -> Triple(listOf("pvp"), "enabled", value)
            "max-players" -> Triple(listOf("networking.java", "networking.bedrock"), "max_players", value)
            "view-distance" -> Triple(listOf("networking.java", "networking.bedrock"), "view_distance", value)
            "simulation-distance" -> Triple(listOf("networking.java", "networking.bedrock"), "simulation_distance", value)
            else -> null
        }
    }

    private fun readAll(): Map<String, String> {
        val toml = pumpkin ?: return ServerProperties.read(file)
        val r = { section: String, key: String -> dev.xcrafttm.hostlet.servers.Pumpkin.read(toml, section, key) }
        return buildMap {
            r("networking.java", "motd")?.let { put("motd", it) }
            r("", "default_difficulty")?.let { put("difficulty", it.lowercase()) }
            r("", "default_gamemode")?.let { put("gamemode", it.lowercase()) }
            r("", "hardcore")?.let { put("hardcore", it) }
            r("pvp", "enabled")?.let { put("pvp", it) }
            r("networking.java", "max_players")?.let { put("max-players", it) }
            r("networking.java", "view_distance")?.let { put("view-distance", it) }
        }
    }

    private fun writeAll(values: Map<String, String>) {
        val toml = pumpkin ?: return ServerProperties.update(file, values)
        val sections = LinkedHashMap<String, MutableMap<String, String>>()
        for ((key, value) in values) pumpkinKey(key, value)?.let { (where, name, written) -> where.forEach { s -> sections.getOrPut(s) { mutableMapOf() }[name] = written } }
        dev.xcrafttm.hostlet.servers.Pumpkin.configure(toml, sections)
    }
    private val _ui = MutableStateFlow(GameplayUi())
    val ui: StateFlow<GameplayUi> = _ui
    private val running get() = manager.process(id).state.value == ServerState.Running

    init {
        viewModelScope.launch {
            val p = withContext(Dispatchers.IO) { readAll() }
            val motd = p["motd"].orEmpty()
            _ui.value = GameplayUi(
                loaded = true, motd = TextFieldValue(motd), savedMotd = motd,
                difficulty = p["difficulty"] ?: "easy", gamemode = p["gamemode"] ?: "survival",
                pvp = p["pvp"] != "false", hardcore = p["hardcore"] == "true", flight = p["allow-flight"] == "true",
                maxPlayers = p["max-players"]?.toIntOrNull() ?: 20, viewDistance = p["view-distance"]?.toIntOrNull() ?: 10,
            )
        }
    }

    /** Writes [values]; [command] applies the change to the running server at once, if there is one. */
    private fun write(values: Map<String, String>, command: String? = null, change: (GameplayUi) -> GameplayUi) = viewModelScope.launch {
        withContext(Dispatchers.IO) { writeAll(values) }
        val live = running && command != null
        if (live) manager.requestSend(id, command)
        _ui.update { change(it).copy(needsRestart = it.needsRestart || (running && !live)) }
    }

    fun editMotd(value: TextFieldValue) = _ui.update { it.copy(motd = value.copy(text = value.text.replace('\n', ' ').take(120))) }

    /** Puts a formatting code (§ + [code]) where the cursor is. */
    fun insertCode(code: Char) = _ui.update {
        val v = it.motd
        val at = v.selection.start.coerceIn(0, v.text.length)
        it.copy(motd = TextFieldValue(v.text.substring(0, at) + "§" + code + v.text.substring(at), TextRange(at + 2)))
    }

    fun saveMotd() { val text = _ui.value.motd.text; write(mapOf("motd" to text)) { it.copy(savedMotd = text) } }
    fun setDifficulty(v: String) = write(mapOf("difficulty" to v), "difficulty $v") { it.copy(difficulty = v) }
    fun setGamemode(v: String) = write(mapOf("gamemode" to v), "defaultgamemode $v") { it.copy(gamemode = v) }
    fun setPvp(v: Boolean) = write(mapOf("pvp" to v.toString())) { it.copy(pvp = v) }
    fun setHardcore(v: Boolean) = write(mapOf("hardcore" to v.toString())) { it.copy(hardcore = v) }
    fun setFlight(v: Boolean) = write(mapOf("allow-flight" to v.toString())) { it.copy(flight = v) }
    fun setMaxPlayers(v: Int) = write(mapOf("max-players" to v.toString())) { it.copy(maxPlayers = v) }
    fun setViewDistance(v: Int) = write(mapOf("view-distance" to v.toString(), "simulation-distance" to minOf(v, 10).toString())) { it.copy(viewDistance = v) }
    fun restart() { manager.requestRestart(id); _ui.update { it.copy(needsRestart = false) } }
}

/** Minecraft's sixteen chat colours by their code. */
private val COLORS = mapOf(
    '0' to 0xFF000000, '1' to 0xFF0000AA, '2' to 0xFF00AA00, '3' to 0xFF00AAAA, '4' to 0xFFAA0000, '5' to 0xFFAA00AA, '6' to 0xFFFFAA00, '7' to 0xFFAAAAAA,
    '8' to 0xFF555555, '9' to 0xFF5555FF, 'a' to 0xFF55FF55, 'b' to 0xFF55FFFF, 'c' to 0xFFFF5555, 'd' to 0xFFFF55FF, 'e' to 0xFFFFFF55, 'f' to 0xFFFFFFFF,
)

/** Renders §-formatted text the way the server list shows it. */
private fun motdPreview(text: String): AnnotatedString = buildAnnotatedString {
    var style = SpanStyle(color = Color(0xFFAAAAAA))
    var i = 0
    val run = StringBuilder()
    fun flush() { if (run.isNotEmpty()) { withStyle(style) { append(run.toString()) }; run.clear() } }
    while (i < text.length) {
        val c = text[i]
        if (c == '§' && i + 1 < text.length) {
            flush()
            val code = text[i + 1].lowercaseChar()
            style = when {
                code in COLORS -> SpanStyle(color = Color(COLORS.getValue(code)))
                code == 'l' -> style.copy(fontWeight = FontWeight.Bold)
                code == 'o' -> style.copy(fontStyle = FontStyle.Italic)
                code == 'n' -> style.copy(textDecoration = TextDecoration.Underline)
                code == 'm' -> style.copy(textDecoration = TextDecoration.LineThrough)
                code == 'r' -> SpanStyle(color = Color(0xFFAAAAAA))
                else -> style
            }
            i += 2
        } else { run.append(c); i++ }
    }
    flush()
}

@Composable
private fun <T> ChoiceRow(title: String, options: List<Pair<T, String>>, selected: T, help: String? = null, pick: (T) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        ExpressiveChoice(options.map { it.first }, selected, { v -> options.first { it.first == v }.second }, onSelect = pick)
        if (help != null) Text(help, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun GameplayTab(proxy: Boolean, vm: GameplayViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    if (proxy) {
        Text(stringResource(R.string.gameplay_proxy), modifier = Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    if (!ui.loaded) return
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        if (ui.needsRestart) HCard(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.tertiaryContainer) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.gameplay_restart), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onTertiaryContainer)
                TextButton(onClick = vm::restart) { Text(stringResource(R.string.restart)) }
            }
        }
        Grouped(title = stringResource(R.string.motd_title)) {
            row {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.motd_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    // The server list as players see it.
                    Box(Modifier.fillMaxWidth().background(Color(0xFF1B1B1B), MaterialTheme.shapes.medium).padding(12.dp)) {
                        Text(motdPreview(ui.motd.text.ifEmpty { "A Minecraft Server" }), fontFamily = FontFamily.Monospace)
                    }
                    OutlinedTextField(value = ui.motd, onValueChange = vm::editMotd, singleLine = true, modifier = Modifier.fillMaxWidth())
                    // 16 Minecraft colours in two neat rows of eight so nothing is clipped off-screen.
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        COLORS.entries.chunked(8).forEach { rowColors ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                rowColors.forEach { (code, color) ->
                                    Box(
                                        Modifier.size(30.dp)
                                            .background(Color(color), CircleShape)
                                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                                            .clickable { vm.insertCode(code) },
                                    )
                                }
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            Triple('l', R.string.motd_bold, Icons.Rounded.FormatBold),
                            Triple('o', R.string.motd_italic, Icons.Rounded.FormatItalic),
                            Triple('r', R.string.motd_reset, Icons.Rounded.FormatClear),
                        ).forEach { (code, label, icon) ->
                            FilledTonalButton(onClick = { vm.insertCode(code) }, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                                Icon(icon, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(label))
                            }
                        }
                    }
                    Button(onClick = vm::saveMotd, enabled = ui.motd.text != ui.savedMotd) { Text(stringResource(R.string.save)) }
                }
            }
        }
        Grouped(title = stringResource(R.string.game_rules)) {
            row {
                ChoiceRow(
                    stringResource(R.string.gameplay_difficulty),
                    listOf("peaceful" to R.string.difficulty_peaceful, "easy" to R.string.difficulty_easy, "normal" to R.string.difficulty_normal, "hard" to R.string.difficulty_hard).map { it.first to stringResource(it.second) },
                    ui.difficulty, pick = vm::setDifficulty,
                )
            }
            row {
                ChoiceRow(
                    stringResource(R.string.gameplay_gamemode),
                    listOf("survival" to R.string.gamemode_survival, "creative" to R.string.gamemode_creative, "adventure" to R.string.gamemode_adventure, "spectator" to R.string.gamemode_spectator).map { it.first to stringResource(it.second) },
                    ui.gamemode, pick = vm::setGamemode,
                )
            }
            row { ChoiceRow(stringResource(R.string.gameplay_max_players), listOf(5, 10, 20, 30, 50).map { it to it.toString() }, ui.maxPlayers, pick = vm::setMaxPlayers) }
            row {
                ChoiceRow(
                    stringResource(R.string.gameplay_view_distance),
                    listOf(4, 6, 8, 10, 12, 16).map { it to it.toString() },
                    ui.viewDistance, help = stringResource(R.string.gameplay_view_distance_help), pick = vm::setViewDistance,
                )
            }
            row { GroupSwitch(stringResource(R.string.gameplay_pvp), stringResource(R.string.gameplay_pvp_help), ui.pvp, icon = Icons.Rounded.Shield, tone = Tone.Primary, onCheckedChange = vm::setPvp) }
            if (!vm.isPumpkin) row { GroupSwitch(stringResource(R.string.gameplay_flight), stringResource(R.string.gameplay_flight_help), ui.flight, icon = Icons.Rounded.Flight, tone = Tone.Tertiary, onCheckedChange = vm::setFlight) }
            row { GroupSwitch(stringResource(R.string.gameplay_hardcore), stringResource(R.string.gameplay_hardcore_help), ui.hardcore, icon = Icons.Rounded.Warning, tone = Tone.Danger, onCheckedChange = vm::setHardcore) }
        }
    }
}
