package dev.xcrafttm.hostlet.ui.detail

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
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

/** The world map tab: a switch that sets BlueMap up, and the map itself while the server runs. */
@Composable
internal fun MapTab(proxy: Boolean, running: Boolean, vm: WorldsViewModel = hiltViewModel()) {
    val on by vm.map.collectAsStateWithLifecycle()
    val ui by vm.ui.collectAsStateWithLifecycle()
    if (proxy || !vm.mapSupported) {
        Text(stringResource(R.string.map_unsupported), modifier = Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = { vm.setMap(it) }).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.map_title), style = MaterialTheme.typography.titleSmall)
                // The long explanation is only needed until the map is on.
                Text(
                    stringResource(when { !on -> R.string.map_help; ui.changed -> R.string.map_restart; !running -> R.string.pregen_start_first; else -> R.string.map_live }),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = on, onCheckedChange = null)
        }
        if (on && running && !ui.changed) MapView(vm.mapPort, Modifier.fillMaxSize())
    }
}
