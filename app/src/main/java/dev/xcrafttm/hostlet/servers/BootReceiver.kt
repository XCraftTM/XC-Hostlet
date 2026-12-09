package dev.xcrafttm.hostlet.servers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import dev.xcrafttm.hostlet.data.InstallState
import dev.xcrafttm.hostlet.data.ServerDao
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Starts the servers marked "start when the phone starts" once Android has booted. */
@AndroidEntryPoint
class BootReceiver : BroadcastReceiver() {
    @Inject lateinit var manager: ServerManager
    @Inject lateinit var dao: ServerDao

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                // Servers behind a proxy are started by their proxy.
                dao.all().filter { it.startOnBoot && it.installState == InstallState.Ready }.forEach { manager.requestStart(it.id) }
            } finally {
                pending.finish()
            }
        }
    }
}
