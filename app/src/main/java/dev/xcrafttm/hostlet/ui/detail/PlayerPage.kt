package dev.xcrafttm.hostlet.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.xcrafttm.hostlet.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        content()
    }
}

@Composable
private fun Info(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(110.dp))
        Text(value, style = MaterialTheme.typography.bodySmall)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Items(title: String, items: List<PlayerItem>) {
    if (items.isEmpty()) return
    Text("$title (${items.size})", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items.forEach {
            Text(
                if (it.count > 1) "${it.count}× ${it.label}" else it.label, style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.shapes.small).padding(horizontal = 6.dp, vertical = 3.dp),
            )
        }
    }
}

/**
 * One player's own page: what is known about them and everything that can be done with them.
 * While they are online the actions go to the server (console commands, plus the helper plugin's
 * extras when it runs); while the server is stopped the same page edits their save file and the
 * server's lists directly.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun PlayerPage(player: Player, ui: PlayersUi, vm: PlayersViewModel, onClose: () -> Unit) {
    val name = player.name
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var state by remember(name) { mutableStateOf<PlayerState?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(name, player.online, ui.helper, tick) { state = vm.state(name) }
    // While the page is open on an online player the numbers follow the game.
    LaunchedEffect(name, player.online, ui.helper) { while (player.online && ui.helper) { delay(3000); tick++ } }
    /** Runs something and looks at the result a moment later. */
    fun act(block: () -> Unit) { block(); scope.launch { delay(700); tick++ } }
    var text by remember(name) { mutableStateOf("") }
    var confirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    var level by remember { mutableStateOf(false) }

    val live = player.online && ui.running
    val helper = live && ui.helper
    // The save file can be changed while the server is stopped and the player has one.
    val offline = !ui.running && state?.health != null
    val s = state

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(name) },
                    navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
                    actions = { IconButton(onClick = { tick++ }) { Icon(Icons.Rounded.Refresh, stringResource(R.string.player_refresh)) } },
                )
            },
        ) { pad ->
            Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PlayerHead(name, player.online, 60)
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(name, style = MaterialTheme.typography.titleLarge)
                        Text(playerTags(player), style = MaterialTheme.typography.bodySmall, color = if (player.banned) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                        s?.uuid?.let { id ->
                            Text(id, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline, modifier = Modifier.clickable { clipboard.setText(AnnotatedString(id)) })
                        }
                    }
                }
                ui.message?.let { m ->
                    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.errorContainer, MaterialTheme.shapes.medium).clickable { vm.clearMessage() }.padding(10.dp)) {
                        Text(m, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                    }
                }
                Text(
                    stringResource(when { helper && s?.live == true -> R.string.player_source_live; ui.running -> R.string.player_source_saved; offline -> R.string.player_source_offline; else -> R.string.player_source_none }),
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline,
                )

                if (s?.health != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        @Composable
                        fun tile(label: String, value: String) = Column(
                            Modifier.weight(1f).background(MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.shapes.medium).padding(vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(value, style = MaterialTheme.typography.titleSmall)
                        }
                        tile(stringResource(R.string.players_health), "%.0f / %.0f".format(s.health, s.maxHealth ?: 20.0))
                        s.food?.let { tile(stringResource(R.string.players_food), "$it / 20") }
                        s.level?.let { tile(stringResource(R.string.players_level), "$it") }
                        s.ping?.let { tile(stringResource(R.string.player_ping), "$it ms") }
                    }
                }

                if (s != null) Section(stringResource(R.string.player_about)) {
                    Column {
                        s.position?.let { (x, y, z) -> Info(stringResource(R.string.player_position), "$x, $y, $z · ${s.dimension ?: "overworld"}") }
                        s.client?.let { Info(stringResource(R.string.player_client), it) }
                        s.ip?.let { Info(stringResource(R.string.player_ip), it) }
                        s.locale?.let { Info(stringResource(R.string.player_locale), it) }
                        val date = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                        s.firstPlayed?.let { Info(stringResource(R.string.player_first), date.format(Date(it))) }
                        if (!s.live) s.lastSeen?.let { Info(stringResource(R.string.player_last), date.format(Date(it))) }
                        if (s.effects > 0) Info(stringResource(R.string.player_effects), "${s.effects}")
                    }
                }

                // ---- game mode: a command while they play, their save file while the server is stopped
                if (live || offline) Section(stringResource(R.string.players_mode)) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("survival" to R.string.gamemode_survival, "creative" to R.string.gamemode_creative, "adventure" to R.string.gamemode_adventure, "spectator" to R.string.gamemode_spectator).forEachIndexed { i, (mode, label) ->
                            FilterChip(selected = s?.gamemode == i, onClick = { act { if (live) vm.command("gamemode $mode $name") else vm.offlineGamemode(name, i) } }, label = { Text(stringResource(label)) })
                        }
                    }
                }

                if (live || offline) Section(stringResource(R.string.player_actions)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (helper) {
                            FilledTonalButton(onClick = { act { vm.action(name, "heal") } }) { Text(stringResource(R.string.player_heal)) }
                            FilledTonalButton(onClick = { act { vm.action(name, "feed") } }) { Text(stringResource(R.string.player_feed)) }
                        } else if (offline) FilledTonalButton(onClick = { act { vm.offlineHeal(name) } }) { Text(stringResource(R.string.player_heal)) }
                        if (helper || offline) FilledTonalButton(onClick = { act { if (helper) vm.action(name, "teleport_to_spawn") else vm.offlineToSpawn(name) } }) { Text(stringResource(R.string.player_to_spawn)) }
                        FilledTonalButton(onClick = { level = true }) { Text(stringResource(R.string.player_set_level)) }
                        if (live) OutlinedButton(onClick = { act { vm.command("effect clear $name") } }) { Text(stringResource(R.string.player_clear_effects)) }
                        if (helper) OutlinedButton(onClick = { act { vm.action(name, "strike") } }) { Text(stringResource(R.string.player_strike)) }
                        val kill = stringResource(R.string.player_kill_confirm, name)
                        if (live) OutlinedButton(onClick = { confirm = kill to { act { vm.command("kill $name") } } }) { Text(stringResource(R.string.player_kill), color = MaterialTheme.colorScheme.error) }
                    }
                    if (helper && s != null) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = s.frozen, onClick = { act { vm.action(name, "freeze", "enabled" to !s.frozen) } }, label = { Text(stringResource(R.string.player_freeze)) })
                        FilterChip(selected = s.muted, onClick = { act { vm.action(name, "mute", "enabled" to !s.muted) } }, label = { Text(stringResource(R.string.player_mute)) })
                        FilterChip(selected = s.mayFly, onClick = { act { vm.patch(name, "may_fly" to !s.mayFly) } }, label = { Text(stringResource(R.string.player_fly)) })
                        FilterChip(selected = s.invulnerable, onClick = { act { vm.patch(name, "invulnerable" to !s.invulnerable) } }, label = { Text(stringResource(R.string.player_invulnerable)) })
                    }
                }

                if (s != null && (s.inventory.isNotEmpty() || s.armor.isNotEmpty() || s.enderChest.isNotEmpty() || live || offline)) Section(stringResource(R.string.player_inventory)) {
                    if (s.inventory.isEmpty() && s.armor.isEmpty() && s.enderChest.isEmpty()) Text(stringResource(R.string.player_inventory_empty), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Items(stringResource(R.string.player_armor), s.armor)
                    Items(stringResource(R.string.player_items), s.inventory)
                    Items(stringResource(R.string.player_ender), s.enderChest)
                    if (live || offline) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val q = stringResource(R.string.player_clear_inventory_confirm, name)
                        if (s.inventory.isNotEmpty() || s.armor.isNotEmpty()) OutlinedButton(onClick = { confirm = q to { act { if (live) vm.command("clear $name") else vm.offlineClear(name, false) } } }) { Text(stringResource(R.string.player_clear_inventory)) }
                        if (s.enderChest.isNotEmpty() && (helper || offline)) OutlinedButton(onClick = { confirm = q to { act { if (helper) vm.clearInventory(name, "ender_chest") else vm.offlineClear(name, true) } } }) { Text(stringResource(R.string.player_clear_ender)) }
                    }
                }

                Section(stringResource(R.string.player_moderation)) {
                    // One field serves the private message and the reason of a kick or ban.
                    OutlinedTextField(value = text, onValueChange = { text = it.take(120) }, singleLine = true, modifier = Modifier.fillMaxWidth(), placeholder = { Text(stringResource(if (live) R.string.players_text_hint else R.string.player_reason_hint)) })
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (live) {
                            FilledTonalButton(enabled = text.isNotBlank(), onClick = { vm.command("tell $name ${text.trim()}"); text = "" }) { Text(stringResource(R.string.players_message)) }
                            OutlinedButton(onClick = { vm.command("kick $name ${text.trim()}".trim()); onClose() }) { Text(stringResource(R.string.players_kick)) }
                        }
                        OutlinedButton(onClick = { act { vm.setOp(name, !player.op) } }) { Text(stringResource(if (player.op) R.string.players_deop else R.string.players_make_op)) }
                        OutlinedButton(onClick = { act { vm.setWhitelisted(name, !player.whitelisted) } }) { Text(stringResource(if (player.whitelisted) R.string.players_unwhitelist else R.string.players_whitelist)) }
                        val ban = stringResource(R.string.player_ban_confirm, name)
                        OutlinedButton(onClick = { if (player.banned) act { vm.setBanned(name, false, "") } else confirm = ban to { act { vm.setBanned(name, true, text.trim()) } } }) {
                            Text(stringResource(if (player.banned) R.string.players_pardon else R.string.players_ban), color = MaterialTheme.colorScheme.error)
                        }
                        if (live) OutlinedButton(onClick = { confirm = ban to { act { vm.command("ban-ip $name ${text.trim()}".trim()) } } }) { Text(stringResource(R.string.player_ban_ip), color = MaterialTheme.colorScheme.error) }
                    }
                }

                if (offline) Section(stringResource(R.string.player_danger)) {
                    val q = stringResource(R.string.player_reset_confirm, name)
                    OutlinedButton(onClick = { confirm = q to { act { vm.offlineReset(name) } } }) { Text(stringResource(R.string.player_reset), color = MaterialTheme.colorScheme.error) }
                    Text(stringResource(R.string.player_reset_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (ui.running && !player.online) Text(stringResource(R.string.player_offline_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        confirm?.let { (question, run) ->
            AlertDialog(
                onDismissRequest = { confirm = null }, text = { Text(question) },
                confirmButton = { TextButton(onClick = { run(); confirm = null }) { Text(stringResource(R.string.player_confirm), color = MaterialTheme.colorScheme.error) } },
                dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.cancel)) } },
            )
        }
        if (level) {
            var value by remember { mutableStateOf(s?.level?.toString() ?: "") }
            AlertDialog(
                onDismissRequest = { level = false }, title = { Text(stringResource(R.string.player_set_level)) },
                text = { OutlinedTextField(value, { v -> value = v.filter(Char::isDigit).take(5) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)) },
                confirmButton = {
                    TextButton(enabled = value.isNotEmpty(), onClick = {
                        val n = value.toInt()
                        act { if (live) vm.command("xp set $name $n levels") else vm.offlineLevel(name, n) }
                        level = false
                    }) { Text(stringResource(R.string.save)) }
                },
                dismissButton = { TextButton(onClick = { level = false }) { Text(stringResource(R.string.cancel)) } },
            )
        }
    }
}
