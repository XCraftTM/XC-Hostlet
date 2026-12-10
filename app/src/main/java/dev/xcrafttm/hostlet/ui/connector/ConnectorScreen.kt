package dev.xcrafttm.hostlet.ui.connector

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.xcrafttm.hostlet.R
import dev.xcrafttm.hostlet.data.ServerDao
import dev.xcrafttm.hostlet.data.ServerEntity
import dev.xcrafttm.hostlet.servers.Connector
import dev.xcrafttm.hostlet.servers.ServerManager
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.roundToInt

@HiltViewModel
class ConnectorViewModel @Inject constructor(dao: ServerDao, private val manager: ServerManager) : ViewModel() {
    val servers = dao.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    fun link(serverId: Long, proxyId: Long?) = viewModelScope.launch { manager.setProxy(serverId, proxyId) }
}

/**
 * Visual server connector: proxies on top, servers below. Drag a server onto a proxy to put it
 * behind that proxy; the line shows the connection, the × removes it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectorScreen(onBack: () -> Unit, vm: ConnectorViewModel = hiltViewModel()) {
    val servers by vm.servers.collectAsStateWithLifecycle()
    val proxies = servers.filter(Connector::isProxy)
    val backends = servers.filterNot { it.proxy }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.connector_title)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            Text(
                stringResource(if (proxies.isEmpty()) R.string.connector_no_proxy else R.string.connector_help),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            Board(proxies, backends, vm::link)
        }
    }
}

@Composable
private fun Board(proxies: List<ServerEntity>, backends: List<ServerEntity>, link: (Long, Long?) -> Unit) {
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        val boardW = maxWidth
        val nodeW = 156.dp
        val nodeH = 76.dp
        val gapY = 28.dp
        val columns = (boardW / (nodeW + 12.dp)).toInt().coerceAtLeast(1)
        val colW = boardW / columns
        fun slot(index: Int, top: androidx.compose.ui.unit.Dp): Pair<androidx.compose.ui.unit.Dp, androidx.compose.ui.unit.Dp> =
            (colW * (index % columns) + (colW - nodeW) / 2) to (top + (nodeH + gapY) * (index / columns))
        val proxyRows = (proxies.size + columns - 1) / columns
        val backendTop = 16.dp + (nodeH + gapY) * proxyRows + 56.dp
        val backendRows = (backends.size + columns - 1) / columns
        val height = backendTop + (nodeH + gapY) * backendRows + 24.dp

        val proxyPos = proxies.mapIndexed { i, p -> p.id to slot(i, 16.dp) }.toMap()
        val backendPos = backends.mapIndexed { i, b -> b.id to slot(i, backendTop) }.toMap()
        fun rect(pos: Pair<androidx.compose.ui.unit.Dp, androidx.compose.ui.unit.Dp>) = with(density) {
            Rect(pos.first.toPx(), pos.second.toPx(), (pos.first + nodeW).toPx(), (pos.second + nodeH).toPx())
        }

        var dragFrom by remember { mutableStateOf<Long?>(null) }
        var dragAt by remember { mutableStateOf(Offset.Zero) }
        val draggedBackend = dragFrom?.let { id -> backends.firstOrNull { it.id == id } }
        val target = draggedBackend?.let { b ->
            proxyPos.entries.firstOrNull { (pid, pos) ->
                val p = proxies.firstOrNull { it.id == pid } ?: return@firstOrNull false
                Connector.isCompatible(p, b) && rect(pos).inflate(24f).contains(dragAt)
            }?.key
        }

        val lineColor = MaterialTheme.colorScheme.primary
        val dragColor = MaterialTheme.colorScheme.tertiary
        Box(Modifier.size(boardW, height)) {
            Canvas(Modifier.size(boardW, height)) {
                fun curve(from: Offset, to: Offset) = Path().apply {
                    moveTo(from.x, from.y)
                    val midY = (from.y + to.y) / 2
                    cubicTo(from.x, midY, to.x, midY, to.x, to.y)
                }
                backends.forEach { b ->
                    val p = b.proxyId?.let { proxyPos[it] } ?: return@forEach
                    val from = rect(backendPos.getValue(b.id)).topCenter
                    drawPath(curve(from, rect(p).bottomCenter), lineColor, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round))
                }
                dragFrom?.let { id ->
                    val from = rect(backendPos.getValue(id)).topCenter
                    drawPath(curve(from, dragAt), dragColor, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 14f))))
                }
            }
            proxies.forEach { p ->
                val pos = proxyPos.getValue(p.id)
                Node(p.name, stringResource(R.string.role_proxy) + " · ${p.port}", highlighted = target == p.id, proxy = true, modifier = Modifier.offset(pos.first, pos.second).size(nodeW, nodeH))
            }
            backends.forEach { b ->
                val pos = backendPos.getValue(b.id)
                val supported = Connector.isBackend(b) && (proxies.isEmpty() || proxies.any { Connector.isCompatible(it, b) })
                val start = rect(pos)
                Node(
                    b.name,
                    if (!supported) stringResource(R.string.connector_unsupported) else "${b.software.lowercase().replaceFirstChar { it.uppercase() }} · ${b.port}",
                    highlighted = dragFrom == b.id, proxy = false, enabled = supported,
                    onUnlink = if (b.proxyId != null) ({ link(b.id, null) }) else null,
                    modifier = Modifier.offset { IntOffset(with(density) { pos.first.toPx() }.roundToInt(), with(density) { pos.second.toPx() }.roundToInt()) }
                        .size(nodeW, nodeH)
                        .then(
                            if (!supported || proxies.isEmpty()) Modifier else Modifier.pointerInput(b.id, proxies.size) {
                                detectDragGestures(
                                    onDragStart = { o -> dragFrom = b.id; dragAt = Offset(start.left + o.x, start.top + o.y) },
                                    onDrag = { change, amount -> change.consume(); dragAt += amount },
                                    onDragEnd = {
                                        proxyPos.entries.firstOrNull { (pid, pPos) ->
                                            val p = proxies.firstOrNull { it.id == pid } ?: return@firstOrNull false
                                            Connector.isCompatible(p, b) && rect(pPos).inflate(24f).contains(dragAt)
                                        }?.let { link(b.id, it.key) }
                                        dragFrom = null
                                    },
                                    onDragCancel = { dragFrom = null },
                                )
                            },
                        ),
                )
            }
        }
    }
}

@Composable
private fun Node(
    title: String, subtitle: String, highlighted: Boolean, proxy: Boolean, modifier: Modifier,
    enabled: Boolean = true, onUnlink: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val container = when {
        !enabled -> scheme.surfaceContainerHighest
        proxy -> scheme.primaryContainer
        else -> scheme.secondaryContainer
    }
    Row(
        modifier.background(container, MaterialTheme.shapes.large)
            .border(if (highlighted) 3.dp else 0.dp, if (highlighted) scheme.tertiary else container, MaterialTheme.shapes.large)
            .padding(start = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!proxy && enabled) Icon(Icons.Rounded.DragIndicator, null, tint = scheme.onSecondaryContainer)
        Spacer(Modifier.width(4.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis, color = scheme.onSurfaceVariant)
        }
        onUnlink?.let { IconButton(onClick = it) { Icon(Icons.Rounded.Close, stringResource(R.string.connector_unlink)) } }
    }
}
