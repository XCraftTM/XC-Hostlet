package dev.xcrafttm.hostlet.servers

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dagger.hilt.android.AndroidEntryPoint
import dev.xcrafttm.hostlet.MainActivity
import dev.xcrafttm.hostlet.R
import dev.xcrafttm.hostlet.data.InstallState
import dev.xcrafttm.hostlet.data.ServerDao
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Quick Settings tile: shows whether a server runs and who is online. A tap starts the server
 * used last; while servers run it opens the app instead, so nothing is stopped by accident.
 */
@AndroidEntryPoint
class HostletTile : TileService() {
    @Inject lateinit var manager: ServerManager
    @Inject lateinit var dao: ServerDao
    @Inject lateinit var automation: Automation

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var listening: Job? = null

    override fun onStartListening() {
        listening?.cancel()
        listening = scope.launch {
            combine(manager.active, automation.players) { active, players -> active to players }.collect { (active, players) ->
                val tile = qsTile ?: return@collect
                val names = active.mapNotNull { dao.get(it)?.name }
                tile.state = if (active.isEmpty()) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
                tile.label = names.firstOrNull() ?: lastServer()?.name ?: getString(R.string.app_name)
                if (Build.VERSION.SDK_INT >= 29) {
                    val online = active.sumOf { players[it]?.size ?: 0 }
                    tile.subtitle = if (active.isEmpty()) getString(R.string.tile_off) else resources.getQuantityString(R.plurals.tile_players, online, online)
                }
                tile.updateTile()
            }
        }
    }

    override fun onStopListening() {
        listening?.cancel()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun lastServer() = dao.all().filter { it.installState == InstallState.Ready }.let { ready ->
        val last = getSharedPreferences("ui", Context.MODE_PRIVATE).getLong(LAST_SERVER, -1)
        ready.firstOrNull { it.id == last } ?: ready.firstOrNull()
    }

    override fun onClick() {
        if (manager.active.value.isEmpty()) {
            scope.launch { lastServer()?.let { manager.requestStart(it.id) } ?: openApp() }
        } else openApp()
    }

    @Suppress("DEPRECATION")
    private fun openApp() {
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        } else startActivityAndCollapse(intent)
    }

    companion object {
        const val LAST_SERVER = "last-server"
    }
}
