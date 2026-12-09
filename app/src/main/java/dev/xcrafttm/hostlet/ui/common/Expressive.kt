package dev.xcrafttm.hostlet.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The look shared by the whole app (Material 3 Expressive): large, flat, tonal containers; one
 * strong colour for what matters right now; text that says what is important in a heavier weight.
 */
object Expressive {
    /** Corner of a container that stands on its own (a card, a hero). */
    val Outer: Dp = 28.dp
    /** Corner between items that belong together. */
    val Inner: Dp = 6.dp
    /** Gap between items that belong together. */
    val Gap: Dp = 3.dp

    val Card: Shape = RoundedCornerShape(Outer)

    /**
     * The shape of item [index] of [count] in a connected group: round on the group's outside,
     * nearly square where items meet, so a list reads as one block made of parts.
     */
    fun segment(index: Int, count: Int, outer: Dp = 20.dp): Shape {
        val top = if (index == 0) outer else Inner
        val bottom = if (index == count - 1) outer else Inner
        return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
    }
}

/** A state in a word with its colour, e.g. "Running" in green: readable at a glance in a list. */
@Composable
fun StatePill(text: String, color: Color, modifier: Modifier = Modifier) {
    Row(modifier.background(color.copy(alpha = 0.16f), CircleShape).padding(start = 8.dp, end = 10.dp, top = 3.dp, bottom = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Spacer(Modifier.width(6.dp))
        @OptIn(ExperimentalMaterial3ExpressiveApi::class)
        Text(text, style = MaterialTheme.typography.labelLargeEmphasized, color = color, maxLines = 1)
    }
}
