package dev.xcrafttm.hostlet.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.SubcomposeAsyncImage
import dev.xcrafttm.hostlet.R
import dev.xcrafttm.hostlet.data.InstallState
import dev.xcrafttm.hostlet.mcjars.SoftwareType
import dev.xcrafttm.hostlet.server.ServerState
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** The software's icon from mcjars, or its initial on its color. */
@Composable
fun SoftwareIcon(id: String, type: SoftwareType?, size: Dp = 48.dp, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(size / 4)
    // What mcjars does not list (Pumpkin, Node.js, Python) has its project's own picture.
    val own = if (type == null) dev.xcrafttm.hostlet.servers.SoftwareCatalog.ownIcon(id) else null
    val color = type?.color?.let { runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull() }
        ?: dev.xcrafttm.hostlet.servers.SoftwareCatalog.ownColor(id)?.let { Color(it) } ?: MaterialTheme.colorScheme.secondaryContainer
    val fallback = @Composable {
        Box(Modifier.size(size).clip(shape).background(color), contentAlignment = Alignment.Center) {
            Text(dev.xcrafttm.hostlet.servers.SoftwareCatalog.name(id, type).take(1), color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
        }
    }
    val icon = type?.icon ?: own
    if (icon == null) fallback() else SubcomposeAsyncImage(
        model = icon,
        contentDescription = type?.name ?: id,
        modifier = modifier.size(size).clip(shape),
        loading = { fallback() },
        error = { fallback() },
    )
}

@Composable
fun stateLabel(state: ServerState, install: InstallState?, sleeping: Boolean = false): String = when {
    sleeping && state == ServerState.Stopped -> stringResource(R.string.state_sleeping)
    install == InstallState.Installing -> stringResource(R.string.state_installing)
    install == InstallState.Failed -> stringResource(R.string.state_install_failed)
    else -> stringResource(
        when (state) {
            ServerState.Stopped -> R.string.state_stopped
            ServerState.Starting -> R.string.state_starting
            ServerState.Running -> R.string.state_running
            ServerState.Stopping -> R.string.state_stopping
            ServerState.Crashed -> R.string.state_crashed
        },
    )
}

@Composable
fun stateColor(state: ServerState, install: InstallState?, sleeping: Boolean = false): Color = when {
    sleeping && state == ServerState.Stopped -> MaterialTheme.colorScheme.tertiary
    install == InstallState.Failed || state == ServerState.Crashed -> MaterialTheme.colorScheme.error
    state == ServerState.Running -> Color(0xFF2E9D4F)
    install == InstallState.Installing || state == ServerState.Starting || state == ServerState.Stopping -> MaterialTheme.colorScheme.tertiary
    else -> MaterialTheme.colorScheme.outline
}

/** How long something has been running: "25s", "12m 25s", "1h 12m 25s"; without seconds for places that are not updated every second. */
fun formatUptime(ms: Long, seconds: Boolean = true): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val d = total / 86_400; val h = total % 86_400 / 3600; val m = total % 3600 / 60; val s = total % 60
    return buildList {
        if (d > 0) add("${d}d")
        if (h > 0 || d > 0) add("${h}h")
        if (m > 0 || h > 0 || d > 0) add("${m}m")
        if (seconds && d == 0L) add("${s}s")
    }.ifEmpty { listOf(if (seconds) "0s" else "0m") }.joinToString(" ")
}

fun formatMb(mb: Int): String = if (mb >= 1024) "%.1f GB".format(mb / 1024f).replace(".0 ", " ") else "$mb MB"

/** mcjars dates (with or without zone) as a localized date. */
fun formatDate(date: String?): String? = date?.let {
    runCatching {
        val instant = Instant.parse(if (it.endsWith("Z") || it.contains('+')) it else "${it}Z")
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withZone(ZoneId.systemDefault()).format(instant)
    }.getOrNull()
}

private val ANSI = Regex("\u001B\\[([;\\d]*)m")
private val ANSI_COLORS = mapOf(
    30 to Color(0xFF555555), 31 to Color(0xFFE05252), 32 to Color(0xFF4FBF6A), 33 to Color(0xFFD9B030),
    34 to Color(0xFF5B8DEF), 35 to Color(0xFFC46BD9), 36 to Color(0xFF3FB8C9), 37 to Color.Unspecified,
    90 to Color(0xFF8A8A8A), 91 to Color(0xFFFF6B6B), 92 to Color(0xFF6BE58A), 93 to Color(0xFFFFE066),
    94 to Color(0xFF7FA8FF), 95 to Color(0xFFE08CF2), 96 to Color(0xFF6FE3F2), 97 to Color.Unspecified,
)

/** A console line with ANSI colors (as servers print them with terminal.ansi=true). */
fun ansiLine(line: String): AnnotatedString = buildAnnotatedString {
    var style = SpanStyle()
    var last = 0
    for (m in ANSI.findAll(line)) {
        if (m.range.first > last) withStyle(style, line.substring(last, m.range.first))
        last = m.range.last + 1
        val codes = m.groupValues[1].split(';').mapNotNull { it.toIntOrNull() }.ifEmpty { listOf(0) }
        for (c in codes) style = when (c) {
            0, 39 -> if (c == 0) SpanStyle() else style.copy(color = Color.Unspecified)
            1 -> style.copy(fontWeight = FontWeight.Bold)
            22 -> style.copy(fontWeight = FontWeight.Normal)
            in ANSI_COLORS -> style.copy(color = ANSI_COLORS.getValue(c))
            else -> style
        }
    }
    if (last < line.length) withStyle(style, line.substring(last))
}

private fun AnnotatedString.Builder.withStyle(style: SpanStyle, text: String) {
    pushStyle(style); append(text); pop()
}
