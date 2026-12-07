package dev.xcrafttm.hostlet

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dagger.hilt.android.AndroidEntryPoint
import dev.xcrafttm.hostlet.servers.ServerManager
import dev.xcrafttm.hostlet.ui.theme.HostletTheme
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var manager: ServerManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handle(intent)
        setContent { HostletTheme { HostletNavHost() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** App shortcuts ("Start <server>") arrive here. */
    private fun handle(intent: Intent?) {
        if (intent?.action != ACTION_START) return
        val id = intent.getLongExtra(EXTRA_SERVER, -1)
        if (id >= 0) manager.requestStart(id)
        intent.action = null
    }

    companion object {
        const val ACTION_START = "dev.xcrafttm.hostlet.START"
        const val EXTRA_SERVER = "server"
    }
}
