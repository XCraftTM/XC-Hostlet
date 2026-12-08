package dev.xcrafttm.hostlet.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import dev.xcrafttm.hostlet.R

private enum class PlayerFilter(val label: Int) {
    All(R.string.players_filter_all), Online(R.string.players_online), Ops(R.string.players_filter_ops),
    Whitelisted(R.string.players_whitelisted), Banned(R.string.players_banned),
}

/** A player's face from their skin (Java names only; others get a neutral tile). */
@Composable
internal fun PlayerHead(name: String, online: Boolean, size: Int) {
    Box {
        val shape = RoundedCornerShape((size / 5).dp)
        Box(Modifier.size(size.dp).clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHighest))
        if (!name.startsWith(".")) AsyncImage(model = "https://mc-heads.net/avatar/$name/${size * 3}", contentDescription = null, modifier = Modifier.size(size.dp).clip(shape))
        Box(Modifier.align(Alignment.BottomEnd).size((size / 3.4f).dp).background(MaterialTheme.colorScheme.surface, CircleShape).padding(2.dp).background(if (online) Color(0xFF2E9D4F) else MaterialTheme.colorScheme.outlineVariant, CircleShape))
    }
}

@Composable
internal fun playerTags(p: Player): String = listOfNotNull(
    stringResource(if (p.online) R.string.players_online else R.string.players_offline),
    if (p.op) stringResource(R.string.players_op) else null,
    if (p.whitelisted) stringResource(R.string.players_whitelisted) else null,
    if (p.banned) stringResource(R.string.players_banned) else null,
).joinToString(" · ")

/** Everyone the server knows: search, filters, and a sheet per player with their state and actions. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlayersTab(proxy: Boolean, vm: PlayersViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf<String?>(null) }
    var add by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(PlayerFilter.All) }
    if (proxy) {
        Text(stringResource(R.string.players_proxy), modifier = Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val shown = remember(ui.players, query, filter) {
        ui.players.filter { p ->
            (query.isBlank() || p.name.contains(query.trim(), ignoreCase = true)) && when (filter) {
                PlayerFilter.All -> true
                PlayerFilter.Online -> p.online
                PlayerFilter.Ops -> p.op
                PlayerFilter.Whitelisted -> p.whitelisted
                PlayerFilter.Banned -> p.banned
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                leadingIcon = { Icon(Icons.Rounded.Search, null) }, placeholder = { Text(stringResource(R.string.players_search)) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            )
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PlayerFilter.entries.forEach { f ->
                    val count = when (f) {
                        PlayerFilter.All -> ui.players.size
                        PlayerFilter.Online -> ui.players.count { it.online }
                        PlayerFilter.Ops -> ui.players.count { it.op }
                        PlayerFilter.Whitelisted -> ui.players.count { it.whitelisted }
                        PlayerFilter.Banned -> ui.players.count { it.banned }
                    }
                    FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text("${stringResource(f.label)} $count") })
                }
            }
            if (ui.running && ui.tps != null) Text(stringResource(R.string.players_tps, ui.tps!!, ui.mspt ?: 0.0), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            if (!ui.running) Text(stringResource(R.string.players_stopped), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            if (shown.isEmpty()) Text(stringResource(R.string.players_empty), modifier = Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            androidx.compose.material3.pulltorefresh.PullToRefreshBox(isRefreshing = false, onRefresh = { vm.reload() }, modifier = Modifier.fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 88.dp)) {
                items(shown, key = { it.name }) { p ->
                    Row(Modifier.fillMaxWidth().clickable { selected = p.name }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        PlayerHead(p.name, p.online, 38)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(playerTags(p), style = MaterialTheme.typography.bodySmall, color = if (p.banned) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                }
            }
            }
        }
        FloatingActionButton(onClick = { add = true }, modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)) { Icon(Icons.Rounded.Add, stringResource(R.string.players_add)) }
    }

    ui.players.firstOrNull { it.name == selected }?.let { PlayerPage(it, ui, vm) { selected = null } }
    if (add) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { add = false },
            title = { Text(stringResource(R.string.players_add)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it.trim().take(17) }, singleLine = true, label = { Text(stringResource(R.string.players_name)) })
                }
            },
            confirmButton = {
                Row {
                    TextButton(enabled = PlayersViewModel.validName(name), onClick = { vm.setWhitelisted(name, true); add = false }) { Text(stringResource(R.string.players_whitelist)) }
                    TextButton(enabled = PlayersViewModel.validName(name), onClick = { vm.setOp(name, true); add = false }) { Text(stringResource(R.string.players_make_op)) }
                }
            },
            dismissButton = { TextButton(onClick = { add = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
