package dev.xcrafttm.hostlet.ui.detail

import androidx.compose.foundation.verticalScroll
import dev.xcrafttm.hostlet.ui.common.popIn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import dev.xcrafttm.hostlet.R
import dev.xcrafttm.hostlet.ui.common.formatUptime

private enum class PlayerFilter(val label: Int) {
    All(R.string.players_filter_all), Online(R.string.players_online), Ops(R.string.players_filter_ops),
    Whitelisted(R.string.players_whitelisted), Banned(R.string.players_banned),
}

private enum class PlayerSort(val label: Int) {
    Activity(R.string.players_sort_activity), Name(R.string.players_sort_name), Playtime(R.string.players_sort_playtime), Seen(R.string.players_sort_seen),
}

internal val OpColor = Color(0xFFD99A00)
internal val WhitelistColor = Color(0xFF3B82F6)
internal val OnlineColor = Color(0xFF2E9D4F)

/** A player's face from their skin (Java names only; others get a neutral tile). */
@Composable
internal fun PlayerHead(name: String, online: Boolean, size: Int) {
    Box {
        val shape = RoundedCornerShape((size / 5).dp)
        Box(Modifier.size(size.dp).clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHighest))
        if (!name.startsWith(".")) AsyncImage(model = "https://mc-heads.net/avatar/$name/${size * 3}", contentDescription = null, modifier = Modifier.size(size.dp).clip(shape))
        Box(Modifier.align(Alignment.BottomEnd).size((size / 3.4f).dp).background(MaterialTheme.colorScheme.surface, CircleShape).padding(2.dp).background(if (online) OnlineColor else MaterialTheme.colorScheme.outlineVariant, CircleShape))
    }
}

/** A small coloured label: what a player is on this server. */
@Composable
internal fun Badge(text: String, color: Color) {
    Text(
        text, style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1,
        modifier = Modifier.background(color.copy(alpha = 0.14f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

@Composable
internal fun PlayerBadges(p: Player) {
    if (p.op) Badge(stringResource(R.string.players_op), OpColor)
    if (p.whitelisted) Badge(stringResource(R.string.players_whitelisted), WhitelistColor)
    if (p.banned) Badge(stringResource(R.string.players_banned), MaterialTheme.colorScheme.error)
}

/** "3 h ago" for a moment in the past. */
@Composable
internal fun ago(time: Long): String {
    val minutes = ((System.currentTimeMillis() - time) / 60_000).coerceAtLeast(0)
    return when {
        minutes < 1 -> stringResource(R.string.players_seen_now)
        minutes < 60 -> stringResource(R.string.players_seen_minutes, minutes.toInt())
        minutes < 48 * 60 -> stringResource(R.string.players_seen_hours, (minutes / 60).toInt())
        else -> stringResource(R.string.players_seen_days, (minutes / 1440).toInt())
    }
}

/** Asks for the optional reason of a kick or ban before it happens. */
@Composable
internal fun ReasonDialog(title: String, help: String?, confirm: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (help != null) Text(help, style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(reason, { reason = it.take(120) }, singleLine = true, label = { Text(stringResource(R.string.players_reason)) }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(reason.trim()); onDismiss() }) { Text(confirm, color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** What is about to happen to whom, waiting for its reason. */
private data class Punish(val ban: Boolean, val names: List<String>)

/**
 * Everyone the server knows: who is on, who may join, who may not. A tap opens a player's own
 * page; a long press chooses several for one step. Works while the server runs (commands) and
 * while it is stopped (its list files).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun PlayersTab(proxy: Boolean, vm: PlayersViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf<String?>(null) }
    var add by remember { mutableStateOf(false) }
    var broadcast by remember { mutableStateOf(false) }
    var punish by remember { mutableStateOf<Punish?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(PlayerFilter.All) }
    var sort by rememberSaveable { mutableStateOf(PlayerSort.Activity) }
    var sortMenu by remember { mutableStateOf(false) }
    var chosen by remember { mutableStateOf(emptySet<String>()) }
    val arrivals = dev.xcrafttm.hostlet.ui.common.rememberArrivals()
    if (proxy) {
        Text(stringResource(R.string.players_proxy), modifier = Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val shown = remember(ui.players, query, filter, sort) {
        ui.players.filter { p ->
            (query.isBlank() || p.name.contains(query.trim(), ignoreCase = true) || p.uuid?.contains(query.trim(), ignoreCase = true) == true) && when (filter) {
                PlayerFilter.All -> true
                PlayerFilter.Online -> p.online
                PlayerFilter.Ops -> p.op
                PlayerFilter.Whitelisted -> p.whitelisted
                PlayerFilter.Banned -> p.banned
            }
        }.sortedWith(
            when (sort) {
                PlayerSort.Activity -> compareBy<Player>({ !it.online }, { -(it.lastSeen ?: 0) }, { it.name.lowercase() })
                PlayerSort.Name -> compareBy { it.name.lowercase() }
                PlayerSort.Playtime -> compareBy<Player>({ -(it.playSeconds ?: -1) }, { it.name.lowercase() })
                PlayerSort.Seen -> compareBy<Player>({ -(if (it.online) Long.MAX_VALUE else it.lastSeen ?: 0) }, { it.name.lowercase() })
            },
        )
    }
    val picked = chosen.filter { n -> ui.players.any { it.name == n } }
    BackHandler(enabled = picked.isNotEmpty()) { chosen = emptySet() }
    val online = ui.players.count { it.online }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            run {
                // ---- the server at a glance, and the one switch that decides who may join
                Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (!ui.running) stringResource(R.string.players_summary_known, ui.players.size)
                                else ui.maxPlayers?.let { stringResource(R.string.players_summary_online, online, it) } ?: stringResource(R.string.players_summary_online_simple, online),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                listOfNotNull(
                                    if (ui.running) stringResource(R.string.players_summary_known, ui.players.size) else stringResource(R.string.players_stopped),
                                    if (ui.running && ui.tps != null) stringResource(R.string.players_tps, ui.tps!!, ui.mspt ?: 0.0) else null,
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(stringResource(R.string.players_whitelist_switch), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(end = 8.dp))
                                Switch(checked = ui.whitelistOn, onCheckedChange = { vm.setWhitelistOn(it) })
                            }
                        }
                    }
                }
            }
            OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true, shape = CircleShape,
                leadingIcon = { Icon(Icons.Rounded.Search, null) }, placeholder = { Text(stringResource(R.string.players_search)) },
                trailingIcon = {
                    Box {
                        IconButton(onClick = { sortMenu = true }) { Icon(Icons.AutoMirrored.Rounded.Sort, stringResource(R.string.players_sort)) }
                        DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                            PlayerSort.entries.forEach { s ->
                                DropdownMenuItem(
                                    text = { Text(stringResource(s.label)) }, onClick = { sort = s; sortMenu = false },
                                    trailingIcon = { if (sort == s) Icon(Icons.Rounded.Check, null) },
                                )
                            }
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
            )
            val counts = mapOf(
                PlayerFilter.All to ui.players.size, PlayerFilter.Online to online, PlayerFilter.Ops to ui.players.count { it.op },
                PlayerFilter.Whitelisted to ui.players.count { it.whitelisted }, PlayerFilter.Banned to ui.players.count { it.banned },
            )
            dev.xcrafttm.hostlet.ui.common.Choice(PlayerFilter.entries, filter, { "${stringResource(it.label)} ${counts[it]}" }, Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) { filter = it }
            ui.message?.let { m ->
                Text(
                    m, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.errorContainer).combinedClickable(onClick = vm::clearMessage).padding(10.dp),
                )
            }
            androidx.compose.material3.pulltorefresh.PullToRefreshBox(isRefreshing = false, onRefresh = { vm.reload() }, modifier = Modifier.fillMaxSize()) {
                if (shown.isEmpty() && ui.loaded) {
                    Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Icon(Icons.Rounded.Group, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(12.dp))
                        if (ui.players.isEmpty()) {
                            Text(stringResource(R.string.players_none_title), style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(6.dp))
                            Text(stringResource(R.string.players_none_text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                        } else Text(stringResource(R.string.players_none_match), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 170.dp), verticalArrangement = Arrangement.spacedBy(dev.xcrafttm.hostlet.ui.common.Expressive.Gap)) {
                    itemsIndexed(shown, key = { _, it -> it.name }) { index, p ->
                        PlayerCard(
                            p, running = ui.running, selected = p.name in picked, shape = dev.xcrafttm.hostlet.ui.common.Expressive.segment(index, shown.size),
                            modifier = Modifier.animateItem(placementSpec = dev.xcrafttm.hostlet.ui.common.softSpring()).popIn(index, arrivals, p.name),
                            onOpen = { if (picked.isEmpty()) selected = p.name else chosen = if (p.name in picked) picked.toSet() - p.name else picked.toSet() + p.name },
                            onLongPress = { chosen = if (p.name in picked) picked.toSet() - p.name else picked.toSet() + p.name },
                            onKick = { punish = Punish(false, listOf(p.name)) }, onBan = { punish = Punish(true, listOf(p.name)) }, vm = vm,
                        )
                    }
                }
            }
        }
        // Several players chosen: what can be done with all of them floats above the list.
        androidx.compose.animation.AnimatedVisibility(
            visible = picked.isNotEmpty(), modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp),
            enter = androidx.compose.animation.scaleIn(dev.xcrafttm.hostlet.ui.common.jellySpring(), initialScale = 0.7f) + androidx.compose.animation.fadeIn() + androidx.compose.animation.slideInVertically { it / 2 },
            exit = androidx.compose.animation.scaleOut(targetScale = 0.8f) + androidx.compose.animation.fadeOut(),
        ) {
            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = dev.xcrafttm.hostlet.ui.common.Expressive.Card, shadowElevation = 6.dp, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(start = 4.dp, end = 4.dp, bottom = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { chosen = emptySet() }) { Icon(Icons.Rounded.Close, stringResource(R.string.cancel)) }
                        Text(stringResource(R.string.players_chosen, picked.size), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        IconButton(onClick = { chosen = if (picked.size == shown.size) emptySet() else shown.map { it.name }.toSet() }) { Icon(Icons.Rounded.SelectAll, stringResource(R.string.select_all)) }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val players = ui.players.filter { it.name in picked }
                        AssistChip(onClick = { vm.bulk(picked) { vm.setWhitelisted(it, true) }; chosen = emptySet() }, label = { Text(stringResource(R.string.players_whitelist)) }, leadingIcon = { Icon(Icons.Rounded.PlaylistAddCheck, null, Modifier.size(18.dp)) })
                        if (players.any { it.whitelisted }) AssistChip(onClick = { vm.bulk(picked) { vm.setWhitelisted(it, false) }; chosen = emptySet() }, label = { Text(stringResource(R.string.players_unwhitelist)) })
                        AssistChip(onClick = { vm.bulk(picked) { vm.setOp(it, true) }; chosen = emptySet() }, label = { Text(stringResource(R.string.players_make_op)) }, leadingIcon = { Icon(Icons.Rounded.Star, null, Modifier.size(18.dp)) })
                        if (players.any { it.op }) AssistChip(onClick = { vm.bulk(picked) { vm.setOp(it, false) }; chosen = emptySet() }, label = { Text(stringResource(R.string.players_deop)) })
                        if (players.any { it.online }) AssistChip(onClick = { punish = Punish(false, players.filter { it.online }.map { it.name }) }, label = { Text(stringResource(R.string.players_kick)) })
                        if (players.any { it.banned }) AssistChip(onClick = { vm.bulk(picked) { vm.setBanned(it, false, "") }; chosen = emptySet() }, label = { Text(stringResource(R.string.players_pardon)) })
                        AssistChip(onClick = { punish = Punish(true, picked) }, label = { Text(stringResource(R.string.players_ban), color = MaterialTheme.colorScheme.error) }, leadingIcon = { Icon(Icons.Rounded.Block, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error) })
                    }
                }
            }
        }
        if (picked.isEmpty()) Column(Modifier.align(Alignment.BottomEnd).padding(16.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (ui.running && online > 0) SmallFloatingActionButton(onClick = { broadcast = true }, containerColor = MaterialTheme.colorScheme.secondaryContainer) { Icon(Icons.Rounded.Campaign, stringResource(R.string.players_broadcast)) }
            FloatingActionButton(onClick = { add = true }) { Icon(Icons.Rounded.PersonAdd, stringResource(R.string.players_add)) }
        }
    }

    ui.players.firstOrNull { it.name == selected }?.let { PlayerPage(it, ui, vm) { selected = null } }

    punish?.let { p ->
        val who = if (p.names.size == 1) p.names.first() else stringResource(R.string.players_several, p.names.size)
        ReasonDialog(
            title = stringResource(if (p.ban) R.string.players_ban_title else R.string.players_kick_title, who),
            help = if (p.ban) stringResource(R.string.players_ban_help) else null,
            confirm = stringResource(if (p.ban) R.string.players_ban else R.string.players_kick),
            onDismiss = { punish = null },
        ) { reason ->
            vm.bulk(p.names) { if (p.ban) vm.setBanned(it, true, reason) else vm.kick(it, reason) }
            chosen = emptySet()
        }
    }

    if (add) AddPlayersDialog(onDismiss = { add = false }) { names, op ->
        vm.bulk(names) { if (op) vm.setOp(it, true) else vm.setWhitelisted(it, true) }
    }

    if (broadcast) {
        var text by remember { mutableStateOf("") }
        var kind by remember { mutableIntStateOf(0) }
        AlertDialog(
            onDismissRequest = { broadcast = false },
            title = { Text(stringResource(R.string.players_broadcast)) },
            text = {
                Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(R.string.players_broadcast_chat, R.string.players_broadcast_title, R.string.players_broadcast_bar).forEachIndexed { i, label ->
                            FilterChip(selected = kind == i, onClick = { kind = i }, label = { Text(stringResource(label)) })
                        }
                    }
                    OutlinedTextField(text, { text = it.take(200) }, label = { Text(stringResource(R.string.players_broadcast_hint)) }, modifier = Modifier.fillMaxWidth(), maxLines = 3)
                }
            },
            confirmButton = {
                TextButton(enabled = text.isNotBlank(), onClick = {
                    when (kind) { 0 -> vm.message("@a", text); 1 -> vm.title("@a", text); else -> vm.actionBar("@a", text) }
                    broadcast = false
                }) { Text(stringResource(R.string.players_send)) }
            },
            dismissButton = { TextButton(onClick = { broadcast = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlayerCard(
    p: Player, running: Boolean, selected: Boolean, shape: androidx.compose.ui.graphics.Shape, modifier: Modifier,
    onOpen: () -> Unit, onLongPress: () -> Unit, onKick: () -> Unit, onBan: () -> Unit, vm: PlayersViewModel,
) {
    var menu by remember { mutableStateOf(false) }
    Surface(
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        shape = shape,
        modifier = modifier.fillMaxWidth().then(if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape) else Modifier),
    ) {
        Row(Modifier.combinedClickable(onClick = onOpen, onLongClick = onLongPress).padding(start = 12.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            PlayerHead(p.name, p.online, 44)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(p.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    PlayerBadges(p)
                }
                val seen = when {
                    p.online -> stringResource(R.string.players_online)
                    p.lastSeen != null -> ago(p.lastSeen)
                    else -> stringResource(R.string.players_never)
                }
                val played = p.playSeconds?.takeIf { it > 0 }?.let { stringResource(R.string.players_played, formatUptime(it * 1000, seconds = false)) }
                Text(
                    listOfNotNull(seen, played).joinToString(" · "), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (p.online) OnlineColor else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (p.banned && !p.banReason.isNullOrBlank()) Text(stringResource(R.string.player_ban_reason, p.banReason), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.players_more)) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    if (p.online && running) DropdownMenuItem(text = { Text(stringResource(R.string.players_kick)) }, leadingIcon = { Icon(Icons.Rounded.Logout, null) }, onClick = { menu = false; onKick() })
                    DropdownMenuItem(
                        text = { Text(stringResource(if (p.whitelisted) R.string.players_unwhitelist else R.string.players_whitelist)) }, leadingIcon = { Icon(Icons.Rounded.PlaylistAddCheck, null) },
                        onClick = { menu = false; vm.setWhitelisted(p.name, !p.whitelisted) },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(if (p.op) R.string.players_deop else R.string.players_make_op)) }, leadingIcon = { Icon(Icons.Rounded.Star, null) },
                        onClick = { menu = false; vm.setOp(p.name, !p.op) },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(if (p.banned) R.string.players_pardon else R.string.players_ban), color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Rounded.Block, null, tint = MaterialTheme.colorScheme.error) },
                        onClick = { menu = false; if (p.banned) vm.setBanned(p.name, false, "") else onBan() },
                    )
                }
            }
        }
    }
}

/** Adds one or several players by name: to the whitelist, or as operators. */
@Composable
private fun AddPlayersDialog(onDismiss: () -> Unit, onAdd: (List<String>, op: Boolean) -> Unit) {
    var text by remember { mutableStateOf("") }
    val names = text.split(Regex("[\\s,;]+")).filter { it.isNotBlank() }.distinct()
    val bad = names.filterNot(PlayersViewModel::validName)
    val ok = names.isNotEmpty() && bad.isEmpty()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.players_add)) },
        text = {
            Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(text, { text = it.take(2000) }, label = { Text(stringResource(R.string.players_name)) }, isError = bad.isNotEmpty(), modifier = Modifier.fillMaxWidth(), maxLines = 4)
                Text(
                    if (bad.isEmpty()) stringResource(R.string.players_add_help) else stringResource(R.string.players_add_invalid, bad.take(3).joinToString(", ")),
                    style = MaterialTheme.typography.bodySmall, color = if (bad.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                )
            }
        },
        confirmButton = {
            Row {
                TextButton(enabled = ok, onClick = { onAdd(names, true); onDismiss() }) { Text(stringResource(R.string.players_make_op)) }
                TextButton(enabled = ok, onClick = { onAdd(names, false); onDismiss() }) { Text(stringResource(R.string.players_whitelist)) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
