package dev.xcrafttm.hostlet.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * A stretch of time a server ran: averages, peaks and the traffic that went through. Fresh rows
 * cover a minute; older ones are merged into quarters of an hour (see [spanSeconds]), so a year
 * of history stays small. A time without a row is a time the server did not run.
 */
@Entity(tableName = "stats", indices = [Index("serverId", "time")])
data class StatEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val serverId: Long,
    /** Start of the stretch (ms). */
    val time: Long,
    val spanSeconds: Int,
    val cpu: Float,
    val cpuPeak: Float,
    val memoryMb: Int,
    val memoryPeakMb: Int,
    /** Bytes received and sent in the stretch (of the whole app; Android does not count per server). */
    val rxBytes: Long,
    val txBytes: Long,
    /** Most players online at once. */
    val players: Int,
    /** The battery's temperature in °C (the phone's only reading every device has); 0 = not known. */
    @ColumnInfo(defaultValue = "0") val temperature: Float = 0f,
    /** Battery charge in percent; -1 = not known. */
    @ColumnInfo(defaultValue = "-1") val battery: Int = -1,
)

@Dao
interface StatDao {
    @Insert
    suspend fun insert(stat: StatEntity)

    @Insert
    suspend fun insertAll(stats: List<StatEntity>)

    @Query("SELECT * FROM stats WHERE serverId = :serverId AND time >= :from AND time < :to ORDER BY time")
    fun observe(serverId: Long, from: Long, to: Long): Flow<List<StatEntity>>

    @Query("SELECT * FROM stats WHERE spanSeconds < :span AND time < :before ORDER BY serverId, time")
    suspend fun finerThan(span: Int, before: Long): List<StatEntity>

    @Query("DELETE FROM stats WHERE spanSeconds < :span AND time < :before")
    suspend fun deleteFinerThan(span: Int, before: Long)

    @Query("DELETE FROM stats WHERE time < :before")
    suspend fun deleteBefore(before: Long)

    @Query("DELETE FROM stats WHERE serverId = :serverId")
    suspend fun deleteFor(serverId: Long)

    @Query("SELECT MIN(time) FROM stats WHERE serverId = :serverId")
    suspend fun first(serverId: Long): Long?
}
