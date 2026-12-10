package dev.xcrafttm.hostlet.ui.detail

import android.content.ClipData
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.automirrored.rounded.PlaylistAddCheck
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import dev.xcrafttm.hostlet.R
import dev.xcrafttm.hostlet.ui.common.Choice
import dev.xcrafttm.hostlet.ui.common.Expressive
import dev.xcrafttm.hostlet.ui.common.GroupRow
import dev.xcrafttm.hostlet.ui.common.GroupScope
import dev.xcrafttm.hostlet.ui.common.GroupSwitch
import dev.xcrafttm.hostlet.ui.common.Grouped
import dev.xcrafttm.hostlet.ui.common.Tone
import dev.xcrafttm.hostlet.ui.common.formatUptime
import dev.xcrafttm.hostlet.ui.common.jelly
import dev.xcrafttm.hostlet.ui.common.softSpring
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

// ------------------------------------------------------------------------------------ pieces

/** A titled block using the app's Expressive section header and flat tonal container. */
@Composable
private fun Panel(title: String?, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Grouped(modifier = modifier.fillMaxWidth(), title = title) {
        row {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
        }
    }
}

private fun GroupScope.factRow(label: String, value: String, onCopy: (() -> Unit)? = null) {
    row(onClick = onCopy) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(128.dp))
            Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            if (onCopy != null) Icon(Icons.Rounded.ContentCopy, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.outline)
        }
    }
}

/** A filled bar with its reading, like the game's own health and hunger bars. */
@Composable
private fun Vital(icon: ImageVector, label: String, text: String, fraction: Float, color: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(18.dp), tint = color)
            Spacer(Modifier.width(8.dp))
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(text, style = MaterialTheme.typography.titleSmall)
        }
        LinearProgressIndicator(
            progress = { fraction.coerceIn(0f, 1f) }, color = color, trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)), gapSize = 0.dp, drawStopIndicator = {},
        )
    }
}

private const val TEXTURES = "https://raw.githubusercontent.com/InventivetalentDev/minecraft-assets/1.21.4/assets/minecraft/textures"

/**
 * The game's own picture of an item or mob. Items have one picture; blocks are tried by their
 * side, front and top. What has none (or no connection) shows the start of its name instead.
 */
@Composable
internal fun ItemIcon(id: String, modifier: Modifier = Modifier, fallbackText: Boolean = true) {
    val name = id.substringBefore('[').substringBefore('{').substringAfter(':')
    val candidates = remember(name) {
        listOf("item/$name", "block/$name", "block/${name}_side", "block/${name}_front", "block/${name}_top").map { "$TEXTURES/$it.png" }
    }
    var index by remember(name) { mutableIntStateOf(0) }
    if (index < candidates.size) {
        AsyncImage(model = candidates[index], contentDescription = name.replace('_', ' '), filterQuality = FilterQuality.None, onError = { index++ }, modifier = modifier)
    } else {
        Box(modifier, contentAlignment = Alignment.Center) {
            if (fallbackText) Text(name.replace('_', ' ').take(6), style = MaterialTheme.typography.labelSmall, maxLines = 2, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** One slot of an inventory grid, as in the game: the item's picture with its count. */
@Composable
private fun Slot(item: PlayerItem?, highlighted: Boolean, chosen: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier.aspectRatio(1f).clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .then(if (chosen) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape) else if (highlighted) Modifier.border(1.dp, MaterialTheme.colorScheme.outline, shape) else Modifier)
            .then(if (item != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        if (item != null) {
            ItemIcon(item.id, Modifier.fillMaxSize().padding(4.dp))
            if (item.count > 1) Text(
                "${item.count}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.align(Alignment.BottomEnd).background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.85f), RoundedCornerShape(topStart = 4.dp)).padding(horizontal = 2.dp),
            )
        }
    }
}

/** A grid of [rows] rows of nine slots starting at slot [first]. */
@Composable
private fun SlotGrid(items: List<PlayerItem>, first: Int, rows: Int, selectedSlot: Int?, chosen: PlayerItem?, onChoose: (PlayerItem) -> Unit) {
    val bySlot = remember(items) { items.associateBy { it.slot } }
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        repeat(rows) { r ->
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                repeat(9) { c ->
                    val slot = first + r * 9 + c
                    val item = bySlot[slot]
                    Slot(item, highlighted = slot == selectedSlot, chosen = item != null && item == chosen, modifier = Modifier.weight(1f)) { item?.let(onChoose) }
                }
            }
        }
    }
}

@Composable
private fun NumberTile(label: String, value: String, modifier: Modifier) {
    Column(modifier.background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(20.dp)).padding(horizontal = 14.dp, vertical = 12.dp)) {
        Text(value, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The biggest numbers of one kind (mined, killed, ...) as bars. */
@Composable
private fun TopList(title: String, rows: List<Pair<String, Long>>, pictures: Boolean = true) {
    if (rows.isEmpty()) return
    val max = rows.maxOf { it.second }.coerceAtLeast(1)
    Panel(title) {
        rows.forEach { (id, count) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (pictures) {
                    ItemIcon(id, Modifier.size(26.dp), fallbackText = false)
                    Spacer(Modifier.width(10.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row {
                        Text(id.replace('_', ' '), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("%,d".format(count), style = MaterialTheme.typography.labelLarge)
                    }
                    LinearProgressIndicator(
                        progress = { count.toFloat() / max }, trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)), gapSize = 0.dp, drawStopIndicator = {},
                    )
                }
            }
        }
    }
}

/** A button of the actions page; when it cannot be used right now it says why instead of just being grey. */
@Composable
private fun Act(icon: ImageVector, label: String, enabled: Boolean = true, danger: Boolean = false, onClick: () -> Unit) {
    val color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    FilledTonalButton(onClick = onClick, enabled = enabled, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp), modifier = if (enabled) Modifier.jelly(0.95f) else Modifier) {
        Icon(icon, null, Modifier.size(18.dp), tint = if (enabled) color else LocalContentColor.current)
        Spacer(Modifier.width(8.dp))
        Text(label, color = if (enabled) color else LocalContentColor.current)
    }
}

/** Asks for one line of text. The current value is selected, so typing replaces it. */
@Composable
private fun TextDialog(title: String, label: String, initial: String = "", number: Boolean = false, confirm: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var value by remember { mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(title) },
        text = {
            OutlinedTextField(
                value, { v -> value = if (number) v.copy(text = v.text.filter(Char::isDigit).take(5)) else v.copy(text = v.text.take(200)) }, singleLine = number, maxLines = 3,
                label = { Text(label) }, keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default,
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        },
        confirmButton = { TextButton(enabled = value.text.isNotBlank(), onClick = { onConfirm(value.text.trim()); onDismiss() }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

private val DIMENSIONS = listOf("overworld" to R.string.player_dimension_overworld, "the_nether" to R.string.player_dimension_nether, "the_end" to R.string.player_dimension_end)

private data class ModeOption(val id: Int, val label: Int, val icon: ImageVector, val tone: Tone)

private val GAMEMODE_OPTIONS = listOf(
    ModeOption(0, R.string.gamemode_survival, Icons.Rounded.Favorite, Tone.Primary),
    ModeOption(1, R.string.gamemode_creative, Icons.Rounded.AutoAwesome, Tone.Tertiary),
    ModeOption(2, R.string.gamemode_adventure, Icons.Rounded.Explore, Tone.Secondary),
    ModeOption(3, R.string.gamemode_spectator, Icons.Rounded.Visibility, Tone.Secondary),
)

@Composable
private fun dimensionName(id: String?): String = DIMENSIONS.firstOrNull { it.first == id }?.let { stringResource(it.second) } ?: (id ?: stringResource(R.string.player_dimension_overworld))

private enum class PageTab(val label: Int, val icon: ImageVector) {
    Overview(R.string.player_tab_overview, Icons.Rounded.Person), Inventory(R.string.player_tab_inventory, Icons.Rounded.Backpack),
    Stats(R.string.player_tab_stats, Icons.Rounded.BarChart), Actions(R.string.player_tab_actions, Icons.Rounded.Bolt),
}

/** Which input the page is asking for. */
private enum class Ask { Message, Title, ActionBar, Level, Teleport, TeleportTo, Give, Effect, Kick, Ban, BanIp }

// --------------------------------------------------------------------------------------- page

/**
 * One player's own page: what is known about them and everything that can be done with them.
 * While they are online the actions go to the server (console commands, plus the helper plugin's
 * extras when it runs); while the server is stopped the same page edits their save file and the
 * server's lists directly.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun PlayerPage(player: Player, ui: PlayersUi, vm: PlayersViewModel, onClose: () -> Unit) {
    val name = player.name
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    fun copy(text: String) { scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("text", text))) } }
    var state by remember(name) { mutableStateOf<PlayerState?>(null) }
    var numbers by remember(name) { mutableStateOf<PlayerNumbers?>(null) }
    var numbersRead by remember(name) { mutableStateOf(false) }
    var stateTick by remember { mutableIntStateOf(0) }
    var numbersTick by remember { mutableIntStateOf(0) }
    val console by vm.console.collectAsStateWithLifecycle()
    val consoleGamemode = remember(console, name, ui.running) {
        if (ui.running) PlayersViewModel.liveGamemodeFrom(console, name) else null
    }
    LaunchedEffect(name, player.online, ui.helper, stateTick) { state = vm.state(name) }
    LaunchedEffect(name, numbersTick) { numbers = vm.numbers(name); numbersRead = true }
    // Keep live state synced with the server: fast bridge poll with helper, console fallback without.
    LaunchedEffect(name, player.online, ui.helper) {
        var n = 0
        while (player.online && ui.helper) {
            delay(1500)
            stateTick++
            if (++n % 4 == 0) numbersTick++
        }
    }
    LaunchedEffect(consoleGamemode, player.online, ui.helper) {
        if (player.online && !ui.helper && consoleGamemode != null) {
            state = (state ?: PlayerState(live = false)).copy(gamemode = consoleGamemode)
        }
    }
    /** Runs something and looks at the result a moment later. */
    fun act(block: () -> Unit) { block(); scope.launch { delay(700); stateTick++; numbersTick++ } }
    var tab by rememberSaveable(name) { mutableStateOf(PageTab.Overview) }
    var ask by remember { mutableStateOf<Ask?>(null) }
    var confirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    var chosenItem by remember(name) { mutableStateOf<PlayerItem?>(null) }

    val live = player.online && ui.running
    val helper = live && ui.helper
    // The save file can be changed whenever the player is not on the server and has one.
    val offline = !live && state?.health != null
    val s = state
    val date = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val rail = dev.xcrafttm.hostlet.ui.common.useRail()
        val places = PageTab.entries.map { dev.xcrafttm.hostlet.ui.common.Place(it.icon, stringResource(it.label)) }
        Scaffold(
            topBar = {
                TopAppBar(
                    // Who this is, in one line of the bar: the page below belongs to what the player has and does.
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            PlayerHead(name, player.online, 40)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLarge)
                                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Badge(
                                        if (player.online) stringResource(R.string.players_online) else player.lastSeen?.let { ago(it) } ?: stringResource(R.string.players_never),
                                        if (player.online) OnlineColor else MaterialTheme.colorScheme.outline,
                                    )
                                    PlayerBadges(player)
                                    if (s?.frozen == true) Badge(stringResource(R.string.player_freeze), Color(0xFF06B6D4))
                                    if (s?.muted == true) Badge(stringResource(R.string.player_mute), Color(0xFFF97316))
                                }
                            }
                        }
                    },
                    navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
                    actions = { IconButton(onClick = { stateTick++; numbersTick++; vm.reload() }) { Icon(Icons.Rounded.Refresh, stringResource(R.string.player_refresh)) } },
                )
            },
            // The page's four places: a bar at the bottom of an upright phone, a rail at the side of a wide screen.
            bottomBar = { if (!rail) dev.xcrafttm.hostlet.ui.common.PlaceBar(places, tab.ordinal) { tab = PageTab.entries[it] } },
        ) { pad ->
            Row(Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad)) {
                if (rail) dev.xcrafttm.hostlet.ui.common.PlaceRail(places, tab.ordinal) { tab = PageTab.entries[it] }
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (player.banned && !player.banReason.isNullOrBlank()) Text(stringResource(R.string.player_ban_reason, player.banReason), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    ui.message?.let { m ->
                        Text(
                            m, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.errorContainer).clickable { vm.clearMessage() }.padding(10.dp),
                        )
                    }
                    if (tab == PageTab.Overview) Text(
                        stringResource(when { helper && s?.live == true -> R.string.player_source_live; live -> R.string.player_source_saved; offline -> R.string.player_source_offline; else -> R.string.player_source_none }),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
                    )
                    AnimatedContent(
                        targetState = tab, label = "playerTab",
                        transitionSpec = {
                            (fadeIn() + scaleIn(softSpring(), initialScale = 0.96f)) togetherWith
                                (fadeOut() + scaleOut(targetScale = 0.96f))
                        },
                    ) { currentTab ->
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            when (currentTab) {
                                // ------------------------------------------------------------ overview
                                PageTab.Overview -> {
                                    if (s?.health != null) Panel(null) {
                                        val max = (s.maxHealth ?: 20.0).coerceAtLeast(1.0)
                                        Vital(Icons.Rounded.Favorite, stringResource(R.string.players_health), "%.0f / %.0f".format(s.health, max), (s.health / max).toFloat(), Color(0xFFE5484D))
                                        s.food?.let { Vital(Icons.Rounded.Restaurant, stringResource(R.string.players_food), "$it / 20", it / 20f, Color(0xFFC77D2E)) }
                                        s.level?.let { lv -> Vital(Icons.Rounded.AutoAwesome, stringResource(R.string.player_xp), stringResource(R.string.players_level) + " $lv", (lv / 30f), Color(0xFF7BC043)) }
                                    } else if (s != null) Text(stringResource(R.string.player_source_none), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

                                    if (live || offline) {
                                        var modeMenu by remember { mutableStateOf(false) }
                                        val current = GAMEMODE_OPTIONS.firstOrNull { it.id == s?.gamemode }
                                        Grouped(title = stringResource(R.string.players_mode)) {
                                            row(onClick = { modeMenu = true }) {
                                                Box(Modifier.fillMaxWidth()) {
                                                    GroupRow(
                                                        icon = current?.icon ?: Icons.Rounded.SportsEsports,
                                                        title = current?.let { stringResource(it.label) } ?: "–",
                                                        tone = current?.tone ?: Tone.Secondary,
                                                        active = current != null,
                                                        trailing = {
                                                            Icon(
                                                                if (modeMenu) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                                                null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            )
                                                        },
                                                    )
                                                    DropdownMenu(expanded = modeMenu, onDismissRequest = { modeMenu = false }) {
                                                        GAMEMODE_OPTIONS.forEach { opt ->
                                                            val selected = s?.gamemode == opt.id
                                                            DropdownMenuItem(
                                                                leadingIcon = { Icon(opt.icon, null, tint = if (selected) MaterialTheme.colorScheme.primary else LocalContentColor.current) },
                                                                text = { Text(stringResource(opt.label), color = if (selected) MaterialTheme.colorScheme.primary else Color.Unspecified) },
                                                                trailingIcon = { if (selected) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary) },
                                                                onClick = {
                                                                    modeMenu = false
                                                                    if (selected) return@DropdownMenuItem
                                                                    // Update immediately in the UI, then apply and re-read from the server/save.
                                                                    state = (state ?: PlayerState(live = live)).copy(gamemode = opt.id)
                                                                    scope.launch {
                                                                        vm.setGamemode(name, opt.id, live, helper)
                                                                        val refreshed = vm.state(name)
                                                                        if (refreshed != null) state = refreshed
                                                                    }
                                                                },
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    val posLabel = stringResource(R.string.player_position)
                                    val deathLabel = stringResource(R.string.player_death)
                                    val respawnLabel = stringResource(R.string.player_respawn)
                                    val playtimeLabel = stringResource(R.string.player_playtime)
                                    val firstLabel = stringResource(R.string.player_first)
                                    val lastLabel = stringResource(R.string.player_last)
                                    val xpLabel = stringResource(R.string.player_xp)
                                    val scoreLabel = stringResource(R.string.player_score)
                                    val clientLabel = stringResource(R.string.player_client)
                                    val localeLabel = stringResource(R.string.player_locale)
                                    val ipLabel = stringResource(R.string.player_ip)
                                    val posDim = s?.dimension?.let { dimensionName(it) } ?: dimensionName(null)
                                    val deathDim = s?.death?.let { dimensionName(it.second) }
                                    val spawnDim = s?.spawn?.let { dimensionName(it.second) }
                                    Grouped(title = stringResource(R.string.player_facts)) {
                                        s?.position?.let { (x, y, z) -> factRow(posLabel, "$x, $y, $z · $posDim") { copy("$x $y $z") } }
                                        s?.death?.let { (p, _) -> factRow(deathLabel, "${p.first}, ${p.second}, ${p.third} · ${deathDim.orEmpty()}") { copy("${p.first} ${p.second} ${p.third}") } }
                                        s?.spawn?.let { (p, _) -> factRow(respawnLabel, "${p.first}, ${p.second}, ${p.third} · ${spawnDim.orEmpty()}") { copy("${p.first} ${p.second} ${p.third}") } }
                                        player.playSeconds?.takeIf { it > 0 }?.let { factRow(playtimeLabel, formatUptime(it * 1000, seconds = false)) }
                                        s?.firstPlayed?.let { factRow(firstLabel, date.format(Date(it))) }
                                        if (!player.online) (s?.lastSeen ?: player.lastSeen)?.let { factRow(lastLabel, date.format(Date(it))) }
                                        s?.xpTotal?.let { factRow(xpLabel, "%,d".format(it)) }
                                        s?.score?.takeIf { it > 0 }?.let { factRow(scoreLabel, "%,d".format(it)) }
                                        s?.client?.let { factRow(clientLabel, it) }
                                        s?.locale?.let { factRow(localeLabel, it) }
                                        s?.ip?.let { ip -> factRow(ipLabel, ip) { copy(ip) } }
                                        (s?.uuid ?: player.uuid)?.let { id -> factRow("UUID", id) { copy(id) } }
                                    }

                                    if (s != null && (live || offline)) Grouped(title = stringResource(R.string.player_effects_title)) {
                                        if (s.effectList.isEmpty()) row {
                                            Text(
                                                stringResource(if (s.effects > 0) R.string.player_effects else R.string.player_effects_none) + if (s.effects > 0) ": ${s.effects}" else "",
                                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(16.dp),
                                            )
                                        }
                                        s.effectList.forEach { e ->
                                            row {
                                                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                                    Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.tertiary)
                                                    Spacer(Modifier.width(10.dp))
                                                    Text(e.label + if (e.level > 1) " ${e.level}" else "", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                                    Text(e.seconds?.let { "%d:%02d".format(it / 60, it % 60) } ?: stringResource(R.string.player_effect_endless), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                            }
                                        }
                                        if (live) row {
                                            FlowRow(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Act(Icons.Rounded.Add, stringResource(R.string.player_effect_add)) { ask = Ask.Effect }
                                                if (s.effects > 0) Act(Icons.Rounded.CleaningServices, stringResource(R.string.player_clear_effects)) { act { vm.command("effect clear $name") } }
                                            }
                                        }
                                    }

                                    if (helper && s != null) Grouped(title = stringResource(R.string.player_abilities)) {
                                        row { GroupSwitch(stringResource(R.string.player_fly), checked = s.mayFly, icon = Icons.Rounded.Flight, tone = Tone.Primary) { v -> act { vm.patch(name, "may_fly" to v) } } }
                                        row { GroupSwitch(stringResource(R.string.player_invulnerable), checked = s.invulnerable, icon = Icons.Rounded.Shield, tone = Tone.Secondary) { v -> act { vm.patch(name, "invulnerable" to v) } } }
                                        row { GroupSwitch(stringResource(R.string.player_freeze), checked = s.frozen, icon = Icons.Rounded.AcUnit, tone = Tone.Tertiary) { v -> act { vm.action(name, "freeze", "enabled" to v) } } }
                                        row { GroupSwitch(stringResource(R.string.player_mute), checked = s.muted, icon = Icons.AutoMirrored.Rounded.VolumeOff, tone = Tone.Danger) { v -> act { vm.action(name, "mute", "enabled" to v) } } }
                                    }
                                }

                                // ----------------------------------------------------------- inventory
                                PageTab.Inventory -> {
                                    if (s == null || (s.health == null && s.inventory.isEmpty())) {
                                        Text(stringResource(R.string.player_source_none), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    } else {
                                        // What the tapped slot holds, above the grids so it stays in view next to them.
                                        Text(
                                            chosenItem?.let { (if (it.count > 1) "${it.count} × " else "") + it.label + "  ·  " + it.id.substringBefore('[').substringBefore('{') } ?: stringResource(if (s.inventory.isEmpty() && s.armor.isEmpty() && s.enderChest.isEmpty()) R.string.player_inventory_empty else R.string.player_slot_empty),
                                            style = MaterialTheme.typography.bodyMedium, color = if (chosenItem != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Panel(stringResource(R.string.player_armor)) {
                                            // Head, chest, legs, feet, then what the other hand holds.
                                            val worn = listOf(103, 102, 101, 100, -106).map { slot -> s.armor.firstOrNull { it.slot == slot } }
                                            val loose = s.armor.filter { it.slot == null || it.slot !in listOf(103, 102, 101, 100, -106) }
                                            // Nine wide like the grids below, so the slots have the same size.
                                            val row: List<PlayerItem?> = (worn + loose).take(9)
                                            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                                repeat(9) { i ->
                                                    val item = row.getOrNull(i)
                                                    if (i < 5 || item != null) Slot(item, highlighted = false, chosen = item != null && item == chosenItem, modifier = Modifier.weight(1f)) { chosenItem = item }
                                                    else Spacer(Modifier.weight(1f))
                                                }
                                            }
                                        }
                                        Panel(stringResource(R.string.player_items)) {
                                            SlotGrid(s.inventory, first = 9, rows = 3, selectedSlot = null, chosen = chosenItem) { chosenItem = it }
                                            Text(stringResource(R.string.player_hotbar), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            SlotGrid(s.inventory, first = 0, rows = 1, selectedSlot = s.selectedSlot, chosen = chosenItem) { chosenItem = it }
                                        }
                                        if (s.enderChest.isNotEmpty()) Panel(stringResource(R.string.player_ender)) {
                                            SlotGrid(s.enderChest, first = 0, rows = 3, selectedSlot = null, chosen = chosenItem) { chosenItem = it }
                                        }
                                        if (live || offline) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            val q = stringResource(R.string.player_clear_inventory_confirm, name)
                                            if (live) Act(Icons.Rounded.Add, stringResource(R.string.player_give)) { ask = Ask.Give }
                                            if (s.inventory.isNotEmpty() || s.armor.isNotEmpty()) Act(Icons.Rounded.Delete, stringResource(R.string.player_clear_inventory), danger = true) { confirm = q to { chosenItem = null; act { if (live) vm.command("clear $name") else vm.offlineClear(name, false) } } }
                                            if (s.enderChest.isNotEmpty() && (helper || offline)) Act(Icons.Rounded.Delete, stringResource(R.string.player_clear_ender), danger = true) { confirm = q to { chosenItem = null; act { if (helper) vm.clearInventory(name, "ender_chest") else vm.offlineClear(name, true) } } }
                                        }
                                    }
                                }

                                // ---------------------------------------------------------- statistics
                                PageTab.Stats -> {
                                    val n = numbers
                                    if (n == null) {
                                        if (numbersRead) Text(stringResource(R.string.player_stats_none), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        else LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                                    } else {
                                        fun km(m: Long) = if (m >= 1000) "%.1f km".format(m / 1000f) else "$m m"
                                        val tiles = listOf(
                                            R.string.player_playtime to formatUptime(n.playSeconds * 1000, seconds = false), R.string.player_stat_distance to km(n.distanceMeters),
                                            R.string.player_stat_deaths to "%,d".format(n.deaths), R.string.player_stat_mob_kills to "%,d".format(n.mobKills),
                                            R.string.player_stat_player_kills to "%,d".format(n.playerKills), R.string.player_stat_jumps to "%,d".format(n.jumps),
                                            R.string.player_stat_mined to "%,d".format(n.blocksMined), R.string.player_stat_crafted to "%,d".format(n.itemsCrafted),
                                            R.string.player_stat_damage_dealt to "%,d ♥".format(n.damageDealt / 2), R.string.player_stat_damage_taken to "%,d ♥".format(n.damageTaken / 2),
                                        )
                                        tiles.chunked(2).forEach { pair ->
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                pair.forEach { (label, value) -> NumberTile(stringResource(label), value, Modifier.weight(1f)) }
                                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                                            }
                                        }
                                        TopList(stringResource(R.string.player_top_mined), n.mined)
                                        TopList(stringResource(R.string.player_top_crafted), n.crafted)
                                        // Mobs are not items: the game has no flat picture of them.
                                        TopList(stringResource(R.string.player_top_killed), n.killed, pictures = false)
                                        TopList(stringResource(R.string.player_top_killed_by), n.killedBy, pictures = false)
                                    }
                                }

                                // ------------------------------------------------------------- actions
                                PageTab.Actions -> {
                                    Panel(stringResource(R.string.player_group_talk)) {
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Act(Icons.AutoMirrored.Rounded.Chat, stringResource(R.string.players_message), enabled = live) { ask = Ask.Message }
                                            Act(Icons.Rounded.Title, stringResource(R.string.player_title), enabled = live) { ask = Ask.Title }
                                            Act(Icons.AutoMirrored.Rounded.Notes, stringResource(R.string.player_action_bar), enabled = live) { ask = Ask.ActionBar }
                                        }
                                        if (!live) Text(stringResource(R.string.player_needs_online), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Panel(stringResource(R.string.player_group_care)) {
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Act(Icons.Rounded.Favorite, stringResource(R.string.player_heal), enabled = live || offline) { act { if (live) { vm.heal(name) } else vm.offlineHeal(name) } }
                                            Act(Icons.Rounded.Restaurant, stringResource(R.string.player_feed), enabled = live || offline) { act { if (live) { vm.feed(name) } else vm.offlineHeal(name) } }
                                            Act(Icons.Rounded.AutoAwesome, stringResource(R.string.player_set_level), enabled = live || offline) { ask = Ask.Level }
                                            Act(Icons.Rounded.CleaningServices, stringResource(R.string.player_clear_effects), enabled = live) { act { vm.command("effect clear $name") } }
                                        }
                                        if (!live && !offline) Text(stringResource(R.string.player_needs_file), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Panel(stringResource(R.string.player_group_move)) {
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Act(Icons.Rounded.Home, stringResource(R.string.player_to_spawn), enabled = live || offline) { act { if (live) { vm.toSpawn(name) } else vm.offlineToSpawn(name) } }
                                            Act(Icons.Rounded.Place, stringResource(R.string.player_teleport_coords), enabled = live || offline) { ask = Ask.Teleport }
                                            Act(Icons.Rounded.Person, stringResource(R.string.player_teleport_to), enabled = live && ui.players.count { it.online } > 1) { ask = Ask.TeleportTo }
                                        }
                                    }
                                    Panel(stringResource(R.string.player_group_access)) {
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Act(Icons.Rounded.Star, stringResource(if (player.op) R.string.players_deop else R.string.players_make_op)) { act { vm.setOp(name, !player.op) } }
                                            Act(Icons.AutoMirrored.Rounded.PlaylistAddCheck, stringResource(if (player.whitelisted) R.string.players_unwhitelist else R.string.players_whitelist)) { act { vm.setWhitelisted(name, !player.whitelisted) } }
                                        }
                                    }
                                    Panel(stringResource(R.string.player_group_punish)) {
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Act(Icons.AutoMirrored.Rounded.Logout, stringResource(R.string.players_kick), enabled = live) { ask = Ask.Kick }
                                            if (player.banned) Act(Icons.Rounded.LockOpen, stringResource(R.string.players_pardon)) { act { vm.setBanned(name, false, "") } }
                                            else Act(Icons.Rounded.Block, stringResource(R.string.players_ban), danger = true) { ask = Ask.Ban }
                                            Act(Icons.Rounded.Public, stringResource(R.string.player_ban_ip), enabled = live, danger = true) { ask = Ask.BanIp }
                                            Act(Icons.Rounded.Bolt, stringResource(R.string.player_strike), enabled = live) { act { vm.strike(name) } }
                                            val kill = stringResource(R.string.player_kill_confirm, name)
                                            Act(Icons.Rounded.Dangerous, stringResource(R.string.player_kill), enabled = live, danger = true) { confirm = kill to { act { vm.command("kill $name") } } }
                                        }
                                    }
                                    if (offline) Panel(stringResource(R.string.player_danger)) {
                                        val q = stringResource(R.string.player_reset_confirm, name)
                                        Act(Icons.Rounded.RestartAlt, stringResource(R.string.player_reset), danger = true) { confirm = q to { act { vm.offlineReset(name) } } }
                                        Text(stringResource(R.string.player_reset_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        confirm?.let { (question, run) ->
            AlertDialog(
                onDismissRequest = { confirm = null }, text = { Text(question) },
                confirmButton = { TextButton(onClick = { run(); confirm = null }) { Text(stringResource(R.string.player_confirm), color = MaterialTheme.colorScheme.error) } },
                dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.cancel)) } },
            )
        }

        val send = stringResource(R.string.players_send)
        val save = stringResource(R.string.save)
        when (ask) {
            Ask.Message -> TextDialog(stringResource(R.string.player_message_title, name), stringResource(R.string.players_broadcast_hint), confirm = send, onDismiss = { ask = null }) { vm.message(name, it) }
            Ask.Title -> TextDialog(stringResource(R.string.player_title), stringResource(R.string.players_broadcast_hint), confirm = send, onDismiss = { ask = null }) { vm.title(name, it) }
            Ask.ActionBar -> TextDialog(stringResource(R.string.player_action_bar), stringResource(R.string.players_broadcast_hint), confirm = send, onDismiss = { ask = null }) { vm.actionBar(name, it) }
            Ask.Level -> TextDialog(stringResource(R.string.player_set_level), stringResource(R.string.players_level), initial = s?.level?.toString().orEmpty(), number = true, confirm = save, onDismiss = { ask = null }) { v ->
                v.toIntOrNull()?.let { n -> act { if (live) vm.command("xp set $name $n levels") else vm.offlineLevel(name, n) } }
            }
            Ask.Kick -> ReasonDialog(stringResource(R.string.players_kick_title, name), null, stringResource(R.string.players_kick), { ask = null }) { vm.kick(name, it); onClose() }
            Ask.Ban -> ReasonDialog(stringResource(R.string.players_ban_title, name), stringResource(R.string.players_ban_help), stringResource(R.string.players_ban), { ask = null }) { r -> act { vm.setBanned(name, true, r) } }
            Ask.BanIp -> ReasonDialog(stringResource(R.string.player_ban_ip), stringResource(R.string.players_ban_help), stringResource(R.string.players_ban), { ask = null }) { r -> act { vm.command("ban-ip $name $r".trim()) } }
            Ask.TeleportTo -> AlertDialog(
                onDismissRequest = { ask = null }, title = { Text(stringResource(R.string.player_teleport_to)) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Grouped {
                            ui.players.filter { it.online && it.name != name }.forEach { other ->
                                row(onClick = { act { vm.teleportTo(name, other.name) }; ask = null }) {
                                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                        PlayerHead(other.name, true, 32)
                                        Spacer(Modifier.width(12.dp))
                                        Text(other.name, style = MaterialTheme.typography.titleSmall)
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {}, dismissButton = { TextButton(onClick = { ask = null }) { Text(stringResource(R.string.cancel)) } },
            )
            Ask.Teleport -> {
                var x by remember { mutableStateOf(s?.position?.first?.toString().orEmpty()) }
                var y by remember { mutableStateOf(s?.position?.second?.toString().orEmpty()) }
                var z by remember { mutableStateOf(s?.position?.third?.toString().orEmpty()) }
                var dimension by remember { mutableStateOf(DIMENSIONS.firstOrNull { it.first == s?.dimension }?.first ?: "overworld") }
                fun clean(v: String) = v.filterIndexed { i, c -> c.isDigit() || (c == '-' && i == 0) }.take(9)
                val ok = listOf(x, y, z).all { it.toIntOrNull() != null }
                AlertDialog(
                    onDismissRequest = { ask = null }, title = { Text(stringResource(R.string.player_teleport_coords)) },
                    text = {
                        Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                val keys = KeyboardOptions(keyboardType = KeyboardType.Number)
                                OutlinedTextField(x, { x = clean(it) }, label = { Text("X") }, singleLine = true, keyboardOptions = keys, modifier = Modifier.weight(1f))
                                OutlinedTextField(y, { y = clean(it) }, label = { Text("Y") }, singleLine = true, keyboardOptions = keys, modifier = Modifier.weight(1f))
                                OutlinedTextField(z, { z = clean(it) }, label = { Text("Z") }, singleLine = true, keyboardOptions = keys, modifier = Modifier.weight(1f))
                            }
                            Choice(
                                DIMENSIONS.map { it.first }, dimension,
                                label = { id -> stringResource(DIMENSIONS.first { it.first == id }.second) },
                            ) { dimension = it }
                        }
                    },
                    confirmButton = {
                        TextButton(enabled = ok, onClick = {
                            act { if (live) vm.teleport(name, x.toInt(), y.toInt(), z.toInt(), dimension) else vm.offlineTeleport(name, x.toInt(), y.toInt(), z.toInt(), dimension) }
                            ask = null
                        }) { Text(stringResource(R.string.player_teleport)) }
                    },
                    dismissButton = { TextButton(onClick = { ask = null }) { Text(stringResource(R.string.cancel)) } },
                )
            }
            Ask.Give, Ask.Effect -> {
                val give = ask == Ask.Give
                var id by remember(give) { mutableStateOf("") }
                var first by remember(give) { mutableStateOf(if (give) "1" else "60") }
                var level by remember(give) { mutableStateOf("1") }
                val ok = Regex("^[a-z0-9_:. ]{2,60}$").matches(id.trim().lowercase()) && first.toIntOrNull() != null && level.toIntOrNull() != null
                AlertDialog(
                    onDismissRequest = { ask = null }, title = { Text(stringResource(if (give) R.string.player_give else R.string.player_effect_add)) },
                    text = {
                        Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(id, { id = it.take(60) }, label = { Text(stringResource(if (give) R.string.player_give_id else R.string.player_effect_id)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                val keys = KeyboardOptions(keyboardType = KeyboardType.Number)
                                OutlinedTextField(first, { first = it.filter(Char::isDigit).take(6) }, label = { Text(stringResource(if (give) R.string.player_give_count else R.string.player_effect_seconds)) }, singleLine = true, keyboardOptions = keys, modifier = Modifier.weight(1f))
                                if (!give) OutlinedTextField(level, { level = it.filter(Char::isDigit).take(3) }, label = { Text(stringResource(R.string.player_effect_level)) }, singleLine = true, keyboardOptions = keys, modifier = Modifier.weight(1f))
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(enabled = ok, onClick = {
                            act { if (give) vm.give(name, id, first.toInt()) else vm.effect(name, id, first.toInt(), level.toInt().coerceAtLeast(1)) }
                            ask = null
                        }) { Text(stringResource(if (give) R.string.player_give else R.string.player_effect_add)) }
                    },
                    dismissButton = { TextButton(onClick = { ask = null }) { Text(stringResource(R.string.cancel)) } },
                )
            }
            null -> Unit
        }
    }
}
