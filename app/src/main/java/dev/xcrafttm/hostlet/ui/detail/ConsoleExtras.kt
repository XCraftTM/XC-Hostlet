package dev.xcrafttm.hostlet.ui.detail

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.xcrafttm.hostlet.R
import dev.xcrafttm.hostlet.data.ServerEntity
import dev.xcrafttm.hostlet.servers.Sample
import dev.xcrafttm.hostlet.ui.common.formatMb

/** Completions for the command line: (label on the chip, whole command line after a tap). */
internal object Suggest {
    private val COMMANDS = listOf(
        "list", "say", "whitelist", "op", "deop", "kick", "ban", "pardon", "tp", "gamemode", "give", "time", "weather",
        "difficulty", "gamerule", "save-all", "tps", "plugins", "version", "seed", "kill", "effect", "xp", "help", "stop",
    )
    private val ARGUMENTS = mapOf(
        "whitelist" to listOf("add", "remove", "list", "on", "off", "reload"),
        "gamemode" to listOf("survival", "creative", "adventure", "spectator"),
        "time" to listOf("set day", "set night", "set noon", "add 1000"),
        "weather" to listOf("clear", "rain", "thunder"),
        "difficulty" to listOf("peaceful", "easy", "normal", "hard"),
        "gamerule" to listOf("keepInventory true", "keepInventory false", "doDaylightCycle false", "mobGriefing false", "playersSleepingPercentage 1"),
        "save-all" to listOf("flush"),
    )
    /** Commands whose next word is a player. */
    private val PLAYER_FIRST = setOf("op", "deop", "kick", "ban", "pardon", "tp", "give", "kill", "effect", "xp", "msg", "tell")

    fun complete(line: String, online: Set<String>): List<Pair<String, String>> {
        val text = line.trimStart().removePrefix("/")
        if (text.isEmpty()) return emptyList()
        val words = text.split(' ')
        if (words.size == 1) return COMMANDS.filter { it.startsWith(words[0], ignoreCase = true) && it != words[0] }.take(8).map { it to "$it " }
        val command = words[0].lowercase()
        val last = words.last()
        val head = text.substring(0, text.length - last.length)
        val options = buildList {
            if (words.size == 2) addAll(ARGUMENTS[command].orEmpty())
            val wantsPlayer = (words.size == 2 && command in PLAYER_FIRST) ||
                (words.size == 3 && ((command == "whitelist" && words[1] in setOf("add", "remove")) || command == "gamemode"))
            if (wantsPlayer) addAll(online.sorted())
        }
        return options.filter { it.startsWith(last, ignoreCase = true) && !it.equals(last, ignoreCase = true) }.take(8).map { it to "$head$it " }
    }
}

/** A curve through [values] (scaled to [max], using the lower [share] of the height) that bends softly instead of in corners. */
private fun curve(values: List<Float>, max: Float, width: Float, height: Float, share: Float = 1f, x: (Int) -> Float): Path {
    val path = Path()
    var px = 0f
    var py = 0f
    values.forEachIndexed { i, v ->
        val cx = x(i)
        val cy = height - (v / max).coerceIn(0f, 1f) * height * share
        if (i == 0) path.moveTo(cx, cy) else { val mid = (px + cx) / 2; path.cubicTo(mid, py, mid, cy, cx, cy) }
        px = cx; py = cy
    }
    return path
}

/** One series of a [Chart]. */
private data class Series(val values: List<Float>, val color: Color, val dashed: Boolean = false, val filled: Boolean = false)

/** Lines over time, scaled to [max], with the range's start and end below. */
@Composable
private fun Chart(title: String, value: String, series: List<Series>, max: Float, from: String = "", to: String = "", legend: List<Pair<String, Color>> = emptyList()) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Text(value, style = MaterialTheme.typography.titleSmall, color = series.firstOrNull()?.color ?: Color.Unspecified)
        }
        val grid = MaterialTheme.colorScheme.outlineVariant
        Canvas(Modifier.fillMaxWidth().height(84.dp)) {
            drawLine(grid, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            drawLine(grid.copy(alpha = 0.5f), Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 1.dp.toPx())
            drawLine(grid, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx())
            if (max <= 0f) return@Canvas
            series.forEach { line ->
                if (line.values.size < 2) return@forEach
                val step = size.width / (line.values.size - 1)
                val path = curve(line.values, max, size.width, size.height) { it * step }
                if (line.filled) drawPath(Path().apply { addPath(path); lineTo(size.width, size.height); lineTo(0f, size.height); close() }, line.color.copy(alpha = 0.14f))
                drawPath(path, line.color, style = Stroke(2.dp.toPx(), pathEffect = if (line.dashed) androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(8f, 8f)) else null))
            }
        }
        Row {
            Text(from, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center) {
                legend.forEach { (name, color) -> Text("━ $name  ", style = MaterialTheme.typography.labelSmall, color = color) }
            }
            Text(to, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
        }
    }
}

/** What the history shows of one moment, whichever store it came from. */
private data class Point(val time: Long, val cpu: Float, val cpuPeak: Float, val memoryMb: Int, val memoryPeakMb: Int, val rx: Float, val tx: Float, val rxBytes: Long, val txBytes: Long, val players: Int, val spanMs: Long)

@Composable
private fun Tile(label: String, value: String, note: String?, modifier: Modifier) {
    Column(modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.shapes.medium).padding(horizontal = 10.dp, vertical = 8.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall, maxLines = 1)
        if (note != null) Text(note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline, maxLines = 1)
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1L shl 30 -> "%.1f GB".format(bytes / (1L shl 30).toFloat())
    bytes >= 1L shl 20 -> "%.1f MB".format(bytes / (1L shl 20).toFloat())
    else -> "%d KB".format(bytes shr 10)
}

/**
 * The server's resource history: how much of the time it ran, and load, memory, network and
 * players over the last 30 minutes, 2 hours (every 15 seconds) or day (every minute).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HistorySheet(vm: ServerDetailViewModel, s: ServerEntity, onDismiss: () -> Unit) {
    val samples by vm.history.collectAsStateWithLifecycle()
    val day by vm.minutes.collectAsStateWithLifecycle()
    val storage by vm.size.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(Unit) { vm.loadMinutes() }
    var minutes by remember { mutableStateOf(30) }
    val now = System.currentTimeMillis()
    val from = now - minutes * 60_000L
    val points: List<Point> = remember(samples, day, minutes) {
        if (minutes <= 120) samples.filter { it.time >= from }.map { Point(it.time, it.cpuPercent, it.cpuPercent, it.memoryMb, it.memoryMb, it.rx.toFloat(), it.tx.toFloat(), it.rx * 15, it.tx * 15, it.players, 15_000) }
        else day.filter { it.time >= from }.map { Point(it.time, it.cpu, it.cpuPeak, it.memoryMb, it.memoryPeakMb, it.rxBytes / 60f, it.txBytes / 60f, it.rxBytes, it.txBytes, it.players, 60_000) }
    }
    val clock = remember { java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()) }
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val peak = MaterialTheme.colorScheme.error
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(stringResource(R.string.history_title), style = MaterialTheme.typography.titleLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = minutes == 30, onClick = { minutes = 30 }, label = { Text(stringResource(R.string.minutes_short, 30)) })
                FilterChip(selected = minutes == 120, onClick = { minutes = 120 }, label = { Text(stringResource(R.string.hours_short, 2)) })
                FilterChip(selected = minutes == 1440, onClick = { minutes = 1440 }, label = { Text(stringResource(R.string.hours_short, 24)) })
            }
            // How much of the range the server ran, and when: one bar, split into parts.
            val ran = points.sumOf { it.spanMs }.coerceAtMost(minutes * 60_000L)
            val share = (ran * 100 / (minutes * 60_000L)).toInt()
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Tile(stringResource(R.string.history_running), "$share %", null, Modifier.weight(1f))
                Tile("CPU", if (points.isEmpty()) "–" else "${points.map { it.cpu }.average().toInt()} %", points.maxOfOrNull { it.cpuPeak }?.let { stringResource(R.string.history_peak, "${it.toInt()} %") }, Modifier.weight(1f))
                Tile("RAM", if (points.isEmpty()) "–" else formatMb(points.map { it.memoryMb }.average().toInt()), points.maxOfOrNull { it.memoryPeakMb }?.let { stringResource(R.string.history_peak, formatMb(it)) }, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Tile(stringResource(R.string.stat_network), "↓ ${formatBytes(points.sumOf { it.rxBytes })}  ↑ ${formatBytes(points.sumOf { it.txBytes })}", null, Modifier.weight(2f))
                Tile(stringResource(R.string.stat_storage), storage?.let { dev.xcrafttm.hostlet.servers.ServerSizes.format(it) } ?: "–", null, Modifier.weight(1f))
            }
            val running = Color(0xFF2E9D4F)
            val idle = MaterialTheme.colorScheme.surfaceContainerHighest
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.history_state), style = MaterialTheme.typography.titleSmall)
                Canvas(Modifier.fillMaxWidth().height(18.dp)) {
                    val parts = 60
                    val part = (now - from) / parts
                    val gap = 2.dp.toPx()
                    val w = (size.width - gap * (parts - 1)) / parts
                    for (i in 0 until parts) {
                        val on = points.any { it.time >= from + i * part - it.spanMs && it.time < from + (i + 1) * part }
                        drawRect(if (on) running else idle, Offset(i * (w + gap), 0f), androidx.compose.ui.geometry.Size(w, size.height))
                    }
                }
                Row {
                    Text(clock.format(java.util.Date(from)), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                    Text(clock.format(java.util.Date(now)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                }
            }
            if (points.size < 2) Text(stringResource(R.string.history_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
            else {
                val start = clock.format(java.util.Date(points.first().time))
                val end = clock.format(java.util.Date(points.last().time))
                val last = points.last()
                val twoLines = minutes > 120
                Chart(
                    "CPU", "${last.cpu.toInt()} %",
                    listOfNotNull(Series(points.map { it.cpu }, primary, filled = true), if (twoLines) Series(points.map { it.cpuPeak }, peak, dashed = true) else null),
                    maxOf(25f, points.maxOf { it.cpuPeak }), start, end,
                    if (twoLines) listOf(stringResource(R.string.history_average) to primary, stringResource(R.string.history_peak_short) to peak) else emptyList(),
                )
                Chart(
                    "RAM", "${formatMb(last.memoryMb)} / ${formatMb(s.memoryMb)}",
                    listOfNotNull(Series(points.map { it.memoryMb.toFloat() }, tertiary, filled = true), if (twoLines) Series(points.map { it.memoryPeakMb.toFloat() }, peak, dashed = true) else null),
                    maxOf(s.memoryMb.toFloat(), points.maxOf { it.memoryPeakMb.toFloat() }), start, end,
                )
                Chart(
                    stringResource(R.string.stat_network), "↓ ${formatRate(last.rx.toLong())}  ↑ ${formatRate(last.tx.toLong())}",
                    listOf(Series(points.map { it.rx }, primary, filled = true), Series(points.map { it.tx }, tertiary, dashed = true)),
                    maxOf(16_384f, points.maxOf { maxOf(it.rx, it.tx) }), start, end,
                    listOf("↓" to primary, "↑" to tertiary),
                )
                if (!s.proxy && !dev.xcrafttm.hostlet.servers.Apps.isApp(s.software)) Chart(
                    stringResource(R.string.tab_players), "${last.players}", listOf(Series(points.map { it.players.toFloat() }, running, filled = true)),
                    maxOf(4f, points.maxOf { it.players.toFloat() }), start, end,
                )
            }
        }
    }
}

private fun formatRate(bytesPerSecond: Long): String = when {
    bytesPerSecond >= 1L shl 20 -> "%.1f MB/s".format(bytesPerSecond / (1L shl 20).toFloat())
    bytesPerSecond >= 1L shl 10 -> "%d KB/s".format(bytesPerSecond shr 10)
    else -> "$bytesPerSecond B/s"
}

/** A stat on a card; [lines] are drawn behind it as filled graphs (each with its own colour, all scaled to [max]). */
@Composable
private fun StatCard(label: String, value: String, modifier: Modifier, lines: List<Pair<List<Float>, Color>> = emptyList(), max: Float = 0f, onClick: (() -> Unit)? = null) {
    androidx.compose.material3.Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.medium,
        modifier = modifier.then(if (onClick != null) Modifier.clip(MaterialTheme.shapes.medium).clickable(onClick = onClick) else Modifier),
    ) {
        androidx.compose.foundation.layout.Box {
            // The graph glides: between two readings it moves one step to the left, so a new
            // value slides in from the right instead of jumping there. When a reading arrived is
            // noted while composing (not a frame later), or the graph would jump ahead and back.
            val arrived = remember(lines.firstOrNull()?.first) { System.nanoTime() }
            var frame by remember { androidx.compose.runtime.mutableLongStateOf(System.nanoTime()) }
            androidx.compose.runtime.LaunchedEffect(lines.isNotEmpty()) {
                while (lines.isNotEmpty()) androidx.compose.runtime.withFrameNanos { frame = System.nanoTime() }
            }
            if (lines.isNotEmpty() && max > 0f) Canvas(Modifier.matchParentSize().clip(MaterialTheme.shapes.medium)) {
                // One step per reading: the glide takes exactly as long as the next reading is away.
                val glide = 1f - ((frame - arrived) / (ServerDetailViewModel.LIVE_INTERVAL_MS * 1_000_000f)).coerceIn(0f, 1f)
                // Always the same number of steps across the card: the graph grows in from the
                // right while there are few readings, and never changes its scale.
                val step = size.width / (ServerDetailViewModel.LIVE_SAMPLES - 2)
                lines.forEach { (values, color) ->
                    if (values.size < 2) return@forEach
                    // The newest value waits one step beyond the right edge and glides in.
                    val line = curve(values, max, size.width, size.height, share = 0.5f) { size.width + (it - (values.size - 1) + glide) * step }
                    val left = size.width + (-(values.size - 1) + glide) * step
                    val area = Path().apply { addPath(line); lineTo(size.width + step, size.height); lineTo(left, size.height); close() }
                    drawPath(area, color.copy(alpha = 0.16f))
                    drawPath(line, color.copy(alpha = 0.55f), style = Stroke(1.5.dp.toPx()))
                }
            }
            // Cards with a graph are a little taller: the line runs below the numbers.
            Column(Modifier.padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = if (lines.isEmpty()) 8.dp else 26.dp)) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(value, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
        }
    }
}

/**
 * The server's numbers as cards: load, memory and network with their course of the last minutes
 * behind them, storage and uptime as plain values. A tap on a graph card opens the long history.
 */
@Composable
internal fun StatCards(vm: ServerDetailViewModel, s: ServerEntity, running: Boolean, onHistory: () -> Unit) {
    val live by vm.live.collectAsStateWithLifecycle()
    val usage by vm.usage.collectAsStateWithLifecycle()
    val size by vm.size.collectAsStateWithLifecycle()
    // The uptime counts every second, not only when a new reading arrives.
    val now by androidx.compose.runtime.produceState(System.currentTimeMillis(), running) {
        while (true) { value = System.currentTimeMillis(); kotlinx.coroutines.delay(1000) }
    }
    val last = live.lastOrNull()
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    Column(Modifier.padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (running && last != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StatCard("CPU", "${last.cpuPercent.toInt()} %", Modifier.weight(1f), listOf(live.map { it.cpuPercent } to primary), maxOf(25f, live.maxOf { it.cpuPercent }), onHistory)
                StatCard("RAM", "${formatMb(last.memoryMb)} / ${formatMb(s.memoryMb)}", Modifier.weight(1f), listOf(live.map { it.memoryMb.toFloat() } to tertiary), maxOf(s.memoryMb.toFloat(), live.maxOf { it.memoryMb.toFloat() }), onHistory)
            }
            StatCard(
                stringResource(R.string.stat_network), "↓ ${formatRate(last.rxPerSecond)}   ↑ ${formatRate(last.txPerSecond)}", Modifier.fillMaxWidth(),
                listOf(live.map { it.rxPerSecond.toFloat() } to primary, live.map { it.txPerSecond.toFloat() } to tertiary),
                maxOf(16_384f, live.maxOf { maxOf(it.rxPerSecond, it.txPerSecond).toFloat() }),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (!running || last == null) StatCard("RAM", formatMb(s.memoryMb), Modifier.weight(1f))
            StatCard(stringResource(R.string.stat_storage), size?.let { dev.xcrafttm.hostlet.servers.ServerSizes.format(it) } ?: "–", Modifier.weight(1f))
            usage?.takeIf { running }?.let { StatCard(stringResource(R.string.card_uptime), dev.xcrafttm.hostlet.ui.common.formatUptime(now - it.second), Modifier.weight(1f)) }
        }
    }
}
