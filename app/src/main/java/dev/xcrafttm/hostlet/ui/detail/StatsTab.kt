package dev.xcrafttm.hostlet.ui.detail

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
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
import dev.xcrafttm.hostlet.data.ServerEntity
import dev.xcrafttm.hostlet.data.StatDao
import dev.xcrafttm.hostlet.data.StatEntity
import dev.xcrafttm.hostlet.ui.common.formatMb
import dev.xcrafttm.hostlet.ui.common.formatUptime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import javax.inject.Inject

/** What a player did on the server, from the game's own statistics files. */
data class PlayerStats(val name: String, val playSeconds: Long, val deaths: Int, val mobKills: Int, val playerKills: Int, val blocksMined: Long, val distanceMeters: Long, val lastSeen: Long)

/** The window the charts show: [minutes] long, ending at [end] (null: now, and it moves on). */
data class StatsWindow(val minutes: Int = 60, val end: Long? = null)

@HiltViewModel
class StatsViewModel @Inject constructor(
    savedState: SavedStateHandle,
    @ApplicationContext context: Context,
    private val stats: StatDao,
    private val serverSizes: dev.xcrafttm.hostlet.servers.ServerSizes,
) : ViewModel() {
    private val id = savedState.toRoute<ServerRoute>().id
    private val dir = File(context.filesDir, "servers/$id")

    private val _window = MutableStateFlow(StatsWindow())
    val window: StateFlow<StatsWindow> = _window

    /** The moment the window ends: a fixed time, or the clock while it follows the present. */
    private val now = flow { while (true) { emit(System.currentTimeMillis()); delay(15_000) } }

    /** Start and end of what is shown. */
    val span: StateFlow<Pair<Long, Long>> = combine(_window, now) { w, t -> (w.end ?: t).let { end -> end - w.minutes * 60_000L to end } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), System.currentTimeMillis().let { it - 3_600_000L to it })

    @OptIn(ExperimentalCoroutinesApi::class)
    val rows: StateFlow<List<StatEntity>> = span.flatMapLatest { (from, to) -> stats.observe(id, from - 15 * 60_000L, to) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val size = serverSizes.bytes

    fun setRange(minutes: Int) = _window.update { it.copy(minutes = minutes) }
    /** Moves the window by its own length, back ([steps] below zero) or forward; at the present it follows the clock again. */
    fun shift(steps: Int) = _window.update { w ->
        val end = (w.end ?: System.currentTimeMillis()) + steps * w.minutes * 60_000L
        w.copy(end = end.takeIf { it < System.currentTimeMillis() - 30_000 })
    }
    fun toNow() = _window.update { it.copy(end = null) }
    /** Shows the window that starts at [start]. */
    fun startAt(start: Long) = _window.update { w -> w.copy(end = (start + w.minutes * 60_000L).takeIf { it < System.currentTimeMillis() - 30_000 }) }

    private val _players = MutableStateFlow<List<PlayerStats>?>(null)
    /** Null until read. */
    val players: StateFlow<List<PlayerStats>?> = _players

    init { loadPlayers() }

    /** Reads every player's statistics file (the server writes them when players leave and when it saves). */
    fun loadPlayers() = viewModelScope.launch {
        _players.value = withContext(Dispatchers.IO) {
            val names = runCatching {
                Json.parseToJsonElement(File(dir, "usercache.json").readText()).jsonArray.associate { it.jsonObject.getValue("uuid").jsonPrimitive.content to it.jsonObject.getValue("name").jsonPrimitive.content }
            }.getOrDefault(emptyMap())
            val world = File(dir, dev.xcrafttm.hostlet.servers.ServerProperties.read(File(dir, "server.properties"))["level-name"]?.takeIf { it.isNotBlank() } ?: "world")
            // "players/stats" since Minecraft 26, "stats" before.
            listOf(File(world, "players/stats"), File(world, "stats")).firstOrNull { it.isDirectory }?.listFiles().orEmpty().filter { it.extension == "json" }.mapNotNull { file ->
                runCatching {
                    val all = Json.parseToJsonElement(file.readText()).jsonObject["stats"]?.jsonObject ?: return@mapNotNull null
                    val custom = all["minecraft:custom"]?.jsonObject
                    fun custom(key: String) = custom?.get("minecraft:$key")?.jsonPrimitive?.content?.toLongOrNull() ?: 0
                    val distance = custom?.entries?.filter { it.key.endsWith("_one_cm") }?.sumOf { it.value.jsonPrimitive.content.toLongOrNull() ?: 0 } ?: 0
                    PlayerStats(
                        names[file.nameWithoutExtension] ?: file.nameWithoutExtension.take(8),
                        // Counted in game ticks, 20 a second ("play_one_minute" in old versions, despite its name).
                        (custom("play_time").takeIf { it > 0 } ?: custom("play_one_minute")) / 20,
                        custom("deaths").toInt(), custom("mob_kills").toInt(), custom("player_kills").toInt(),
                        all["minecraft:mined"]?.jsonObject?.values?.sumOf { it.jsonPrimitive.content.toLongOrNull() ?: 0 } ?: 0,
                        distance / 100, file.lastModified(),
                    )
                }.getOrNull()
            }.sortedByDescending { it.playSeconds }
        }
    }
}

private val RANGES = listOf(60 to "1 h", 360 to "6 h", 1440 to "24 h", 7 * 1440 to "7 d", 30 * 1440 to "30 d", 365 * 1440 to "1 y")

/**
 * The server's statistics: how much it ran and what it used over a chosen stretch of time, and
 * what its players did. The stretch is one of the ranges, moved back and forth with the arrows
 * or set to a day and time; touching a chart shows the values at that moment.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StatsTab(s: ServerEntity, vm: StatsViewModel = hiltViewModel()) {
    val window by vm.window.collectAsStateWithLifecycle()
    val span by vm.span.collectAsStateWithLifecycle()
    val all by vm.rows.collectAsStateWithLifecycle()
    val sizes by vm.size.collectAsStateWithLifecycle()
    val players by vm.players.collectAsStateWithLifecycle()
    val (from, to) = span
    val rows = remember(all, from) { all.filter { it.time + it.spanSeconds * 1000L > from } }
    var pickDay by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf<Long?>(null) }
    val long = window.minutes > 1440
    val clock = remember(long) { SimpleDateFormat(if (long) "d.M. HH:mm" else "HH:mm", Locale.getDefault()) }
    val day = remember { SimpleDateFormat("EEE d. MMM yyyy", Locale.getDefault()) }
    val time: (Long) -> String = { clock.format(Date(it)) }
    val isApp = dev.xcrafttm.hostlet.servers.Apps.isApp(s.software)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            RANGES.forEach { (minutes, label) -> FilterChip(selected = window.minutes == minutes, onClick = { vm.setRange(minutes) }, label = { Text(label) }) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { vm.shift(-1) }) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, stringResource(R.string.stats_earlier)) }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(day.format(Date(from)) + if (day.format(Date(from)) != day.format(Date(to))) " – " + day.format(Date(to)) else "", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                Text("${SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(from))} – ${SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(to))}" + if (window.end == null) " · " + stringResource(R.string.stats_live) else "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { pickDay = true }) { Icon(Icons.Rounded.CalendarMonth, stringResource(R.string.stats_pick)) }
            IconButton(enabled = window.end != null, onClick = { vm.shift(1) }) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, stringResource(R.string.stats_later)) }
            IconButton(enabled = window.end != null, onClick = vm::toNow) { Icon(Icons.Rounded.SkipNext, stringResource(R.string.stats_now)) }
        }

        // ---- summary
        val length = (to - from).coerceAtLeast(1)
        val ran = rows.sumOf { minOf(it.time + it.spanSeconds * 1000L, to) - maxOf(it.time, from) }.coerceIn(0, length)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Tile(stringResource(R.string.history_running), "${ran * 100 / length} %", formatUptime(ran, seconds = false), Modifier.weight(1f))
            Tile("CPU", if (rows.isEmpty()) "–" else "${rows.map { it.cpu }.average().toInt()} %", rows.maxOfOrNull { it.cpuPeak }?.let { stringResource(R.string.history_peak, "${it.toInt()} %") }, Modifier.weight(1f))
            Tile("RAM", if (rows.isEmpty()) "–" else formatMb(rows.map { it.memoryMb }.average().toInt()), rows.maxOfOrNull { it.memoryPeakMb }?.let { stringResource(R.string.history_peak, formatMb(it)) }, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Tile(stringResource(R.string.stat_network), "↓ ${formatBytes(rows.sumOf { it.rxBytes })}  ↑ ${formatBytes(rows.sumOf { it.txBytes })}", null, Modifier.weight(2f))
            Tile(stringResource(R.string.stat_storage), sizes[s.id]?.let { dev.xcrafttm.hostlet.servers.ServerSizes.format(it) } ?: "–", null, Modifier.weight(1f))
        }

        // ---- when it ran
        val green = Color(0xFF2E9D4F)
        val idle = MaterialTheme.colorScheme.surfaceContainerHighest
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.history_state), style = MaterialTheme.typography.titleSmall)
            Canvas(Modifier.fillMaxWidth().height(18.dp)) {
                val parts = 60
                val part = length / parts
                val gap = 2.dp.toPx()
                val w = (size.width - gap * (parts - 1)) / parts
                for (i in 0 until parts) {
                    val a = from + i * part
                    val on = rows.any { it.time < a + part && it.time + it.spanSeconds * 1000L > a }
                    drawRect(if (on) green else idle, Offset(i * (w + gap), 0f), Size(w, size.height))
                }
            }
        }

        // ---- charts
        if (rows.size < 2) Text(stringResource(R.string.stats_empty), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        else {
            val times = rows.map { it.time }
            // A step longer than three stretches means the server was off in between.
            val gap = rows.maxOf { it.spanSeconds } * 3000L
            val primary = MaterialTheme.colorScheme.primary
            val tertiary = MaterialTheme.colorScheme.tertiary
            val peak = MaterialTheme.colorScheme.error
            val avg = stringResource(R.string.history_average)
            val top = stringResource(R.string.history_peak_short)
            dev.xcrafttm.hostlet.ui.common.HCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Chart("CPU", listOf(Series(rows.map { it.cpu }, primary, avg, filled = true), Series(rows.map { it.cpuPeak }, peak, top, dashed = true)), times, from, to, maxOf(25f, rows.maxOf { it.cpuPeak }), { "${it.toInt()} %" }, time, gap)
                    Chart("RAM", listOf(Series(rows.map { it.memoryMb.toFloat() }, tertiary, avg, filled = true), Series(rows.map { it.memoryPeakMb.toFloat() }, peak, top, dashed = true)), times, from, to, maxOf(s.memoryMb.toFloat(), rows.maxOf { it.memoryPeakMb.toFloat() }), { formatMb(it.toInt()) }, time, gap)
                    Chart(
                        stringResource(R.string.stat_network),
                        listOf(Series(rows.map { it.rxBytes.toFloat() / it.spanSeconds }, primary, "↓", filled = true), Series(rows.map { it.txBytes.toFloat() / it.spanSeconds }, tertiary, "↑", dashed = true)),
                        times, from, to, maxOf(16_384f, rows.maxOf { maxOf(it.rxBytes, it.txBytes).toFloat() / it.spanSeconds }), { formatRate(it.toLong()) }, time, gap,
                    )
                    // The phone's own readings (the same for every server), where they were recorded.
                    if (rows.any { it.temperature > 0f }) Chart(stringResource(R.string.stat_temperature), listOf(Series(rows.map { it.temperature }, peak, filled = true)), times, from, to, maxOf(50f, rows.maxOf { it.temperature }), { "${it.toInt()} °C" }, time, gap)
                    if (rows.any { it.battery >= 0 }) Chart(stringResource(R.string.stat_battery), listOf(Series(rows.map { it.battery.coerceAtLeast(0).toFloat() }, green, filled = true)), times, from, to, 100f, { "${it.toInt()} %" }, time, gap)
                    if (!s.proxy && !isApp) Chart(stringResource(R.string.tab_players), listOf(Series(rows.map { it.players.toFloat() }, green, filled = true)), times, from, to, maxOf(4f, rows.maxOf { it.players.toFloat() }), { "${it.toInt()}" }, time, gap)
                }
            }
            Text(stringResource(R.string.stats_touch_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        // ---- players
        if (!s.proxy && !isApp) {
            Text(stringResource(R.string.stats_players), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 6.dp))
            val list = players
            when {
                list == null -> Unit
                list.isEmpty() -> Text(stringResource(R.string.stats_players_empty), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> dev.xcrafttm.hostlet.ui.common.HCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                        val longest = list.maxOf { it.playSeconds }.coerceAtLeast(1)
                        list.forEach { p ->
                            Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    PlayerHead(p.name, false, 28)
                                    Spacer(Modifier.width(10.dp))
                                    Text(p.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1)
                                    Text(formatUptime(p.playSeconds * 1000, seconds = false), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                                }
                                // Play time against the player who played longest.
                                Canvas(Modifier.fillMaxWidth().height(4.dp)) {
                                    drawRect(idle, size = size)
                                    drawRect(green, size = Size(size.width * p.playSeconds / longest, size.height))
                                }
                                Text(
                                    stringResource(R.string.stats_player_line, p.deaths, p.mobKills + p.playerKills, p.blocksMined, if (p.distanceMeters >= 1000) "%.1f km".format(p.distanceMeters / 1000f) else "${p.distanceMeters} m"),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (pickDay) {
        val state = rememberDatePickerState(initialSelectedDateMillis = from)
        DatePickerDialog(
            onDismissRequest = { pickDay = false },
            confirmButton = { TextButton(enabled = state.selectedDateMillis != null, onClick = { pickTime = state.selectedDateMillis; pickDay = false }) { Text(stringResource(R.string.next)) } },
            dismissButton = { TextButton(onClick = { pickDay = false }) { Text(stringResource(R.string.cancel)) } },
        ) { DatePicker(state) }
    }
    pickTime?.let { utcDay ->
        val start = remember { Calendar.getInstance().apply { timeInMillis = from } }
        val state = rememberTimePickerState(start.get(Calendar.HOUR_OF_DAY), start.get(Calendar.MINUTE), is24Hour = true)
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pickTime = null },
            title = { Text(stringResource(R.string.stats_pick_time)) },
            text = { TimeInput(state) },
            confirmButton = {
                TextButton(onClick = {
                    // The picker gives the day at midnight UTC; the time is meant on that day here.
                    val utc = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply { timeInMillis = utcDay }
                    val local = Calendar.getInstance().apply { set(utc.get(Calendar.YEAR), utc.get(Calendar.MONTH), utc.get(Calendar.DAY_OF_MONTH), state.hour, state.minute, 0); set(Calendar.MILLISECOND, 0) }
                    vm.startAt(local.timeInMillis)
                    pickTime = null
                }) { Text(stringResource(R.string.stats_show)) }
            },
            dismissButton = { TextButton(onClick = { pickTime = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
