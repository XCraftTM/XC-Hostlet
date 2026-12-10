package dev.xcrafttm.hostlet.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import java.io.File

/** Installation state of a server's files. */
enum class InstallState { Installing, Ready, Failed }

/** A server the user created, with everything needed to install and start it. */
@Entity(tableName = "servers")
data class ServerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** mcjars software id, e.g. `PAPER`. */
    val software: String,
    val version: String,
    val buildName: String,
    val buildUuid: String,
    /** Java version mcjars asks for; the installed runtime may be newer (8, 17, 21, 25). */
    val requiredJava: Int,
    val memoryMb: Int,
    val port: Int,
    val jvmPreset: String,
    val customJvmFlags: String = "",
    val serverArgs: String = "",
    /** Stop setting like an egg's: `^C` (SIGINT) or a console command. */
    val stopCommand: String = "^C",
    val proxy: Boolean = false,
    val eulaAccepted: Boolean = false,
    /** Start again after a crash (at most 3 times in 10 minutes). */
    @ColumnInfo(defaultValue = "1") val autoRestart: Boolean = true,
    /** Name on the XC Hostlet gateway (`<name>.<gateway domain>`); null = not shared that way. */
    val gatewayName: String? = null,
    /** The Velocity proxy this server sits behind (server connector); null = stand-alone. */
    val proxyId: Long? = null,
    /** Bedrock players may join (Geyser + Floodgate, managed by the app). */
    @ColumnInfo(defaultValue = "0") val bedrock: Boolean = false,
    /** Proximity voice chat (Simple Voice Chat, managed by the app). */
    @ColumnInfo(defaultValue = "0") val voiceChat: Boolean = false,
    /** Minutes without players after which the server sleeps until someone joins; 0 = never. */
    @ColumnInfo(defaultValue = "0") val sleepMinutes: Int = 0,
    /** Notify when a player joins. */
    @ColumnInfo(defaultValue = "0") val notifyJoins: Boolean = false,
    /** Apps (Node.js, Python): the environment as `NAME=value` lines. */
    @ColumnInfo(defaultValue = "") val appEnv: String = "",
    /** Apps: install the project's dependencies before the start when they changed. */
    @ColumnInfo(defaultValue = "1") val appInstall: Boolean = true,
    /** Before every start, switch to the newest build for the server's Minecraft version. */
    @ColumnInfo(defaultValue = "0") val autoUpdate: Boolean = false,
    /** Start this server when the phone has started. */
    @ColumnInfo(defaultValue = "0") val startOnBoot: Boolean = false,
    /** Place in the server list (ties: older first). */
    @ColumnInfo(defaultValue = "0") val position: Int = 0,
    val installState: InstallState = InstallState.Installing,
    val installError: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
) {
    /** The server's folder inside the app's files. */
    fun directory(context: Context) = File(context.filesDir, "servers/$id")
}

@Dao
interface ServerDao {
    @Query("SELECT * FROM servers ORDER BY position, createdAt")
    fun observeAll(): Flow<List<ServerEntity>>

    @Query("SELECT * FROM servers WHERE id = :id")
    fun observe(id: Long): Flow<ServerEntity?>

    @Query("SELECT * FROM servers WHERE id = :id")
    suspend fun get(id: Long): ServerEntity?

    @Query("SELECT * FROM servers")
    suspend fun all(): List<ServerEntity>

    @Insert
    suspend fun insert(server: ServerEntity): Long

    @Update
    suspend fun update(server: ServerEntity)

    @Query("UPDATE servers SET installState = :state, installError = :error WHERE id = :id")
    suspend fun setInstallState(id: Long, state: InstallState, error: String?)

    @Query("UPDATE servers SET gatewayName = :name WHERE id = :id")
    suspend fun setGatewayName(id: Long, name: String?)

    @Query("UPDATE servers SET proxyId = :proxyId WHERE id = :id")
    suspend fun setProxy(id: Long, proxyId: Long?)

    @Query("UPDATE servers SET proxyId = NULL WHERE proxyId = :proxyId")
    suspend fun clearProxy(proxyId: Long)

    @Query("UPDATE servers SET position = :position WHERE id = :id")
    suspend fun setPosition(id: Long, position: Int)

    @Query("UPDATE servers SET name = :name WHERE id = :id")
    suspend fun setName(id: Long, name: String)

    @Query("DELETE FROM servers WHERE id = :id")
    suspend fun delete(id: Long)
}

@Database(
    entities = [ServerEntity::class, ScheduleEntity::class, StatEntity::class],
    version = 14,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5, spec = HostletDatabase.DropPlayit::class),
        AutoMigration(from = 5, to = 6),
        AutoMigration(from = 6, to = 7),
        AutoMigration(from = 7, to = 8),
        AutoMigration(from = 8, to = 9),
        AutoMigration(from = 9, to = 10),
        AutoMigration(from = 10, to = 11),
        AutoMigration(from = 11, to = 12),
        AutoMigration(from = 12, to = 13),
        AutoMigration(from = 13, to = 14),
    ],
)
abstract class HostletDatabase : RoomDatabase() {
    abstract fun servers(): ServerDao
    abstract fun schedules(): ScheduleDao
    abstract fun stats(): StatDao

    @androidx.room.DeleteColumn(tableName = "servers", columnName = "playitTunnelId")
    class DropPlayit : androidx.room.migration.AutoMigrationSpec

    companion object {
        fun create(context: Context): HostletDatabase =
            Room.databaseBuilder(context, HostletDatabase::class.java, "hostlet.db").build()
    }
}
