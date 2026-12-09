package dev.xcrafttm.hostlet.ui.detail

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import coil3.compose.AsyncImage
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.xcrafttm.hostlet.R
import dev.xcrafttm.hostlet.ServerRoute
import dev.xcrafttm.hostlet.content.MarketPlugin
import dev.xcrafttm.hostlet.content.PumpkinMarket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

data class PumpkinContentUi(
    val query: String = "",
    val plugins: List<MarketPlugin> = emptyList(),
    /** File names in the server's `plugins` folder. */
    val installed: Set<String> = emptySet(),
    val loading: Boolean = true,
    val busy: Set<Long> = emptySet(),
    val message: String? = null,
    /** Something was installed or removed: it takes a restart. */
    val changed: Boolean = false,
)

@HiltViewModel
class PumpkinContentViewModel @Inject constructor(
    savedState: SavedStateHandle,
    @ApplicationContext context: Context,
    private val market: PumpkinMarket,
    private val manager: dev.xcrafttm.hostlet.servers.ServerManager,
) : ViewModel() {
    private val id = savedState.toRoute<ServerRoute>().id
    private val folder = File(context.filesDir, "servers/$id/plugins")
    private val config = File(context.filesDir, "servers/$id/pumpkin.toml")
    val console = manager.process(id).console

    /** Grants a plugin what it asks for and restarts the server so it loads. */
    fun allow(request: dev.xcrafttm.hostlet.servers.Pumpkin.PermissionRequest) = viewModelScope.launch {
        withContext(Dispatchers.IO) { dev.xcrafttm.hostlet.servers.Pumpkin.allow(config, request.plugin, request.permissions.map { it.first }) }
        if (manager.isRunning(id)) manager.requestRestart(id)
    }
    private val _ui = MutableStateFlow(PumpkinContentUi())
    val ui: StateFlow<PumpkinContentUi> = _ui
    private var searching: Job? = null

    init { search("") }

    private suspend fun installed() = withContext(Dispatchers.IO) {
        folder.listFiles { f -> f.isFile && f.name.endsWith(".wasm") }.orEmpty().map { it.name }.toSet()
    }

    fun search(query: String) {
        _ui.update { it.copy(query = query) }
        searching?.cancel()
        searching = viewModelScope.launch {
            delay(300)
            _ui.update { it.copy(loading = true, message = null) }
            val result = runCatching { market.search(query) }
            _ui.update { it.copy(loading = false, plugins = result.getOrDefault(it.plugins).sortedByDescending { p -> p.downloads }, installed = installed(), message = result.exceptionOrNull()?.let { e -> e.message ?: "$e" }) }
        }
    }

    fun install(plugin: MarketPlugin) = viewModelScope.launch {
        _ui.update { it.copy(busy = it.busy + plugin.id, message = null) }
        runCatching { market.download(plugin, folder) }
            .onSuccess { _ui.update { it.copy(changed = true) } }
            .onFailure { e -> _ui.update { it.copy(message = e.message ?: "$e") } }
        _ui.update { it.copy(busy = it.busy - plugin.id, installed = installed()) }
    }

    fun remove(fileName: String) = viewModelScope.launch {
        withContext(Dispatchers.IO) { File(folder, File(fileName).name).delete() }
        _ui.update { it.copy(installed = installed(), changed = true) }
    }
}

/** The content tab of a Pumpkin server: plugins from market.pumpkinmc.org. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PumpkinContentTab(running: Boolean, vm: PumpkinContentViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = ui.query, onValueChange = vm::search, singleLine = true,
            placeholder = { Text(stringResource(R.string.market_search)) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        )
        if (ui.loading) LinearWavyProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp))
        if (ui.changed) Text(stringResource(if (running) R.string.market_restart else R.string.market_next_start), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary, modifier = Modifier.padding(horizontal = 16.dp))
        ui.message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp)) }
        val console by vm.console.collectAsStateWithLifecycle()
        val requests = androidx.compose.runtime.remember(console) { dev.xcrafttm.hostlet.servers.Pumpkin.permissionRequests(console) }
        requests.forEach { r ->
            dev.xcrafttm.hostlet.ui.common.HCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.market_permissions, r.plugin), style = MaterialTheme.typography.titleSmall)
                    r.permissions.forEach { (name, what) -> Text("• $name" + if (what.isNotBlank()) ": $what" else "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    androidx.compose.material3.Button(onClick = { vm.allow(r) }) { Text(stringResource(R.string.market_allow)) }
                }
            }
        }
        // Files that are in the folder but not (or no longer) in the list can still be removed.
        val known = ui.plugins.map { it.fileName }.toSet()
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items((ui.installed - known).sorted(), key = { "file-$it" }) { file ->
                dev.xcrafttm.hostlet.ui.common.HCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(file, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        IconButton(onClick = { vm.remove(file) }) { Icon(Icons.Rounded.Delete, stringResource(R.string.delete)) }
                    }
                }
            }
            items(ui.plugins, key = { it.id }) { p ->
                val installed = p.fileName in ui.installed
                dev.xcrafttm.hostlet.ui.common.HCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        AsyncImage(model = p.icon, contentDescription = null, modifier = Modifier.size(44.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOf(p.category, p.developer, p.version).filter { it.isNotBlank() }.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            if (installed) Text(stringResource(R.string.market_installed), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            else if (p.type != "free") Text(stringResource(R.string.market_paid), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        when {
                            p.id in ui.busy -> androidx.compose.material3.LoadingIndicator()
                            installed -> IconButton(onClick = { vm.remove(p.fileName) }) { Icon(Icons.Rounded.Delete, stringResource(R.string.delete)) }
                            p.type == "free" -> FilledTonalIconButton(onClick = { vm.install(p) }) { Icon(Icons.Rounded.Download, stringResource(R.string.market_install)) }
                        }
                    }
                }
            }
        }
    }
}
