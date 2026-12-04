package dev.xcrafttm.hostlet.data

import android.content.Context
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
    val installState: InstallState = InstallState.Installing,
    val installError: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
) {
    /** The server's folder inside the app's files. */
    fun directory(context: Context) = File(context.filesDir, "servers/$id")
}

@Dao
interface ServerDao {
    @Query("SELECT * FROM servers ORDER BY createdAt")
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

    @Query("DELETE FROM servers WHERE id = :id")
    suspend fun delete(id: Long)
}

@Database(entities = [ServerEntity::class], version = 1, exportSchema = true)
abstract class HostletDatabase : RoomDatabase() {
    abstract fun servers(): ServerDao

    companion object {
        fun create(context: Context): HostletDatabase =
            Room.databaseBuilder(context, HostletDatabase::class.java, "hostlet.db").build()
    }
}
