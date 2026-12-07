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
enum class ScheduleAction { Restart, Save, Backup, Announce, Command }

/** A task a running server repeats: every [everyMinutes], or once a day at [atMinute]. */
@Entity(tableName = "schedules")
data class ScheduleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(index = true) val serverId: Long,
    val action: ScheduleAction,
    /** The announcement or the console command. */
    val text: String = "",
    /** Interval in minutes; 0 = daily at [atMinute]. */
    val everyMinutes: Int = 0,
    /** Minute of the day (0–1439) for daily tasks. */
    val atMinute: Int = 0,
    /** Do nothing while nobody is online. */
    val skipEmpty: Boolean = false,
    val enabled: Boolean = true,
)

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

    @Query("DELETE FROM schedules WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM schedules WHERE serverId = :serverId")
    suspend fun deleteFor(serverId: Long)
}
