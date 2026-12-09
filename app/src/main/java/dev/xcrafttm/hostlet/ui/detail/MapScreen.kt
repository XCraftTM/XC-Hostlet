package dev.xcrafttm.hostlet.ui.detail

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.remember
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.xcrafttm.hostlet.R

/** BlueMap's web page, served by the server on this phone. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun MapView(port: Int, view: String, onView: (String) -> Unit, modifier: Modifier) {
    // The page keeps its view (world, position, zoom) in the address after "#".
    val address = "http://127.0.0.1:$port/" + if (view.isNotBlank()) "#$view" else ""
    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                // Without a fixed size the page is laid out in "wrap content" mode, where its
                // height: 100% map collapses to nothing and stays white.
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                // The page is the map viewer of the user's own server; it needs scripts and WebGL.
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                // A page that could not be reached (the server's map is not up yet) is tried again.
                webViewClient = object : WebViewClient() {
                    override fun onReceivedError(view: WebView, request: android.webkit.WebResourceRequest, error: android.webkit.WebResourceError) {
                        if (request.isForMainFrame) view.postDelayed({ view.loadUrl(address) }, 2000)
                    }

                    // The page rewrites its address whenever the view moves: that is what is remembered.
                    override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
                        url.substringAfter('#', "").takeIf { it.isNotBlank() }?.let(onView)
                    }
                }
                webChromeClient = object : WebChromeClient() {
                    override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                        if (m.messageLevel() == ConsoleMessage.MessageLevel.ERROR) android.util.Log.w("HostletMap", "${m.message()} (${m.sourceId()}:${m.lineNumber()})")
                        return true
                    }
                }
                loadUrl(address)
            }
        },
        onRelease = { it.destroy() },
    )
}

/** The world map tab: the map itself while the server runs. It is switched on under Features. */
@Composable
internal fun MapTab(proxy: Boolean, running: Boolean, full: Boolean, landscape: Boolean, onFull: () -> Unit, vm: WorldsViewModel = hiltViewModel()) {
    val on by vm.map.collectAsStateWithLifecycle()
    val ui by vm.ui.collectAsStateWithLifecycle()
    // Running: BlueMap's own live page. Stopped: what it rendered so far, served by the app.
    // BlueMap opens its own page some seconds after the server counts as started. Until it
    // answers, the map as last rendered stays on screen instead of an empty page.
    val up by androidx.compose.runtime.produceState(false, running, ui.changed, vm.mapPort) {
        value = false
        if (running && !ui.changed) {
            while (!kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching { java.net.Socket().use { it.connect(java.net.InetSocketAddress("127.0.0.1", vm.mapPort), 500) } }.isSuccess
                }) kotlinx.coroutines.delay(1000)
            value = true
        }
    }
    val live = running && !ui.changed && up
    val port = if (live) vm.mapPort else remember(running) { vm.offlineMapPort() }
    val hint = when {
        proxy || !vm.mapSupported -> R.string.map_unsupported
        !on -> R.string.map_off
        port == null -> if (ui.changed && running) R.string.map_restart else if (running) R.string.map_starting else R.string.map_first_start
        else -> null
    }
    if (hint != null || port == null) {
        Text(stringResource(hint ?: R.string.map_first_start), modifier = Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    // One box in both modes: the page stays loaded when the screen turns or goes full screen.
    Box(Modifier.fillMaxSize()) {
        // The view is read once per page: the page itself moves on from there.
        androidx.compose.runtime.key(port) { MapView(port, remember(port) { vm.mapView }, { vm.mapView = it }, Modifier.fillMaxSize()) }
        if (!live) Text(
            stringResource(if (running && !ui.changed) R.string.map_starting else R.string.map_offline), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f), MaterialTheme.shapes.small).padding(horizontal = 10.dp, vertical = 4.dp),
        )
        // Turned sideways the map is full screen anyway; turning back leaves it.
        if (!landscape) FilledTonalIconButton(onClick = onFull, modifier = Modifier.align(Alignment.BottomStart).padding(12.dp)) {
            Icon(if (full) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen, stringResource(if (full) R.string.map_full_exit else R.string.map_full))
        }
    }
}
