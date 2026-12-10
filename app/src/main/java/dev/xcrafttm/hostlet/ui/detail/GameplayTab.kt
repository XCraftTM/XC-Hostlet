package dev.xcrafttm.hostlet.ui.detail

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Backpack
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.EnhancedEncryption
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.FormatBold
import androidx.compose.material.icons.rounded.FormatClear
import androidx.compose.material.icons.rounded.FormatItalic
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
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
import dev.xcrafttm.hostlet.servers.GameruleState
import dev.xcrafttm.hostlet.servers.Gamerules
import dev.xcrafttm.hostlet.servers.PerformanceProfile
import dev.xcrafttm.hostlet.servers.PerformanceTuner
import dev.xcrafttm.hostlet.servers.ServerManager
import dev.xcrafttm.hostlet.servers.ServerProperties
import dev.xcrafttm.hostlet.servers.SoftwareConfigs
import dev.xcrafttm.hostlet.ui.common.Choice as ExpressiveChoice
import dev.xcrafttm.hostlet.ui.common.GroupRow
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
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import javax.inject.Inject

data class GameplayUi(
    val loaded: Boolean = false,
    val motd: TextFieldValue = TextFieldValue(""),
    val savedMotd: String = "",
    val iconVersion: Int = 0,
    val hasIcon: Boolean = false,
    val difficulty: String = "easy",
    val gamemode: String = "survival",
    val pvp: Boolean = true,
    val hardcore: Boolean = false,
    val flight: Boolean = false,
    val maxPlayers: Int = 20,
    val viewDistance: Int = 8,
    val simulationDistance: Int? = null,
    val performance: PerformanceProfile = PerformanceProfile.Balanced,
    val spawnProtection: Int = 16,
    val onlineMode: Boolean = true,
    val allowNether: Boolean = true,
    val spawnMonsters: Boolean = true,
    val spawnAnimals: Boolean = true,
    val forceGamemode: Boolean = false,
    val resourcePackUrl: String = "",
    val savedResourcePackUrl: String = "",
    val requireResourcePack: Boolean = false,
    val gamerules: GameruleState = GameruleState(),
    /** Software-specific toggles (Leaf, Purpur, Paper, Pumpkin). */
    val softwareOptions: List<SoftwareConfigs.Option> = emptyList(),
    val softwareValues: Map<String, Boolean> = emptyMap(),
    /** Something was changed that only applies after a restart. */
    val needsRestart: Boolean = false,
)

/** The settings players notice, read from and written to `server.properties`, `level.dat` and `server-icon.png`. */
@HiltViewModel
class GameplayViewModel @Inject constructor(
    savedState: SavedStateHandle,
    @ApplicationContext private val context: Context,
    private val manager: ServerManager,
    private val dao: dev.xcrafttm.hostlet.data.ServerDao,
) : ViewModel() {
    private val id = savedState.toRoute<ServerRoute>().id
    private val dir = File(context.filesDir, "servers/$id")
    private val file = File(dir, "server.properties")
    val iconFile = File(dir, "server-icon.png")
    private var software: String = ""
    /** Pumpkin has the same settings under other names in `pumpkin.toml`. */
    private val pumpkin: File? = File(dir, "pumpkin.toml").takeIf {
        val sw = runCatching { kotlinx.coroutines.runBlocking { dao.get(id)?.software } }.getOrNull().orEmpty()
        software = sw
        dev.xcrafttm.hostlet.servers.Pumpkin.isPumpkin(sw)
    }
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
            "online-mode" -> Triple(listOf("networking"), "online_mode", value)
            "allow-nether" -> Triple(listOf("world"), "allow_nether", value)
            "spawn-protection" -> Triple(listOf("world"), "spawn_protection", value)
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
            r("networking.java", "simulation_distance")?.let { put("simulation-distance", it) }
            r("networking", "online_mode")?.let { put("online-mode", it) }
            r("world", "allow_nether")?.let { put("allow-nether", it) }
            r("world", "spawn_protection")?.let { put("spawn-protection", it) }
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
            if (software.isBlank()) software = dao.get(id)?.software.orEmpty()
            val swOptions = SoftwareConfigs.optionsFor(software)
            val (p, rules, hasIcon, swValues) = withContext(Dispatchers.IO) {
                Quad(readAll(), if (isPumpkin) GameruleState() else Gamerules.read(dir), iconFile.isFile, SoftwareConfigs.readAll(dir, software))
            }
            val motd = p["motd"].orEmpty()
            val vd = p["view-distance"]?.toIntOrNull() ?: 8
            val sd = p["simulation-distance"]?.toIntOrNull()
            val rp = p["resource-pack"].orEmpty()
            _ui.value = GameplayUi(
                loaded = true, motd = TextFieldValue(motd), savedMotd = motd, hasIcon = hasIcon,
                difficulty = p["difficulty"] ?: "easy", gamemode = p["gamemode"] ?: "survival",
                pvp = p["pvp"] != "false", hardcore = p["hardcore"] == "true", flight = p["allow-flight"] == "true",
                maxPlayers = p["max-players"]?.toIntOrNull() ?: 20, viewDistance = vd, simulationDistance = sd,
                performance = PerformanceProfile.detect(vd, sd),
                spawnProtection = p["spawn-protection"]?.toIntOrNull() ?: 16,
                onlineMode = p["online-mode"] != "false",
                allowNether = p["allow-nether"] != "false",
                spawnMonsters = p["spawn-monsters"] != "false",
                spawnAnimals = p["spawn-animals"] != "false",
                forceGamemode = p["force-gamemode"] == "true",
                resourcePackUrl = rp, savedResourcePackUrl = rp,
                requireResourcePack = p["require-resource-pack"] == "true",
                gamerules = rules,
                softwareOptions = swOptions,
                softwareValues = swValues,
            )
        }
    }

    /** Writes [values]; [command] applies the change to the running server at once, if there is one. */
    private fun write(values: Map<String, String>, command: String? = null, change: (GameplayUi) -> GameplayUi) = viewModelScope.launch {
        withContext(Dispatchers.IO) { writeAll(values) }
        val live = running && command != null
        if (live) manager.requestSend(id, command)
        if (running && !live) manager.markRestartNeeded(id)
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

    /** Center-crops and scales a user-chosen image into Minecraft's required 64x64 `server-icon.png`. */
    fun setServerIcon(uri: Uri) = viewModelScope.launch {
        val ok = withContext(Dispatchers.IO) {
            runCatching {
                val src = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: return@runCatching false
                val side = minOf(src.width, src.height)
                val x = (src.width - side) / 2
                val y = (src.height - side) / 2
                val square = Bitmap.createBitmap(src, x, y, side, side)
                val scaled = Bitmap.createScaledBitmap(square, 64, 64, true)
                dir.mkdirs()
                iconFile.outputStream().use { out -> scaled.compress(Bitmap.CompressFormat.PNG, 100, out) }
                if (square != src) square.recycle()
                if (scaled != square) scaled.recycle()
                src.recycle()
                true
            }.getOrDefault(false)
        }
        if (ok) {
            if (running) manager.markRestartNeeded(id)
            _ui.update { it.copy(hasIcon = true, iconVersion = it.iconVersion + 1, needsRestart = it.needsRestart || running) }
        }
    }

    fun removeServerIcon() = viewModelScope.launch {
        withContext(Dispatchers.IO) { iconFile.delete() }
        if (running) manager.markRestartNeeded(id)
        _ui.update { it.copy(hasIcon = false, iconVersion = it.iconVersion + 1, needsRestart = it.needsRestart || running) }
    }

    fun setDifficulty(v: String) = write(mapOf("difficulty" to v), "difficulty $v") { it.copy(difficulty = v) }
    fun setGamemode(v: String) = write(mapOf("gamemode" to v), "defaultgamemode $v") { it.copy(gamemode = v) }
    fun setPvp(v: Boolean) = write(mapOf("pvp" to v.toString())) { it.copy(pvp = v) }
    fun setHardcore(v: Boolean) = write(mapOf("hardcore" to v.toString())) { it.copy(hardcore = v) }
    fun setFlight(v: Boolean) = write(mapOf("allow-flight" to v.toString())) { it.copy(flight = v) }
    fun setMaxPlayers(v: Int) = write(mapOf("max-players" to v.toString())) { it.copy(maxPlayers = v) }
    fun setViewDistance(v: Int) = write(mapOf("view-distance" to v.toString(), "simulation-distance" to minOf(v, 10).toString())) {
        it.copy(viewDistance = v, simulationDistance = minOf(v, 10), performance = PerformanceProfile.detect(v, minOf(v, 10)))
    }
    fun setSpawnProtection(v: Int) = write(mapOf("spawn-protection" to v.toString())) { it.copy(spawnProtection = v) }
    fun setOnlineMode(v: Boolean) = write(mapOf("online-mode" to v.toString())) { it.copy(onlineMode = v) }
    fun setAllowNether(v: Boolean) = write(mapOf("allow-nether" to v.toString())) { it.copy(allowNether = v) }
    fun setSpawnMonsters(v: Boolean) = write(mapOf("spawn-monsters" to v.toString())) { it.copy(spawnMonsters = v) }
    fun setSpawnAnimals(v: Boolean) = write(mapOf("spawn-animals" to v.toString())) { it.copy(spawnAnimals = v) }
    fun setForceGamemode(v: Boolean) = write(mapOf("force-gamemode" to v.toString())) { it.copy(forceGamemode = v) }

    fun setPerformanceProfile(profile: PerformanceProfile) = viewModelScope.launch {
        withContext(Dispatchers.IO) { PerformanceTuner.apply(dir, software, profile) }
        if (running) manager.markRestartNeeded(id)
        _ui.update {
            it.copy(
                performance = profile,
                viewDistance = profile.viewDistance,
                simulationDistance = profile.simulationDistance,
                needsRestart = it.needsRestart || running,
            )
        }
    }

    fun editResourcePackUrl(v: String) = _ui.update { it.copy(resourcePackUrl = v.trim()) }
    fun setRequireResourcePack(v: Boolean) = write(mapOf("require-resource-pack" to v.toString())) { it.copy(requireResourcePack = v) }
    fun saveResourcePack() = viewModelScope.launch {
        val url = _ui.value.resourcePackUrl.trim()
        val sha1 = if (url.startsWith("http://") || url.startsWith("https://")) {
            withContext(Dispatchers.IO) { computeRemoteSha1(url).orEmpty() }
        } else ""
        withContext(Dispatchers.IO) {
            writeAll(mapOf("resource-pack" to url, "resource-pack-sha1" to sha1))
        }
        if (running) manager.markRestartNeeded(id)
        _ui.update { it.copy(savedResourcePackUrl = url, needsRestart = it.needsRestart || running) }
    }

    private fun computeRemoteSha1(url: String): String? = runCatching {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 8_000
        conn.readTimeout = 15_000
        conn.instanceFollowRedirects = true
        val md = MessageDigest.getInstance("SHA-1")
        conn.inputStream.use { input ->
            val buf = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                total += n
                if (total > 100L * 1024 * 1024) return@runCatching null
                md.update(buf, 0, n)
            }
        }
        md.digest().joinToString("") { "%02x".format(it) }
    }.getOrNull()

    /** Applies a gamerule live via console when running, or directly in `level.dat` when stopped. */
    private fun setGamerule(key: String, value: String, change: (GameruleState) -> GameruleState) = viewModelScope.launch {
        _ui.update { it.copy(gamerules = change(it.gamerules)) }
        if (running) {
            manager.requestSend(id, "gamerule $key $value")
        } else {
            withContext(Dispatchers.IO) { Gamerules.writeOffline(dir, mapOf(key to value)) }
        }
    }

    fun setKeepInventory(v: Boolean) = setGamerule("keepInventory", v.toString()) { it.copy(keepInventory = v) }
    fun setMobGriefing(v: Boolean) = setGamerule("mobGriefing", v.toString()) { it.copy(mobGriefing = v) }
    fun setSleepPercentage(v: Int) = setGamerule("playersSleepingPercentage", v.toString()) { it.copy(playersSleepingPercentage = v) }
    fun setDaylightCycle(v: Boolean) = setGamerule("doDaylightCycle", v.toString()) { it.copy(doDaylightCycle = v) }
    fun setWeatherCycle(v: Boolean) = setGamerule("doWeatherCycle", v.toString()) { it.copy(doWeatherCycle = v) }
    fun setFireTick(v: Boolean) = setGamerule("doFireTick", v.toString()) { it.copy(doFireTick = v) }
    fun setImmediateRespawn(v: Boolean) = setGamerule("doImmediateRespawn", v.toString()) { it.copy(doImmediateRespawn = v) }

    fun setSoftwareOption(opt: SoftwareConfigs.Option, enabled: Boolean) = viewModelScope.launch {
        withContext(Dispatchers.IO) { SoftwareConfigs.write(dir, opt, enabled) }
        if (running) manager.markRestartNeeded(id)
        _ui.update { it.copy(softwareValues = it.softwareValues + (opt.id to enabled), needsRestart = it.needsRestart || running) }
    }

    fun restart() { manager.requestRestart(id); _ui.update { it.copy(needsRestart = false) } }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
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
private fun <T> ChoiceRow(title: String?, options: List<Pair<T, String>>, selected: T, help: String? = null, pick: (T) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (title != null) Text(title, style = MaterialTheme.typography.titleSmall)
        ExpressiveChoice(options.map { it.first }, selected, { v -> options.first { it.first == v }.second }, onSelect = pick)
        if (help != null) Text(help, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun GameplayTab(proxy: Boolean, onProperties: (() -> Unit)? = null, vm: GameplayViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    if (proxy) {
        Text(stringResource(R.string.gameplay_proxy), modifier = Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    if (!ui.loaded) return
    val iconPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> uri?.let(vm::setServerIcon) }
    val iconBitmap = remember(ui.iconVersion, ui.hasIcon) {
        if (ui.hasIcon && vm.iconFile.isFile) runCatching { BitmapFactory.decodeFile(vm.iconFile.absolutePath)?.asImageBitmap() }.getOrNull() else null
    }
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
                    Text(stringResource(if (vm.isPumpkin) R.string.motd_help else R.string.server_icon_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    // The server list as players see it: 64x64 icon + MOTD preview.
                    Row(
                        Modifier.fillMaxWidth().background(Color(0xFF1B1B1B), MaterialTheme.shapes.medium).padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (!vm.isPumpkin) {
                            Box(
                                Modifier.size(56.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF2B2B2B))
                                    .border(1.dp, Color(0xFF444444), RoundedCornerShape(8.dp))
                                    .clickable { iconPicker.launch("image/*") },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (iconBitmap != null) {
                                    Image(iconBitmap, stringResource(R.string.server_icon_title), contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                } else {
                                    Icon(Icons.Rounded.AddPhotoAlternate, stringResource(R.string.server_icon_pick), tint = Color(0xFF9E9E9E))
                                }
                            }
                        }
                        Text(motdPreview(ui.motd.text.ifEmpty { "A Minecraft Server" }), fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f))
                    }
                    if (!vm.isPumpkin) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(onClick = { iconPicker.launch("image/*") }, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                                Icon(Icons.Rounded.AddPhotoAlternate, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.server_icon_pick))
                            }
                            if (ui.hasIcon) TextButton(onClick = vm::removeServerIcon) {
                                Icon(Icons.Rounded.Delete, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.server_icon_remove))
                            }
                        }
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
        Grouped(title = stringResource(R.string.perf_title)) {
            row {
                val help = when (ui.performance) {
                    PerformanceProfile.Cool -> R.string.perf_cool_help
                    PerformanceProfile.Balanced -> R.string.perf_balanced_help
                    PerformanceProfile.Full -> R.string.perf_full_help
                }
                ChoiceRow(
                    null,
                    listOf(
                        PerformanceProfile.Cool to stringResource(R.string.perf_cool),
                        PerformanceProfile.Balanced to stringResource(R.string.perf_balanced),
                        PerformanceProfile.Full to stringResource(R.string.perf_full),
                    ),
                    ui.performance,
                    help = stringResource(help),
                    pick = vm::setPerformanceProfile,
                )
            }
            row {
                ChoiceRow(
                    stringResource(R.string.gameplay_view_distance),
                    listOf(4, 6, 8, 10, 12, 16).map { it to it.toString() },
                    ui.viewDistance, help = stringResource(R.string.gameplay_view_distance_help), pick = vm::setViewDistance,
                )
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
            row { GroupSwitch(stringResource(R.string.gameplay_pvp), stringResource(R.string.gameplay_pvp_help), ui.pvp, icon = Icons.Rounded.Shield, tone = Tone.Primary, onCheckedChange = vm::setPvp) }
            if (!vm.isPumpkin) row { GroupSwitch(stringResource(R.string.gameplay_flight), stringResource(R.string.gameplay_flight_help), ui.flight, icon = Icons.Rounded.Flight, tone = Tone.Tertiary, onCheckedChange = vm::setFlight) }
            row { GroupSwitch(stringResource(R.string.gameplay_hardcore), stringResource(R.string.gameplay_hardcore_help), ui.hardcore, icon = Icons.Rounded.Warning, tone = Tone.Danger, onCheckedChange = vm::setHardcore) }
            if (vm.isPumpkin) {
                row { GroupSwitch(stringResource(R.string.game_online), stringResource(R.string.game_online_help), ui.onlineMode, icon = Icons.Rounded.VerifiedUser, tone = Tone.Primary, onCheckedChange = vm::setOnlineMode) }
                row { GroupSwitch(stringResource(R.string.gameplay_nether), stringResource(R.string.gameplay_nether_help), ui.allowNether, icon = Icons.Rounded.Whatshot, tone = Tone.Danger, onCheckedChange = vm::setAllowNether) }
            }
        }
        if (ui.softwareOptions.isNotEmpty()) {
            Grouped(title = stringResource(R.string.software_tuning_title)) {
                ui.softwareOptions.forEach { opt ->
                    val meta = softwareOptionMeta(opt.id)
                    row {
                        GroupSwitch(
                            stringResource(meta.title),
                            stringResource(meta.help),
                            ui.softwareValues[opt.id] ?: opt.defaultOn,
                            icon = meta.icon,
                            tone = meta.tone,
                            onCheckedChange = { vm.setSoftwareOption(opt, it) },
                        )
                    }
                }
            }
        }
        if (!vm.isPumpkin) {
            Grouped(title = stringResource(R.string.gamerules_title)) {
                if (!ui.gamerules.available) {
                    row {
                        Text(
                            stringResource(R.string.gamerules_uncreated),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                } else {
                    val g = ui.gamerules
                    row { GroupSwitch(stringResource(R.string.gamerule_keep_inventory), stringResource(R.string.gamerule_keep_inventory_help), g.keepInventory, icon = Icons.Rounded.Backpack, tone = Tone.Primary, onCheckedChange = vm::setKeepInventory) }
                    row { GroupSwitch(stringResource(R.string.gamerule_mob_griefing), stringResource(R.string.gamerule_mob_griefing_help), g.mobGriefing, icon = Icons.Rounded.Security, tone = Tone.Danger, onCheckedChange = vm::setMobGriefing) }
                    row {
                        val sleepChoice = when {
                            g.playersSleepingPercentage <= 1 -> 0
                            g.playersSleepingPercentage <= 50 -> 50
                            else -> 100
                        }
                        ChoiceRow(
                            stringResource(R.string.gamerule_sleep),
                            listOf(
                                0 to stringResource(R.string.gamerule_sleep_one),
                                50 to stringResource(R.string.gamerule_sleep_half),
                                100 to stringResource(R.string.gamerule_sleep_all),
                            ),
                            sleepChoice,
                            pick = vm::setSleepPercentage,
                        )
                    }
                    row { GroupSwitch(stringResource(R.string.gamerule_daylight), stringResource(R.string.gamerule_daylight_help), g.doDaylightCycle, icon = Icons.Rounded.WbSunny, tone = Tone.Secondary, onCheckedChange = vm::setDaylightCycle) }
                    row { GroupSwitch(stringResource(R.string.gamerule_weather), stringResource(R.string.gamerule_weather_help), g.doWeatherCycle, icon = Icons.Rounded.Cloud, tone = Tone.Secondary, onCheckedChange = vm::setWeatherCycle) }
                    row { GroupSwitch(stringResource(R.string.gamerule_fire), stringResource(R.string.gamerule_fire_help), g.doFireTick, icon = Icons.Rounded.LocalFireDepartment, tone = Tone.Danger, onCheckedChange = vm::setFireTick) }
                    row { GroupSwitch(stringResource(R.string.gamerule_respawn), stringResource(R.string.gamerule_respawn_help), g.doImmediateRespawn, icon = Icons.Rounded.Replay, tone = Tone.Tertiary, onCheckedChange = vm::setImmediateRespawn) }
                }
            }
            Grouped(title = stringResource(R.string.gameplay_world_toggles)) {
                row {
                    val off = stringResource(R.string.gameplay_spawn_off)
                    val choices = listOf(0, 4, 8, 16)
                    val selected = choices.minBy { kotlin.math.abs(it - ui.spawnProtection) }
                    ChoiceRow(
                        stringResource(R.string.gameplay_spawn_protection),
                        choices.map { it to if (it == 0) off else it.toString() },
                        selected,
                        help = stringResource(R.string.gameplay_spawn_protection_help),
                        pick = vm::setSpawnProtection,
                    )
                }
                row { GroupSwitch(stringResource(R.string.game_online), stringResource(R.string.game_online_help), ui.onlineMode, icon = Icons.Rounded.VerifiedUser, tone = Tone.Primary, onCheckedChange = vm::setOnlineMode) }
                row { GroupSwitch(stringResource(R.string.gameplay_nether), stringResource(R.string.gameplay_nether_help), ui.allowNether, icon = Icons.Rounded.Whatshot, tone = Tone.Danger, onCheckedChange = vm::setAllowNether) }
                row { GroupSwitch(stringResource(R.string.gameplay_monsters), checked = ui.spawnMonsters, icon = Icons.Rounded.BugReport, tone = Tone.Secondary, onCheckedChange = vm::setSpawnMonsters) }
                row { GroupSwitch(stringResource(R.string.gameplay_animals), checked = ui.spawnAnimals, icon = Icons.Rounded.Pets, tone = Tone.Tertiary, onCheckedChange = vm::setSpawnAnimals) }
                row { GroupSwitch(stringResource(R.string.gameplay_force_gamemode), stringResource(R.string.gameplay_force_gamemode_help), ui.forceGamemode, icon = Icons.Rounded.SportsEsports, tone = Tone.Secondary, onCheckedChange = vm::setForceGamemode) }
            }
            Grouped(title = stringResource(R.string.gameplay_resource_pack)) {
                row {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = ui.resourcePackUrl,
                            onValueChange = vm::editResourcePackUrl,
                            label = { Text(stringResource(R.string.gameplay_resource_pack_url)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(onClick = vm::saveResourcePack, enabled = ui.resourcePackUrl != ui.savedResourcePackUrl) {
                            Text(stringResource(R.string.save))
                        }
                    }
                }
                row { GroupSwitch(stringResource(R.string.gameplay_resource_pack_require), stringResource(R.string.gameplay_resource_pack_require_help), ui.requireResourcePack, icon = Icons.Rounded.Inventory2, tone = Tone.Secondary, onCheckedChange = vm::setRequireResourcePack) }
            }
            if (onProperties != null) Grouped {
                row(onClick = onProperties) {
                    GroupRow(
                        Icons.Rounded.EditNote,
                        stringResource(R.string.gameplay_all_properties),
                        stringResource(R.string.gameplay_all_properties_help),
                        tone = Tone.Primary,
                        trailing = { Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                    )
                }
            }
        }
    }
}

private data class SoftwareOptionMeta(
    val title: Int,
    val help: Int,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val tone: Tone,
)

private fun softwareOptionMeta(id: String): SoftwareOptionMeta = when (id) {
    "leaf_async_pathfinding" -> SoftwareOptionMeta(R.string.tune_leaf_pathfinding, R.string.tune_leaf_pathfinding_help, Icons.Rounded.Speed, Tone.Primary)
    "leaf_async_mob_spawning" -> SoftwareOptionMeta(R.string.tune_leaf_mob_spawning, R.string.tune_leaf_mob_spawning_help, Icons.Rounded.BugReport, Tone.Primary)
    "leaf_async_playerdata" -> SoftwareOptionMeta(R.string.tune_leaf_playerdata, R.string.tune_leaf_playerdata_help, Icons.Rounded.Speed, Tone.Secondary)
    "purpur_silk_spawners" -> SoftwareOptionMeta(R.string.tune_purpur_silk_spawners, R.string.tune_purpur_silk_spawners_help, Icons.Rounded.BugReport, Tone.Tertiary)
    "purpur_infinite_lava" -> SoftwareOptionMeta(R.string.tune_purpur_infinite_lava, R.string.tune_purpur_infinite_lava_help, Icons.Rounded.Whatshot, Tone.Danger)
    "purpur_anvil_colors" -> SoftwareOptionMeta(R.string.tune_purpur_anvil_colors, R.string.tune_purpur_anvil_colors_help, Icons.Rounded.Palette, Tone.Primary)
    "purpur_big_enderchest" -> SoftwareOptionMeta(R.string.tune_purpur_big_enderchest, R.string.tune_purpur_big_enderchest_help, Icons.Rounded.Inventory2, Tone.Secondary)
    "paper_anti_xray" -> SoftwareOptionMeta(R.string.tune_paper_anti_xray, R.string.tune_paper_anti_xray_help, Icons.Rounded.VisibilityOff, Tone.Primary)
    "paper_optimize_explosions" -> SoftwareOptionMeta(R.string.tune_paper_explosions, R.string.tune_paper_explosions_help, Icons.Rounded.LocalFireDepartment, Tone.Tertiary)
    "paper_fast_redstone" -> SoftwareOptionMeta(R.string.tune_paper_redstone, R.string.tune_paper_redstone_help, Icons.Rounded.Bolt, Tone.Secondary)
    "pumpkin_encryption" -> SoftwareOptionMeta(R.string.tune_pumpkin_encryption, R.string.tune_pumpkin_encryption_help, Icons.Rounded.EnhancedEncryption, Tone.Primary)
    "pumpkin_compression" -> SoftwareOptionMeta(R.string.tune_pumpkin_compression, R.string.tune_pumpkin_compression_help, Icons.Rounded.Compress, Tone.Secondary)
    "pumpkin_rcon" -> SoftwareOptionMeta(R.string.tune_pumpkin_rcon, R.string.tune_pumpkin_rcon_help, Icons.Rounded.Terminal, Tone.Tertiary)
    "pumpkin_query" -> SoftwareOptionMeta(R.string.tune_pumpkin_query, R.string.tune_pumpkin_query_help, Icons.Rounded.QueryStats, Tone.Secondary)
    else -> SoftwareOptionMeta(R.string.software_tuning_title, R.string.software_tuning_title, Icons.Rounded.Speed, Tone.Secondary)
}
