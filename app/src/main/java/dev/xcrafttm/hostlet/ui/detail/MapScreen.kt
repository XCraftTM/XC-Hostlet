package dev.xcrafttm.hostlet.ui.detail

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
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
private fun MapView(port: Int, modifier: Modifier) {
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
                webViewClient = WebViewClient()
                webChromeClient = object : WebChromeClient() {
                    override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                        if (m.messageLevel() == ConsoleMessage.MessageLevel.ERROR) android.util.Log.w("HostletMap", "${m.message()} (${m.sourceId()}:${m.lineNumber()})")
                        return true
                    }
                }
                loadUrl("http://127.0.0.1:$port/")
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
    val hint = when {
        proxy || !vm.mapSupported -> R.string.map_unsupported
        !on -> R.string.map_off
        ui.changed -> R.string.map_restart
        !running -> R.string.pregen_start_first
        else -> null
    }
    if (hint != null) {
        Text(stringResource(hint), modifier = Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    // One box in both modes: the page stays loaded when the screen turns or goes full screen.
    Box(Modifier.fillMaxSize()) {
        MapView(vm.mapPort, Modifier.fillMaxSize())
        // Turned sideways the map is full screen anyway; turning back leaves it.
        if (!landscape) FilledTonalIconButton(onClick = onFull, modifier = Modifier.align(Alignment.BottomStart).padding(12.dp)) {
            Icon(if (full) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen, stringResource(if (full) R.string.map_full_exit else R.string.map_full))
        }
    }
}
