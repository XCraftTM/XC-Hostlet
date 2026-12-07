package dev.xcrafttm.hostlet.ui.servers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.xcrafttm.hostlet.R
import dev.xcrafttm.hostlet.data.InstallState
import dev.xcrafttm.hostlet.server.ServerState
import dev.xcrafttm.hostlet.ui.common.BackgroundSetupCard
import dev.xcrafttm.hostlet.ui.common.SoftwareIcon
import dev.xcrafttm.hostlet.ui.common.stateColor
import dev.xcrafttm.hostlet.ui.common.stateLabel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ServersScreen(onCreate: () -> Unit, onOpen: (Long) -> Unit, onConnector: () -> Unit, onSystem: () -> Unit, vm: ServersViewModel = hiltViewModel()) {
    val items by vm.items.collectAsStateWithLifecycle()
    val types by vm.types.collectAsStateWithLifecycle()
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = { LargeFlexibleTopAppBar(title = { Text(stringResource(R.string.servers_title)) }, scrollBehavior = scroll, actions = { androidx.compose.material3.IconButton(onClick = onConnector) { Icon(Icons.Rounded.Hub, stringResource(R.string.connector_title)) } }) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onCreate,
                icon = { Icon(Icons.Rounded.Add, null) },
                text = { Text(stringResource(R.string.new_server)) },
            )
        },
    ) { pad ->
        if (items.isEmpty()) {
            Column(Modifier.padding(pad).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                dev.xcrafttm.hostlet.ui.system.SystemCard(onSystem)
                BackgroundSetupCard()
            }
            Column(
                Modifier.fillMaxSize().padding(pad).padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(Icons.Rounded.Dns, null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(16.dp))
                Text(stringResource(R.string.servers_empty_title), style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.servers_empty_text),
                    style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding(), bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "system") { dev.xcrafttm.hostlet.ui.system.SystemCard(onSystem) }
                item(key = "exit") {
                    val exit by vm.lastExit.collectAsStateWithLifecycle()
                    exit?.let { (reason, names) ->
                        ElevatedCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp)) {
                                Text(stringResource(R.string.exit_title, names), style = MaterialTheme.typography.titleSmall)
                                Text(stringResource(reason), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                androidx.compose.material3.TextButton(onClick = vm::dismissLastExit) { Text(stringResource(R.string.problem_dismiss)) }
                            }
                        }
                    }
                }
                item(key = "setup") { BackgroundSetupCard() }
                items(items, key = { it.server.id }) { item ->
                    ServerCard(item, types[item.server.software], onOpen = { onOpen(item.server.id) }, onStart = { vm.start(item.server.id) }, onStop = { vm.stop(item.server.id) })
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ServerCard(
    item: ServerItem,
    type: dev.xcrafttm.hostlet.mcjars.SoftwareType?,
    onOpen: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    val s = item.server
    ElevatedCard(onClick = onOpen, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SoftwareIcon(s.software, type, 48.dp)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(s.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${type?.name ?: s.software} ${s.version} · ${stringResource(R.string.port)} ${s.port}",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        stateLabel(item.state, s.installState, item.sleeping),
                        style = MaterialTheme.typography.labelLarge, color = stateColor(item.state, s.installState, item.sleeping),
                    )
                }
                if (s.installState == InstallState.Ready) {
                    val running = item.state == ServerState.Running || item.state == ServerState.Starting
                    Box {
                        if (running || item.state == ServerState.Stopping || item.sleeping) {
                            FilledTonalIconButton(onClick = onStop, enabled = item.state != ServerState.Stopping) {
                                Icon(Icons.Rounded.Stop, stringResource(R.string.stop))
                            }
                        } else {
                            FilledIconButton(onClick = onStart) { Icon(Icons.Rounded.PlayArrow, stringResource(R.string.start)) }
                        }
                    }
                }
            }
            item.install?.let { p ->
                Spacer(Modifier.height(12.dp))
                if (p.fraction != null) LinearWavyProgressIndicator(progress = { p.fraction }, modifier = Modifier.fillMaxWidth())
                else LinearWavyProgressIndicator(Modifier.fillMaxWidth())
            }
        }
    }
}
