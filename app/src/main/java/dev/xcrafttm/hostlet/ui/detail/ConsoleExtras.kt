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
                    val line = curve(values, max, size.height, share = 0.5f) { size.width + (it - (values.size - 1) + glide) * step }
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
            if (!running || last == null) StatCard(stringResource(R.string.stat_ram_limit), formatMb(s.memoryMb), Modifier.weight(1f))
            StatCard(stringResource(R.string.stat_storage), size?.let { dev.xcrafttm.hostlet.servers.ServerSizes.format(it) } ?: "–", Modifier.weight(1f))
            usage?.takeIf { running }?.let { StatCard(stringResource(R.string.card_uptime), dev.xcrafttm.hostlet.ui.common.formatUptime(now - it.second), Modifier.weight(1f)) }
        }
    }
}
