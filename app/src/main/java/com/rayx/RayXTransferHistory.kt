package com.rayx

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

@Entity(tableName = "transfer_history")
data class RayXTransferHistoryEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val direction: String,
    val displayText: String,
    val fileName: String = displayText.substringBefore(" •").substringAfter(": ").trim(),
    val uri: String? = null,
    val mimeType: String? = null,
    val size: Long = 0L,
    val peerName: String? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val status: String = "completed"
)

@Dao
interface RayXTransferHistoryDao {
    @Insert suspend fun insert(entry: RayXTransferHistoryEntry)
    @Query("SELECT displayText FROM transfer_history WHERE direction = :direction ORDER BY timestamp DESC LIMIT 100")
    suspend fun list(direction: String): List<String>
    @Query("SELECT COUNT(*) FROM transfer_history WHERE direction = :direction")
    suspend fun count(direction: String): Int
    @Query("DELETE FROM transfer_history WHERE direction = :direction")
    suspend fun clear(direction: String)
}

@Database(entities = [RayXTransferHistoryEntry::class], version = 1, exportSchema = false)
abstract class RayXTransferHistoryDatabase : RoomDatabase() {
    abstract fun historyDao(): RayXTransferHistoryDao

    companion object {
        @Volatile private var instance: RayXTransferHistoryDatabase? = null
        fun get(context: Context): RayXTransferHistoryDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, RayXTransferHistoryDatabase::class.java, "rayx_transfer_history.db")
                .build().also { instance = it }
        }
    }
}

/** Non-blocking history writes; database work never runs on the Compose main thread. */
object RayXTransferHistory {
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    fun record(
        context: Context,
        direction: String,
        text: String,
        fileName: String = text.substringBefore(" •").substringAfter(": ").trim(),
        uri: String? = null,
        mimeType: String? = null,
        size: Long = 0L,
        peerName: String? = null,
        status: String = "completed"
    ) {
        ioScope.launch {
            try {
                RayXTransferHistoryDatabase.get(context).historyDao().insert(
                    RayXTransferHistoryEntry(direction = direction, displayText = text, fileName = fileName,
                        uri = uri, mimeType = mimeType, size = size, peerName = peerName, status = status)
                )
            } catch (_: Exception) { }
        }
    }
    suspend fun read(context: Context, direction: String): List<String> =
        RayXTransferHistoryDatabase.get(context).historyDao().list(direction)
    fun clear(context: Context, direction: String) {
        ioScope.launch {
            try { RayXTransferHistoryDatabase.get(context).historyDao().clear(direction) } catch (_: Exception) { }
        }
    }
}
