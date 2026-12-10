package dev.xcrafttm.hostlet.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** What a scheduled task does. */
enum class ScheduleAction { Restart, Stop, Save, Backup, Announce, Command }

/**
 * A task a running server repeats: every [everyMinutes], or on selected weekdays ([daysMask]) at [atMinute].
 * [daysMask] bits: 0 = Monday .. 6 = Sunday; `127` (`0b1111111`) = every day.
 */
@Entity(tableName = "schedules")
data class ScheduleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(index = true) val serverId: Long,
    val action: ScheduleAction,
    /** Optional human label for the task. */
    @ColumnInfo(defaultValue = "") val name: String = "",
    /** The announcement or console command(s, one per line). */
    val text: String = "",
    /** Interval in minutes; 0 = scheduled at [atMinute] on [daysMask]. */
    val everyMinutes: Int = 0,
    /** Minute of the day (0–1439) for time-of-day tasks. */
    val atMinute: Int = 0,
    /** Weekday bitmask (Mon=1, Tue=2, Wed=4, Thu=8, Fri=16, Sat=32, Sun=64). Default 127 = every day. */
    @ColumnInfo(defaultValue = "127") val daysMask: Int = ALL_DAYS,
    /** Countdown warning in seconds before Restart/Stop (0 = immediate). */
    @ColumnInfo(defaultValue = "60") val warnSeconds: Int = 60,
    /** Maximum backups to keep for Backup tasks (0 = keep all). */
    @ColumnInfo(defaultValue = "10") val keepBackups: Int = 10,
    /** Do nothing while nobody is online. */
    val skipEmpty: Boolean = false,
    val enabled: Boolean = true,
    /** Epoch ms of the last execution (0 = never). */
    @ColumnInfo(defaultValue = "0") val lastRunAt: Long = 0L,
) {
    companion object {
        const val ALL_DAYS = 0b1111111
        const val WEEKDAYS = 0b0011111
        const val WEEKEND = 0b1100000
    }
}

@Dao
interface ScheduleDao {
    @Query("SELECT * FROM schedules WHERE serverId = :serverId ORDER BY id")
    fun observe(serverId: Long): Flow<List<ScheduleEntity>>

    @Query("SELECT * FROM schedules WHERE serverId = :serverId AND enabled = 1")
    suspend fun enabled(serverId: Long): List<ScheduleEntity>

    @Query("SELECT * FROM schedules WHERE serverId = :serverId ORDER BY id")
    suspend fun all(serverId: Long): List<ScheduleEntity>

    @Insert suspend fun insert(schedule: ScheduleEntity): Long
    @Update suspend fun update(schedule: ScheduleEntity)

    @Query("UPDATE schedules SET lastRunAt = :time WHERE id = :id")
    suspend fun setLastRun(id: Long, time: Long)

    @Query("DELETE FROM schedules WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM schedules WHERE serverId = :serverId")
    suspend fun deleteFor(serverId: Long)
}
