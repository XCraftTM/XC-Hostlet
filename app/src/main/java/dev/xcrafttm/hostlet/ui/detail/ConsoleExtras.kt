package dev.xcrafttm.hostlet.ui.detail

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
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

/** One line over time, scaled to [max]. */
@Composable
private fun Chart(title: String, value: String, values: List<Float>, max: Float, color: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Text(value, style = MaterialTheme.typography.titleSmall, color = color)
        }
        val grid = MaterialTheme.colorScheme.outlineVariant
        Canvas(Modifier.fillMaxWidth().height(72.dp)) {
            drawLine(grid, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            drawLine(grid, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx())
            if (values.size < 2 || max <= 0f) return@Canvas
            val step = size.width / (values.size - 1)
            val path = Path()
            values.forEachIndexed { i, v ->
                val y = size.height - (v / max).coerceIn(0f, 1f) * size.height
                if (i == 0) path.moveTo(0f, y) else path.lineTo(i * step, y)
            }
            drawPath(path, color, style = Stroke(2.dp.toPx()))
        }
    }
}

/** CPU, memory and players of the running server over the last 30 minutes or 2 hours. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HistorySheet(vm: ServerDetailViewModel, s: ServerEntity, onDismiss: () -> Unit) {
    val all by vm.history.collectAsStateWithLifecycle()
    var minutes by remember { mutableStateOf(30) }
    val samples: List<Sample> = remember(all, minutes) {
        val from = System.currentTimeMillis() - minutes * 60_000L
        all.filter { it.time >= from }
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = minutes == 30, onClick = { minutes = 30 }, label = { Text(stringResource(R.string.minutes_short, 30)) })
                FilterChip(selected = minutes == 120, onClick = { minutes = 120 }, label = { Text(stringResource(R.string.hours_short, 2)) })
            }
            if (samples.size < 2) Text(stringResource(R.string.history_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
            val last = samples.lastOrNull()
            Chart("CPU", "${last?.cpuPercent?.toInt() ?: 0} %", samples.map { it.cpuPercent }, maxOf(25f, samples.maxOfOrNull { it.cpuPercent } ?: 0f), MaterialTheme.colorScheme.primary)
            Chart("RAM", "${formatMb(last?.memoryMb ?: 0)} / ${formatMb(s.memoryMb)}", samples.map { it.memoryMb.toFloat() }, maxOf(s.memoryMb.toFloat(), samples.maxOfOrNull { it.memoryMb.toFloat() } ?: 0f), MaterialTheme.colorScheme.tertiary)
            Chart(stringResource(R.string.tab_players), "${last?.players ?: 0}", samples.map { it.players.toFloat() }, maxOf(4f, samples.maxOfOrNull { it.players.toFloat() } ?: 0f), Color(0xFF2E9D4F))
        }
    }
}
