package dev.xcrafttm.hostlet.servers

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.AndroidEntryPoint
import dev.xcrafttm.hostlet.MainActivity
import dev.xcrafttm.hostlet.R
import dev.xcrafttm.hostlet.data.ServerDao
import dev.xcrafttm.hostlet.server.ServerState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Keeps the app process – and with it the server processes – alive while servers run: a
 * foreground service (type specialUse) with a notification, a partial wake lock (CPU keeps
 * running with the screen off) and a Wi-Fi lock (no Wi-Fi power saving, players don't lag).
 * Also announces running servers in the LAN. Stops itself when no server runs any more.
 */
@AndroidEntryPoint
class ServerService : Service() {
    @Inject lateinit var manager: ServerManager
    @Inject lateinit var dao: ServerDao
    @Inject lateinit var automation: Automation

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private val announcer = LanAnnouncer()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel(this)
        automation.start()
        startInForeground(emptyList())
        wakeLock = (getSystemService(POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "XCHostlet:servers").apply { setReferenceCounted(false); acquire() }
        val wifi = applicationContext.getSystemService(WIFI_SERVICE) as WifiManager
        @Suppress("DEPRECATION")
        val mode = if (Build.VERSION.SDK_INT >= 29) WifiManager.WIFI_MODE_FULL_LOW_LATENCY else WifiManager.WIFI_MODE_FULL_HIGH_PERF
        wifiLock = wifi.createWifiLock(mode, "XCHostlet:servers").apply { setReferenceCounted(false); acquire() }

        scope.launch {
            manager.active.collect { ids ->
                if (ids.isEmpty()) {
                    manager.noteRunning(emptyList())
                    stopSelf()
                } else {
                    val names = ids.mapNotNull { dao.get(it)?.name }
                    manager.noteRunning(names)
                    startInForeground(names)
                }
            }
        }
        scope.launch {
            while (isActive) {
                val active = manager.active.value.mapNotNull { dao.get(it) }
                val running = active.filter { manager.process(it.id).state.value == ServerState.Running }.map { it.name to it.port }
                runCatching { announcer.announce(running) }
                manager.gateway.sync(active.mapNotNull { s -> s.gatewayName?.let { it to dev.xcrafttm.hostlet.tunnel.TunnelSpec(s.port, manager.addons.forwards(s)) } }.toMap())
                delay(1_500)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_ALL) manager.requestStopAll()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        kotlinx.coroutines.runBlocking { manager.gateway.sync(emptyMap()) }
        scope.cancel()
        announcer.close()
        wakeLock?.takeIf { it.isHeld }?.release()
        wifiLock?.takeIf { it.isHeld }?.release()
        super.onDestroy()
    }

    private fun startInForeground(names: List<String>) {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stopAll = PendingIntent.getService(
            this, 1, Intent(this, ServerService::class.java).setAction(ACTION_STOP_ALL),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(resources.getQuantityString(R.plurals.servers_running, names.size.coerceAtLeast(1), names.size.coerceAtLeast(1)))
            .setContentText(names.joinToString())
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, getString(R.string.stop_all), stopAll)
            .build()
        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, notification,
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
        )
    }

    companion object {
        private const val CHANNEL = "servers"
        private const val NOTIFICATION_ID = 1
        private const val ACTION_STOP_ALL = "dev.xcrafttm.hostlet.STOP_ALL"

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, ServerService::class.java))
        }

        private fun createChannel(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, context.getString(R.string.channel_servers), NotificationManager.IMPORTANCE_LOW),
            )
        }
    }
}
