package dev.xcrafttm.hostlet.ui.common

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.animation.togetherWith
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import dev.xcrafttm.hostlet.R
import androidx.compose.runtime.getValue
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.launch
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.verticalScroll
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

// ------------------------------------------------------------------------------------ motion
// Expressive motion is physical: things have weight and settle with a little overshoot instead
// of stopping dead. These are the app's few movements, used the same way everywhere.

/** A spring that overshoots a little and settles quickly: for size, position and shape. */
fun <T> jellySpring(visibilityThreshold: T? = null) =
    androidx.compose.animation.core.spring(dampingRatio = 0.55f, stiffness = 420f, visibilityThreshold = visibilityThreshold)

/** A softer spring for larger things (cards growing, screens sliding). */
fun <T> softSpring(visibilityThreshold: T? = null) =
    androidx.compose.animation.core.spring(dampingRatio = 0.75f, stiffness = 320f, visibilityThreshold = visibilityThreshold)

/**
 * Gives under a finger and springs back with a wobble, like something soft. For cards and
 * large buttons; small controls keep Material's own feedback.
 */
fun Modifier.jelly(pressed: Float = 0.96f): Modifier = composed {
    val scale = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(1f) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    this.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            scope.launch { scale.animateTo(pressed, androidx.compose.animation.core.spring(dampingRatio = 0.8f, stiffness = 900f)) }
            waitForUpOrCancellation()
            scope.launch { scale.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.38f, stiffness = 380f)) }
        }
    }.graphicsLayer { scaleX = scale.value; scaleY = scale.value }
}

/**
 * Remembers which rows of a list have already arrived. A lazy list forgets a row as soon as it
 * scrolls out of view; without this every row would arrive again each time it scrolls back in.
 */
class Arrivals {
    internal val seen = HashSet<Any>()
    /** Rows that arrive later than the first screenful come in at once, without waiting their turn. */
    internal var settled = false
}

@Composable
fun rememberArrivals(): Arrivals = androidx.compose.runtime.remember { Arrivals() }

/**
 * Lets a row of a list arrive: it grows into place and fades in, each row a moment after the
 * one before ([index]). With [arrivals] and the row's [key] this happens once per row, when it
 * is first shown, and not again when it scrolls back into view.
 */
fun Modifier.popIn(index: Int = 0, arrivals: Arrivals? = null, key: Any? = null): Modifier = composed {
    val first = arrivals == null || key == null || key !in arrivals.seen
    val progress = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(if (first) 0f else 1f) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (!first) return@LaunchedEffect
        if (arrivals != null && key != null) arrivals.seen += key
        if (arrivals?.settled != true) kotlinx.coroutines.delay((index.coerceIn(0, 8) * 35).toLong())
        progress.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.6f, stiffness = 300f))
        arrivals?.settled = true
    }
    graphicsLayer {
        val p = progress.value
        alpha = p.coerceIn(0f, 1f)
        scaleX = 0.92f + 0.08f * p; scaleY = 0.92f + 0.08f * p
        translationY = (1f - p) * 24.dp.toPx()
    }
}

// ----------------------------------------------------------------------------------- pieces

/** The app's card: a large, flat, tonal container (no shadow). Takes the place of ElevatedCard. */
@Composable
fun HCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    color: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    enabled: Boolean = true,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    if (onClick != null) {
        androidx.compose.material3.Surface(onClick = onClick, enabled = enabled, color = color, shape = Expressive.Card, modifier = modifier.jelly(0.98f)) { androidx.compose.foundation.layout.Column(content = content) }
    } else {
        androidx.compose.material3.Surface(color = color, shape = Expressive.Card, modifier = modifier) { androidx.compose.foundation.layout.Column(content = content) }
    }
}

/** Collects the rows of a [Grouped] block. */
class GroupScope internal constructor() {
    internal val rows = mutableListOf<Pair<(() -> Unit)?, @Composable () -> Unit>>()

    /** One row; [onClick] makes the whole row a button. */
    fun row(onClick: (() -> Unit)? = null, content: @Composable () -> Unit) { rows += onClick to content }
}

/**
 * Rows that belong together as one connected block: each row is its own surface, round at the
 * block's outer corners and nearly square where rows meet, with a hair of space between them.
 * This replaces a card with divider lines.
 */
@Composable
fun Grouped(modifier: Modifier = Modifier, title: String? = null, color: Color = MaterialTheme.colorScheme.surfaceContainerLow, rows: GroupScope.() -> Unit) {
    val scope = GroupScope().apply(rows)
    androidx.compose.foundation.layout.Column(modifier, verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(Expressive.Gap)) {
        if (title != null) Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 6.dp, bottom = 5.dp))
        scope.rows.forEachIndexed { i, (onClick, content) ->
            val shape = Expressive.segment(i, scope.rows.size)
            if (onClick != null) androidx.compose.material3.Surface(onClick = onClick, color = color, shape = shape, modifier = Modifier.fillMaxWidth()) { content() }
            else androidx.compose.material3.Surface(color = color, shape = shape, modifier = Modifier.fillMaxWidth()) { content() }
        }
    }
}

/** Semantic colour accent for icons and active controls. */
enum class Tone { Primary, Secondary, Tertiary, Danger }

/** A round icon badge that lights up in [tone] when [active] and stays calm when off. */
@Composable
fun IconBadge(icon: ImageVector, active: Boolean = true, tone: Tone = Tone.Secondary, size: Dp = 40.dp, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val targetBg = if (!active) scheme.surfaceContainerHigh else when (tone) {
        Tone.Primary -> scheme.primaryContainer
        Tone.Secondary -> scheme.secondaryContainer
        Tone.Tertiary -> scheme.tertiaryContainer
        Tone.Danger -> scheme.errorContainer
    }
    val targetFg = if (!active) scheme.onSurfaceVariant else when (tone) {
        Tone.Primary -> scheme.onPrimaryContainer
        Tone.Secondary -> scheme.onSecondaryContainer
        Tone.Tertiary -> scheme.onTertiaryContainer
        Tone.Danger -> scheme.onErrorContainer
    }
    val bg by androidx.compose.animation.animateColorAsState(targetBg, label = "badgeBg")
    val fg by androidx.compose.animation.animateColorAsState(targetFg, label = "badgeFg")
    Box(modifier.size(size).background(bg, CircleShape), contentAlignment = Alignment.Center) {
        androidx.compose.material3.Icon(icon, null, Modifier.size(size * 0.55f), tint = fg)
    }
}

/** A row of a [Grouped] block with an icon, a title and an optional line below it. */
@Composable
fun GroupRow(
    icon: ImageVector?,
    title: String,
    text: String? = null,
    tone: Tone = Tone.Secondary,
    active: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            IconBadge(icon, active = active, tone = tone)
            Spacer(Modifier.width(16.dp))
        }
        androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (text != null) Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (trailing != null) { Spacer(Modifier.width(12.dp)); trailing() }
    }
}

/**
 * One choice out of a few, as buttons joined into one bar (round at the ends, square between,
 * the chosen one filled). Scrolls sideways when the choices do not fit.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> Choice(options: List<T>, selected: T, label: @Composable (T) -> String, modifier: Modifier = Modifier, enabled: Boolean = true, onSelect: (T) -> Unit) {
    Row(modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(androidx.compose.material3.ButtonGroupDefaults.ConnectedSpaceBetween)) {
        options.forEachIndexed { i, option ->
            androidx.compose.material3.ToggleButton(
                checked = option == selected, onCheckedChange = { onSelect(option) }, enabled = enabled,
                shapes = when {
                    options.size == 1 -> androidx.compose.material3.ButtonGroupDefaults.connectedLeadingButtonShapes()
                    i == 0 -> androidx.compose.material3.ButtonGroupDefaults.connectedLeadingButtonShapes()
                    i == options.lastIndex -> androidx.compose.material3.ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> androidx.compose.material3.ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
            ) { Text(label(option), maxLines = 1) }
        }
    }
}

/** A switch row designed to sit inside a [Grouped] block, with an optional tinted icon badge. */
@Composable
fun GroupSwitch(
    title: String,
    help: String? = null,
    checked: Boolean,
    icon: ImageVector? = null,
    tone: Tone = Tone.Primary,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            IconBadge(icon, active = checked, tone = tone)
            Spacer(Modifier.width(16.dp))
        }
        androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (help != null) Text(help, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        androidx.compose.material3.Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

/** Minecraft EULA consent switch paired with a direct link to read the agreement. */
@Composable
fun EulaSection(accepted: Boolean, onChange: (Boolean) -> Unit) {
    val uri = LocalUriHandler.current
    Grouped(title = "Minecraft EULA") {
        row {
            GroupSwitch(
                title = stringResource(R.string.eula_accept),
                help = stringResource(R.string.eula_help),
                checked = accepted,
                icon = Icons.Rounded.Gavel,
                tone = if (accepted) Tone.Primary else Tone.Tertiary,
                onCheckedChange = onChange,
            )
        }
        row(onClick = { runCatching { uri.openUri("https://aka.ms/MinecraftEULA") } }) {
            GroupRow(
                icon = Icons.AutoMirrored.Rounded.OpenInNew,
                title = stringResource(R.string.eula_read),
                text = "aka.ms/MinecraftEULA",
                tone = Tone.Secondary,
            )
        }
    }
}

/**
 * Start and stop as one button that changes with the server: a circle with a play arrow, a
 * rounded square with a stop mark, and a turning shape while the server is on its way up or
 * down. The change of shape and colour is the app's one big gesture.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PowerButton(on: Boolean, busy: Boolean, onStart: () -> Unit, onStop: () -> Unit, modifier: Modifier = Modifier, size: Dp = 60.dp, strong: Boolean = on || busy, startLabel: String, stopLabel: String) {
    val corner by androidx.compose.animation.core.animateDpAsState(if (on || busy) size * 0.3f else size / 2, jellySpring(), label = "corner")
    val container by androidx.compose.animation.animateColorAsState(if (strong) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer, label = "power")
    val content = if (strong) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer
    androidx.compose.material3.Surface(
        onClick = { if (on || busy) onStop() else onStart() }, color = container, contentColor = content,
        shape = RoundedCornerShape(corner), modifier = modifier.size(size).jelly(0.9f),
    ) {
        Box(contentAlignment = Alignment.Center) {
            androidx.compose.animation.AnimatedContent(
                targetState = if (busy) 2 else if (on) 1 else 0, label = "icon",
                transitionSpec = {
                    (androidx.compose.animation.scaleIn(jellySpring(), initialScale = 0.4f) + androidx.compose.animation.fadeIn()) togetherWith
                        (androidx.compose.animation.scaleOut(targetScale = 0.4f) + androidx.compose.animation.fadeOut())
                },
            ) { state ->
                when (state) {
                    2 -> androidx.compose.material3.LoadingIndicator(Modifier.size(size * 0.62f), color = content)
                    1 -> androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.Stop, stopLabel, Modifier.size(size * 0.5f))
                    else -> androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.PlayArrow, startLabel, Modifier.size(size * 0.54f))
                }
            }
        }
    }
}

/** Motion helpers as scoped extensions, for call sites that build a modifier chain in one expression. */
object Motion {
    fun Modifier.arrive(index: Int, arrivals: Arrivals? = null, key: Any? = null): Modifier = popIn(index, arrivals, key)
}

/**
 * Makes a list row one segment of a connected block (see [Expressive.segment]): for lazy lists,
 * where every row places itself. The row's own background must be transparent.
 */
@Composable
fun Modifier.segmentOf(index: Int, count: Int): Modifier =
    padding(horizontal = 12.dp).clip(Expressive.segment(index, count)).background(MaterialTheme.colorScheme.surfaceContainerLow)

/** Colours for a Material ListItem inside a segment. */
@Composable
fun segmentItemColors() = androidx.compose.material3.ListItemDefaults.colors(containerColor = Color.Transparent)

// ------------------------------------------------------------------------------- navigation

/** One place a page can show: its picture and its name. */
class Place(val icon: androidx.compose.ui.graphics.vector.ImageVector, val label: String)

/** A place's icon; the chosen one sits in a pill that widens with a spring, and the icon hops. */
@Composable
private fun PlacePill(icon: androidx.compose.ui.graphics.vector.ImageVector, on: Boolean) {
    val width by androidx.compose.animation.core.animateDpAsState(if (on) 64.dp else 40.dp, jellySpring(), label = "pill")
    val tint by androidx.compose.animation.animateColorAsState(if (on) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent, label = "pillColor")
    val scale by androidx.compose.animation.core.animateFloatAsState(if (on) 1.12f else 1f, jellySpring(), label = "hop")
    Box(Modifier.size(width, 32.dp).clip(CircleShape).background(tint), contentAlignment = Alignment.Center) {
        androidx.compose.material3.Icon(icon, null, Modifier.size(22.dp).graphicsLayer { scaleX = scale; scaleY = scale }, tint = if (on) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun PlaceItem(place: Place, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    androidx.compose.foundation.layout.Column(
        modifier.clickable(interactionSource = null, indication = null, onClick = onClick).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PlacePill(place.icon, on)
        Text(
            place.label, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall,
            color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 3.dp, start = 2.dp, end = 2.dp),
        )
    }
}

/**
 * A page's places as a bar along the bottom (a phone held upright). The same look as the server
 * screen's bar; use [PlaceRail] when the screen is wide (see [useRail]).
 */
@Composable
fun PlaceBar(places: List<Place>, selected: Int, onSelect: (Int) -> Unit) {
    androidx.compose.material3.Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.fillMaxWidth().navigationBarsPadding()) {
            places.forEachIndexed { i, place -> PlaceItem(place, i == selected, Modifier.weight(1f)) { onSelect(i) } }
        }
    }
}

/** A page's places as a rail down the left side (wide screens, a phone held sideways). */
@Composable
fun PlaceRail(places: List<Place>, selected: Int, onSelect: (Int) -> Unit) {
    androidx.compose.material3.Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxHeight()) {
        androidx.compose.foundation.layout.Column(
            Modifier.width(84.dp).verticalScroll(androidx.compose.foundation.rememberScrollState()).navigationBarsPadding().padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            places.forEachIndexed { i, place -> PlaceItem(place, i == selected, Modifier.fillMaxWidth()) { onSelect(i) } }
        }
    }
}

/** Whether there is room at the side for a rail instead of a bar at the bottom. */
@Composable
fun useRail(): Boolean = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600
