package dev.xcrafttm.hostlet.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.xcrafttm.hostlet.R
import dev.xcrafttm.hostlet.data.ServerDao
import dev.xcrafttm.hostlet.runtime.JavaRuntimes
import dev.xcrafttm.hostlet.runtime.PackagedRuntimes
import dev.xcrafttm.hostlet.servers.Apps
import dev.xcrafttm.hostlet.servers.Pumpkin
import dev.xcrafttm.hostlet.ui.common.Grouped
import dev.xcrafttm.hostlet.ui.common.IconBadge
import dev.xcrafttm.hostlet.ui.common.SoftwareIcon
import dev.xcrafttm.hostlet.ui.common.Tone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** One runtime the app can install: Java by its version, Node.js and Python by their package. */
data class RuntimeRow(
    val key: String, val title: String,
    /** What it is for, e.g. "Minecraft 1.20.5 to 1.21". */
    val note: String,
    val installed: Boolean, val version: String, val bytes: Long,
    /** Names of the servers that need it; it can only be removed when there are none. */
    val usedBy: List<String>,
    /** Being installed or removed right now; a download shows how far it is (0..1) when known. */
    val busy: Boolean = false, val progress: Float? = null,
    /** App runtime kind ([Apps.NODE], [Apps.PYTHON]) or null for Java. */
    val kind: String? = null,
)

data class RuntimesUi(val java: List<RuntimeRow> = emptyList(), val apps: List<RuntimeRow> = emptyList(), val error: String? = null)

@HiltViewModel
class RuntimesViewModel @Inject constructor(
    private val java: JavaRuntimes,
    private val packaged: PackagedRuntimes,
    private val dao: ServerDao,
) : ViewModel() {
    private val _ui = MutableStateFlow(RuntimesUi())
    val ui: StateFlow<RuntimesUi> = _ui

    init { refresh() }

    private fun javaKey(major: Int) = "java-$major"

    fun refresh() = viewModelScope.launch {
        val servers = dao.all()
        val state = withContext(Dispatchers.IO) {
            val javaServers = servers.filter { !Apps.isApp(it.software) && !Pumpkin.isPumpkin(it.software) }
            val javaRows = java.available.map { major ->
                val runtime = java.installed(major)
                RuntimeRow(
                    javaKey(major), "Java $major", JAVA_FOR[major].orEmpty(), runtime != null, "", java.size(major),
                    javaServers.filter { java.majorFor(it.requiredJava) == major }.map { it.name },
                )
            }
            val appRows = listOf(Apps.NODE, Apps.PYTHON).flatMap { kind -> Apps.channels(kind).map { kind to it } }.map { (kind, channel) ->
                val runtime = packaged.installed(channel.pkg)
                RuntimeRow(
                    channel.pkg, "${Apps.name(kind)} ${channel.label}".trim(), "", runtime != null,
                    runtime?.version?.substringAfter(':')?.substringBefore('-').orEmpty(), packaged.size(channel.pkg),
                    servers.filter { Apps.isApp(it.software) && it.software.uppercase() == kind && Apps.runtimePackage(it) == channel.pkg }.map { it.name },
                    kind = kind,
                )
            }
            javaRows to appRows
        }
        _ui.update { it.copy(java = state.first, apps = state.second) }
    }

    private fun mark(key: String, busy: Boolean, progress: Float? = null) = _ui.update { ui ->
        fun List<RuntimeRow>.set() = map { if (it.key == key) it.copy(busy = busy, progress = progress) else it }
        ui.copy(java = ui.java.set(), apps = ui.apps.set())
    }

    fun install(row: RuntimeRow) = viewModelScope.launch {
        mark(row.key, true)
        val result = runCatching {
            val progress = dev.xcrafttm.hostlet.runtime.DownloadProgress { done, total -> mark(row.key, true, if (total > 0) done.toFloat() / total else null) }
            if (row.key.startsWith("java-")) java.ensure(row.key.removePrefix("java-").toInt(), progress)
            else {
                val kind = listOf(Apps.NODE, Apps.PYTHON).first { k -> Apps.channels(k).any { it.pkg == row.key } }
                packaged.ensure(row.key, Apps.extras(kind), needs = Apps.needs(kind), progress = progress)
            }
        }
        _ui.update { it.copy(error = result.exceptionOrNull()?.let { e -> e.message ?: "$e" }) }
        refresh()
    }

    /** Removes a runtime no server needs. */
    fun remove(row: RuntimeRow) = viewModelScope.launch {
        if (row.usedBy.isNotEmpty()) return@launch
        mark(row.key, true)
        runCatching { if (row.key.startsWith("java-")) java.remove(row.key.removePrefix("java-").toInt()) else packaged.remove(row.key) }
        refresh()
    }

    fun clearError() = _ui.update { it.copy(error = null) }

    companion object {
        /** Which Minecraft versions ask for which Java. */
        private val JAVA_FOR = mapOf(8 to "Minecraft ≤ 1.16.5", 17 to "Minecraft 1.17 – 1.20.4", 21 to "Minecraft 1.20.5 – 1.21", 25 to "Minecraft 26+")
    }
}

private fun formatBytes(bytes: Long): String = if (bytes >= 1024 * 1024 * 1024) "%.1f GB".format(bytes / 1073741824.0) else "${bytes / (1024 * 1024)} MB"

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Rows(title: String, rows: List<RuntimeRow>, vm: RuntimesViewModel) {
    Grouped(title = title) {
        rows.forEach { row ->
            row {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (row.kind != null) SoftwareIcon(row.kind, null, 40.dp)
                    else IconBadge(Icons.Rounded.Code, active = row.installed, tone = Tone.Primary)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(listOf(row.title, row.version).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.titleSmall)
                        val state = when {
                            row.busy && row.progress != null -> stringResource(R.string.runtime_loading, (row.progress * 100).toInt())
                            row.busy -> stringResource(R.string.working)
                            row.installed -> stringResource(R.string.runtime_installed, formatBytes(row.bytes))
                            else -> stringResource(R.string.runtime_missing)
                        }
                        Text(
                            listOf(row.note, state).filter { it.isNotBlank() }.joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (row.installed && !row.busy) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (row.usedBy.isNotEmpty()) Text(stringResource(R.string.runtime_used_by, row.usedBy.joinToString(", ")), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    when {
                        row.busy -> LoadingIndicator(Modifier.padding(8.dp).size(32.dp))
                        !row.installed -> FilledTonalIconButton(onClick = { vm.install(row) }) { Icon(Icons.Rounded.Download, stringResource(R.string.runtime_install)) }
                        // Only what no server needs can go.
                        else -> IconButton(enabled = row.usedBy.isEmpty(), onClick = { vm.remove(row) }) {
                            Icon(Icons.Rounded.Delete, stringResource(R.string.runtime_remove), tint = if (row.usedBy.isEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }
        }
    }
}

/** The runtimes on this phone: what is installed, who needs it, installing ahead and removing. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RuntimesScreen(onClose: () -> Unit, vm: RuntimesViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.runtimes_title)) },
                    navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
                )
            },
        ) { pad ->
            Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Text(stringResource(R.string.runtimes_intro), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ui.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                Rows("Java", ui.java, vm)
                Rows(stringResource(R.string.start_apps), ui.apps, vm)
            }
        }
    }
}
