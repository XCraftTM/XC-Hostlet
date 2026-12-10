package dev.xcrafttm.hostlet.servers

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.xcrafttm.hostlet.MainActivity
import dev.xcrafttm.hostlet.R
import dev.xcrafttm.hostlet.data.ScheduleAction
import dev.xcrafttm.hostlet.data.ScheduleDao
import dev.xcrafttm.hostlet.data.ScheduleEntity
import dev.xcrafttm.hostlet.data.ServerDao
import dev.xcrafttm.hostlet.di.AppScope
import dev.xcrafttm.hostlet.server.ServerState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** Pure schedule timing & countdown helpers (unit-testable without Android). */
object ScheduleMatcher {
    /** Maps [Calendar.DAY_OF_WEEK] (Sun=1, Mon=2 .. Sat=7) to our bitmask index (Mon=0 .. Sun=6). */
    fun dayBit(calendarDayOfWeek: Int): Int = when (calendarDayOfWeek) {
        Calendar.MONDAY -> 0
        Calendar.TUESDAY -> 1
        Calendar.WEDNESDAY -> 2
        Calendar.THURSDAY -> 3
        Calendar.FRIDAY -> 4
        Calendar.SATURDAY -> 5
        Calendar.SUNDAY -> 6
        else -> 0
    }

    fun matchesDay(daysMask: Int, calendarDayOfWeek: Int): Boolean {
        val effective = if (daysMask <= 0) ScheduleEntity.ALL_DAYS else daysMask
        return (effective and (1 shl dayBit(calendarDayOfWeek))) != 0
    }

    /** Returns `(announceSeconds, waitMs)` steps for a Restart/Stop countdown of [warnSeconds]. */
    fun countdownSteps(warnSeconds: Int): List<Pair<Int, Long>> = when {
        warnSeconds <= 0 -> emptyList()
        warnSeconds <= 15 -> listOf(warnSeconds to warnSeconds * 1_000L)
        warnSeconds <= 30 -> listOf(30 to 20_000L, 10 to 10_000L)
        warnSeconds <= 60 -> listOf(60 to 30_000L, 30 to 20_000L, 10 to 10_000L)
        else -> listOf(warnSeconds to (warnSeconds - 60) * 1_000L, 60 to 30_000L, 30 to 20_000L, 10 to 10_000L)
    }
}

/** One reading of a running server. */
data class Sample(
    val time: Long, val cpuPercent: Float, val memoryMb: Int, val players: Int,
    /** Bytes per second down and up (of the whole app: Android does not count per server). */
    val rx: Long = 0, val tx: Long = 0,
    /** Battery temperature in °C (0 = unknown) and charge in percent (-1 = unknown). */
    val temperature: Float = 0f, val battery: Int = -1,
)

/**
 * What servers do on their own while they run: scheduled tasks, sleeping when empty, and telling
 * the host who joins or knocks. It follows each active server's console for that.
 */
@Singleton
class Automation @Inject constructor(
    @ApplicationContext private val context: Context,
    @AppScope private val scope: CoroutineScope,
    private val dao: ServerDao,
    private val schedules: ScheduleDao,
    private val manager: ServerManager,
    private val backups: Backups,
    private val statDao: dev.xcrafttm.hostlet.data.StatDao,
) {
    private val _players = MutableStateFlow<Map<Long, Set<String>>>(emptyMap())
    /** Who is online, per running server. */
    val players: StateFlow<Map<Long, Set<String>>> = _players

    private val _history = MutableStateFlow<Map<Long, List<Sample>>>(emptyMap())
    /** CPU, memory and players of each running server over the last two hours. */
    val history: StateFlow<Map<Long, List<Sample>>> = _history
    private val stats = ConcurrentHashMap<Long, dev.xcrafttm.hostlet.server.ProcessStats>()

    private val pending = ConcurrentHashMap<Long, MutableList<Sample>>()
    private var trafficAt = 0L
    private var trafficRx = 0L
    private var trafficTx = 0L
    private var compactedAt = 0L

    /** Adds [sample] to the server's current minute and stores the minute before it. */
    private suspend fun collect(id: Long, sample: Sample) {
        val list = pending.getOrPut(id) { mutableListOf() }
        val first = list.firstOrNull()
        if (first != null && first.time / 60_000 != sample.time / 60_000) {
            val seconds = 15
            statDao.insert(
                dev.xcrafttm.hostlet.data.StatEntity(
                    serverId = id, time = first.time / 60_000 * 60_000, spanSeconds = 60,
                    cpu = list.map { it.cpuPercent }.average().toFloat(), cpuPeak = list.maxOf { it.cpuPercent },
                    memoryMb = list.map { it.memoryMb }.average().toInt(), memoryPeakMb = list.maxOf { it.memoryMb },
                    rxBytes = list.sumOf { it.rx } * seconds, txBytes = list.sumOf { it.tx } * seconds, players = list.maxOf { it.players },
                    temperature = list.maxOf { it.temperature }, battery = list.last().battery,
                ),
            )
            list.clear()
        }
        list += sample
    }

    /**
     * Keeps the history small: minutes older than two days become quarters of an hour, and what
     * is older than a year goes. Minutes an older version kept in files are taken over once.
     */
    private suspend fun compact(now: Long) {
        if (now - compactedAt < HOUR_MS) return
        compactedAt = now
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            java.io.File(context.filesDir, "history").takeIf { it.isDirectory }?.let { dir ->
                dir.listFiles().orEmpty().forEach { file ->
                    val id = file.name.removeSuffix(".csv").toLongOrNull() ?: return@forEach
                    val rows = file.readLines().mapNotNull { line ->
                        runCatching {
                            val p = line.split(',')
                            dev.xcrafttm.hostlet.data.StatEntity(serverId = id, time = p[0].toLong(), spanSeconds = 60, cpu = p[1].toFloat(), cpuPeak = p[2].toFloat(), memoryMb = p[3].toInt(), memoryPeakMb = p[4].toInt(), rxBytes = p[5].toLong(), txBytes = p[6].toLong(), players = p[7].toInt())
                        }.getOrNull()
                    }
                    if (rows.isNotEmpty()) statDao.insertAll(rows)
                }
                dir.deleteRecursively()
            }
        }
        val before = (now - 2 * DAY_MS) / QUARTER_MS * QUARTER_MS
        val merged = statDao.finerThan(QUARTER_SECONDS, before).groupBy { it.serverId to it.time / QUARTER_MS }.map { (key, rows) ->
            val weight = rows.sumOf { it.spanSeconds }.coerceAtLeast(1)
            dev.xcrafttm.hostlet.data.StatEntity(
                serverId = key.first, time = key.second * QUARTER_MS, spanSeconds = weight.coerceAtMost(QUARTER_SECONDS),
                cpu = (rows.sumOf { (it.cpu * it.spanSeconds).toDouble() } / weight).toFloat(), cpuPeak = rows.maxOf { it.cpuPeak },
                memoryMb = (rows.sumOf { it.memoryMb.toLong() * it.spanSeconds } / weight).toInt(), memoryPeakMb = rows.maxOf { it.memoryPeakMb },
                rxBytes = rows.sumOf { it.rxBytes }, txBytes = rows.sumOf { it.txBytes }, players = rows.maxOf { it.players },
                temperature = rows.maxOf { it.temperature }, battery = rows.last().battery,
            )
        }
        if (merged.isNotEmpty()) { statDao.deleteFinerThan(QUARTER_SECONDS, before); statDao.insertAll(merged) }
        statDao.deleteBefore(now - 365 * DAY_MS)
    }

    private val emptySince = ConcurrentHashMap<Long, Long>()
    private val lastRun = ConcurrentHashMap<Long, Long>()
    private val lastDay = ConcurrentHashMap<Long, Int>()
    private val busy = ConcurrentHashMap.newKeySet<Long>()
    private val knocked = ConcurrentHashMap<String, Long>()
    private var started = false

    @Synchronized
    fun start() {
        if (started) return
        started = true
        scope.launch { follow() }
        scope.launch { while (isActive) { runCatching { tick() }; delay(15_000) } }
    }

    /** One console follower per active server. */
    private suspend fun follow() {
        val jobs = HashMap<Long, Job>()
        manager.active.collect { ids ->
            (jobs.keys - ids.toSet()).forEach { id -> jobs.remove(id)?.cancel(); clear(id) }
            for (id in ids) if (id !in jobs) jobs[id] = scope.launch {
                launch {
                    manager.process(id).state.collect { state ->
                        if (state == ServerState.Running) emptySince[id] = System.currentTimeMillis() else clear(id)
                    }
                }
                manager.process(id).lines.collect { line -> runCatching { onLine(id, line.replace(ANSI, "")) } }
            }
        }
    }

    private fun clear(id: Long) {
        _players.update { it - id }
        stats.remove(id)
        emptySince.remove(id)
    }

    private suspend fun onLine(id: Long, line: String) {
        JOIN.find(line)?.let { m ->
            val name = m.groupValues[1]
            _players.update { it + (id to (it[id].orEmpty() + name)) }
            emptySince.remove(id)
            val server = dao.get(id) ?: return
            if (server.notifyJoins) notify(id, name.hashCode(), server.name, context.getString(R.string.notify_joined, name), null)
            return
        }
        LEAVE.find(line)?.let { m ->
            val left = _players.value[id].orEmpty() - m.groupValues[1]
            _players.update { it + (id to left) }
            if (left.isEmpty()) emptySince[id] = System.currentTimeMillis()
            return
        }
        REJECTED.find(line)?.let { m ->
            val who = m.groupValues[1]
            val name = PROFILE_NAME.find(who)?.groupValues?.get(1) ?: who.takeIf { NAME.matches(it) } ?: return
            // One notification per knock, not one per retry.
            val now = System.currentTimeMillis()
            if (now - (knocked.put("$id/$name", now) ?: 0) < 60_000) return
            val server = dao.get(id) ?: return
            val allow = PendingIntent.getBroadcast(
                context, "$id/$name".hashCode(),
                Intent(context, AllowReceiver::class.java).putExtra(AllowReceiver.SERVER, id).putExtra(AllowReceiver.PLAYER, name),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            notify(id, knockId(id, name), server.name, context.getString(R.string.notify_knock, name), context.getString(R.string.notify_allow) to allow)
        }
    }

    private fun notify(serverId: Long, notificationId: Int, title: String, text: String, action: Pair<String, PendingIntent>?) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.channel_players), NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification).setContentTitle(title).setContentText(text)
            .setContentIntent(open).setAutoCancel(true).setGroup("server-$serverId")
        action?.let { n.addAction(0, it.first, it.second) }
        runCatching { nm.notify(notificationId, n.build()) }
    }

    // ------------------------------------------------------------------------------ the clock

    private suspend fun tick() {
        val now = System.currentTimeMillis()
        val calendar = Calendar.getInstance()
        val minute = calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE)
        val day = calendar.get(Calendar.DAY_OF_YEAR)
        runCatching { compact(now) }
        runCatching { checkStorage(now) }
        // Traffic since the last tick, as a rate. It is the app's own: all servers together.
        val uid = android.os.Process.myUid()
        val rxNow = android.net.TrafficStats.getUidRxBytes(uid)
        val txNow = android.net.TrafficStats.getUidTxBytes(uid)
        val span = ((now - trafficAt) / 1000.0).takeIf { trafficAt > 0 && it > 0 }
        val rxRate = span?.let { ((rxNow - trafficRx) / it).toLong().coerceAtLeast(0) } ?: 0
        val txRate = span?.let { ((txNow - trafficTx) / it).toLong().coerceAtLeast(0) } ?: 0
        trafficAt = now; trafficRx = rxNow; trafficTx = txNow
        // The battery's own readings: the one temperature every phone reports.
        val power = runCatching { context.registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }.getOrNull()
        val temperature = (power?.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
        val battery = power?.let { p ->
            val scale = p.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 0)
            if (scale > 0) p.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, 0) * 100 / scale else -1
        } ?: -1
        runCatching { checkHeat(temperature) }
        for (id in manager.active.value) {
            val process = manager.process(id)
            if (process.state.value != ServerState.Running || id in busy) continue
            val server = dao.get(id) ?: continue
            val empty = _players.value[id].isNullOrEmpty()
            process.pid?.let { pid -> stats.getOrPut(id) { dev.xcrafttm.hostlet.server.ProcessStats() }.sample(pid) }?.let { use ->
                val sample = Sample(now, use.cpuPercent, use.memoryMb, _players.value[id]?.size ?: 0, rxRate, txRate, temperature, battery)
                collect(id, sample)
                _history.update { it + (id to (it[id].orEmpty() + sample).takeLast(MAX_SAMPLES)) }
            }

            val dayOfWeek = calendar.get(Calendar.DAY_OF_WEEK)
            for (s in schedules.enabled(id)) {
                val due = if (s.everyMinutes > 0) {
                    now - maxOf(lastRun[s.id] ?: 0, process.startedAt) >= s.everyMinutes * 60_000L
                } else {
                    minute == s.atMinute && lastDay[s.id] != day && ScheduleMatcher.matchesDay(s.daysMask, dayOfWeek)
                }
                if (!due) continue
                lastRun[s.id] = now
                lastDay[s.id] = day
                if (s.skipEmpty && empty) continue
                run(id, s, empty, now)
            }

            val since = emptySince[id]
            if (server.sleepMinutes > 0 && !server.proxy && empty && since != null && now - since >= server.sleepMinutes * 60_000L && id !in busy) {
                manager.requestSleep(id)
            }
        }
    }

    private var heatWarned = false

    /** Warns once when the phone runs hot while servers run; again only after it has cooled down. */
    private fun checkHeat(temperature: Float) {
        if (temperature < HOT - 3) heatWarned = false
        if (temperature < HOT || heatWarned || manager.active.value.isEmpty()) return
        heatWarned = true
        problem("heat".hashCode(), context.getString(R.string.notify_heat_title), context.getString(R.string.notify_heat, temperature.toInt()))
    }

    private fun problem(id: Int, title: String, text: String) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(ServerManager.PROBLEMS, context.getString(R.string.channel_problems), NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        runCatching {
            nm.notify(
                id,
                NotificationCompat.Builder(context, ServerManager.PROBLEMS).setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle(title).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text)).setContentIntent(open).setAutoCancel(true).build(),
            )
        }
    }

    private var storageCheckedAt = 0L
    private var storageWarned = false

    /** Warns once when the phone's storage runs low while servers run (a full disk damages worlds). */
    private fun checkStorage(now: Long) {
        if (manager.active.value.isEmpty() || now - storageCheckedAt < 10 * 60_000L) return
        storageCheckedAt = now
        val free = context.filesDir.usableSpace
        if (free >= LOW_STORAGE_BYTES) { storageWarned = false; return }
        if (storageWarned) return
        storageWarned = true
        problem("storage".hashCode(), context.getString(R.string.notify_storage_title), context.getString(R.string.notify_storage, ServerSizes.format(free)))
    }

    /** Triggers a scheduled task immediately from the UI (e.g. to test it). */
    fun runNow(id: Long, task: ScheduleEntity) {
        val now = System.currentTimeMillis()
        val empty = _players.value[id].isNullOrEmpty()
        run(id, task, empty, now)
    }

    private fun run(id: Long, s: ScheduleEntity, empty: Boolean, now: Long = System.currentTimeMillis()) {
        if (s.id > 0) scope.launch { runCatching { schedules.setLastRun(s.id, now) } }
        when (s.action) {
            ScheduleAction.Save -> manager.requestSend(id, "save-all")
            ScheduleAction.Announce -> s.text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
                manager.requestSend(id, "say $line")
            }
            ScheduleAction.Command -> s.text.lineSequence().map { it.trim().removePrefix("/") }.filter { it.isNotEmpty() }.forEach { cmd ->
                manager.requestSend(id, cmd)
            }
            ScheduleAction.Backup -> exclusive(id) { backups.create(id, keep = s.keepBackups.coerceAtLeast(0)) }
            ScheduleAction.Restart -> exclusive(id) {
                if (!empty) for ((seconds, wait) in ScheduleMatcher.countdownSteps(s.warnSeconds)) {
                    manager.send(id, "say " + context.getString(R.string.restart_warning, seconds))
                    delay(wait)
                }
                if (manager.process(id).state.value == ServerState.Running) manager.restart(id)
            }
            ScheduleAction.Stop -> exclusive(id) {
                if (!empty) for ((seconds, wait) in ScheduleMatcher.countdownSteps(s.warnSeconds)) {
                    manager.send(id, "say " + context.getString(R.string.stop_warning, seconds))
                    delay(wait)
                }
                if (manager.process(id).state.value == ServerState.Running) manager.stop(id)
            }
        }
    }

    /** Long tasks: one at a time per server, and nothing else is scheduled meanwhile. */
    private fun exclusive(id: Long, block: suspend () -> Unit) {
        if (!busy.add(id)) return
        scope.launch { try { runCatching { block() } } finally { busy.remove(id) } }
    }

    /** Lets a player in who was turned away by the whitelist (from the notification). */
    @AndroidEntryPoint
    class AllowReceiver : BroadcastReceiver() {
        @Inject lateinit var manager: ServerManager

        override fun onReceive(context: Context, intent: Intent) {
            val id = intent.getLongExtra(SERVER, -1)
            val name = intent.getStringExtra(PLAYER)?.takeIf { NAME.matches(it) } ?: return
            // Bedrock players (Floodgate marks them with a dot) have their own whitelist command.
            manager.requestSend(id, if (name.startsWith(".")) "fwhitelist add ${name.drop(1)}" else "whitelist add $name")
            context.getSystemService(NotificationManager::class.java).cancel(knockId(id, name))
        }

        companion object {
            const val SERVER = "server"
            const val PLAYER = "player"
        }
    }

    companion object {
        private const val CHANNEL = "players"
        /** Two hours at one sample per tick (15 s). */
        private const val MAX_SAMPLES = 480
        private const val DAY_MS = 24 * 60 * 60 * 1000L
        private const val HOUR_MS = 60 * 60 * 1000L
        private const val QUARTER_SECONDS = 15 * 60
        private const val QUARTER_MS = QUARTER_SECONDS * 1000L
        private const val KEEP_BACKUPS = 10
        private const val LOW_STORAGE_BYTES = 1024L * 1024 * 1024
        /** Battery temperature (°C) from which Android itself starts to throttle and stop charging. */
        private const val HOT = 45f
        private val ANSI = Regex("\u001B\\[[;\\d]*m")
        private val NAME = Regex("^[A-Za-z0-9_.*]{1,17}$")
        internal val JOIN = Regex("""(?:\]:|\]|\bINFO) +(?:\[[^\]]*\] )?(?:System chat: )?([A-Za-z0-9_.*]{1,17}) joined the game$""")
        private val LEAVE = Regex("""(?:\]:|\]|\bINFO) +(?:\[[^\]]*\] )?(?:System chat: )?([A-Za-z0-9_.*]{1,17}) left the game$""")
        /** "Disconnecting <profile or name> (/ip:port): You are not white-listed on this server!" */
        private val REJECTED = Regex("""Disconnecting (.+?) \(/[^)]*\): You are not white-?listed""", RegexOption.IGNORE_CASE)
        private val PROFILE_NAME = Regex("""name=([A-Za-z0-9_.*]{1,17})""")

        private fun knockId(id: Long, name: String) = "knock/$id/$name".hashCode()
    }
}
