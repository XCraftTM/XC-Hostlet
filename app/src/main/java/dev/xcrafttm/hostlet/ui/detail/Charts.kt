package dev.xcrafttm.hostlet.ui.detail

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp

internal fun formatRate(bytesPerSecond: Long): String = when {
    bytesPerSecond >= 1L shl 20 -> "%.1f MB/s".format(bytesPerSecond / (1L shl 20).toFloat())
    bytesPerSecond >= 1L shl 10 -> "%d KB/s".format(bytesPerSecond shr 10)
    else -> "$bytesPerSecond B/s"
}

internal fun formatBytes(bytes: Long): String = when {
    bytes >= 1L shl 30 -> "%.1f GB".format(bytes / (1L shl 30).toFloat())
    bytes >= 1L shl 20 -> "%.1f MB".format(bytes / (1L shl 20).toFloat())
    else -> "%d KB".format(bytes shr 10)
}

/**
 * A curve through [values] (scaled to [max], using the lower [share] of the height) that bends
 * softly instead of in corners. Before each index in [breaks] the line is interrupted: there the
 * data has a gap (the server did not run).
 */
internal fun curve(values: List<Float>, max: Float, height: Float, share: Float = 1f, breaks: Set<Int> = emptySet(), x: (Int) -> Float): Path {
    val path = Path()
    var px = 0f
    var py = 0f
    values.forEachIndexed { i, v ->
        val cx = x(i)
        val cy = height - (v / max).coerceIn(0f, 1f) * height * share
        if (i == 0 || i in breaks) path.moveTo(cx, cy) else { val mid = (px + cx) / 2; path.cubicTo(mid, py, mid, cy, cx, cy) }
        px = cx; py = cy
    }
    return path
}

/** One series of a [Chart]. */
internal data class Series(val values: List<Float>, val color: Color, val name: String = "", val dashed: Boolean = false, val filled: Boolean = false)

/**
 * Lines over a stretch of time ([from] to [to], each value at its entry of [times]), scaled to
 * [max]. Touching the chart shows the values at that moment: [label] says how a value reads and
 * [clock] how a time does.
 */
@Composable
internal fun Chart(
    title: String, series: List<Series>, times: List<Long>, from: Long, to: Long, max: Float,
    label: (Float) -> String, clock: (Long) -> String,
    /** The longest step between two values that still counts as "ran through" (ms). */
    gapMs: Long = Long.MAX_VALUE,
) {
    var touched by remember(times) { mutableStateOf<Int?>(null) }
    val breaks = remember(times, gapMs) { times.indices.filter { it > 0 && times[it] - times[it - 1] > gapMs }.toSet() }
    val shown = touched?.takeIf { it in times.indices } ?: times.lastIndex
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            // The newest values, or the ones under the finger with their time.
            if (shown >= 0) Text(
                (if (touched != null) clock(times[shown]) + "  " else "") + series.joinToString("  ") { (if (it.name.isNotEmpty()) it.name + " " else "") + label(it.values.getOrElse(shown) { 0f }) },
                style = MaterialTheme.typography.titleSmall, color = if (touched != null) MaterialTheme.colorScheme.onSurface else series.firstOrNull()?.color ?: Color.Unspecified,
            )
        }
        val grid = MaterialTheme.colorScheme.outlineVariant
        val mark = MaterialTheme.colorScheme.onSurface
        val span = (to - from).coerceAtLeast(1)
        fun pick(x: Float, width: Float) {
            if (times.isEmpty()) return
            val at = from + (x / width * span).toLong()
            touched = times.indices.minByOrNull { kotlin.math.abs(times[it] - at) }
        }
        Canvas(
            Modifier.fillMaxWidth().height(96.dp)
                .pointerInput(times) { detectTapGestures(onPress = { pick(it.x, size.width.toFloat()); tryAwaitRelease(); touched = null }) }
                .pointerInput(times) { detectDragGesturesAfterLongPress(onDragEnd = { touched = null }, onDragCancel = { touched = null }) { change, _ -> pick(change.position.x, size.width.toFloat()) } },
        ) {
            drawLine(grid, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            drawLine(grid.copy(alpha = 0.5f), Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 1.dp.toPx())
            drawLine(grid, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx())
            if (max <= 0f || times.isEmpty()) return@Canvas
            // Every value sits where its time is: a gap in the data is a gap on the chart.
            val x = { i: Int -> (times[i] - from).toFloat() / span * size.width }
            series.forEach { line ->
                if (line.values.size != times.size) return@forEach
                val path = curve(line.values, max, size.height, breaks = breaks, x = x)
                if (line.filled) {
                    // Each run between two gaps is filled down to the base line on its own.
                    val starts = listOf(0) + breaks.sorted()
                    starts.forEachIndexed { n, start ->
                        val end = (starts.getOrNull(n + 1) ?: times.size) - 1
                        if (end <= start) return@forEachIndexed
                        val part = curve(line.values.subList(start, end + 1), max, size.height) { x(start + it) }
                        part.lineTo(x(end), size.height); part.lineTo(x(start), size.height); part.close()
                        drawPath(part, line.color.copy(alpha = 0.14f))
                    }
                }
                drawPath(path, line.color, style = Stroke(2.dp.toPx(), pathEffect = if (line.dashed) PathEffect.dashPathEffect(floatArrayOf(8f, 8f)) else null))
            }
            touched?.takeIf { it in times.indices }?.let { i ->
                drawLine(mark.copy(alpha = 0.6f), Offset(x(i), 0f), Offset(x(i), size.height), 1.dp.toPx())
                series.forEach { line -> line.values.getOrNull(i)?.let { v -> drawCircle(line.color, 4.dp.toPx(), Offset(x(i), size.height - (v / max).coerceIn(0f, 1f) * size.height)) } }
            }
        }
        Row {
            Text(clock(from), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
            Text(clock(from + span / 2), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
            Text(clock(to), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline, textAlign = androidx.compose.ui.text.style.TextAlign.End)
        }
    }
}

@Composable
internal fun Tile(label: String, value: String, note: String?, modifier: Modifier) {
    Column(modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.shapes.medium).padding(horizontal = 10.dp, vertical = 8.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall, maxLines = 1)
        if (note != null) Text(note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline, maxLines = 1)
    }
}
