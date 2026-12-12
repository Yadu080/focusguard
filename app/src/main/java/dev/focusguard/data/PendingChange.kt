package dev.focusguard.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** A change strict mode is holding back. [requestedAt] is time since boot [boot]. */
@Entity(tableName = "pending_change")
data class PendingChange(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String,
    val target: String,
    val value: String,
    val boot: Int,
    @ColumnInfo(name = "requested_at") val requestedAt: Long,
)

@Dao
interface PendingDao {
    @Query("SELECT * FROM pending_change ORDER BY requested_at")
    fun observeAll(): Flow<List<PendingChange>>

    @Query("SELECT * FROM pending_change")
    suspend fun all(): List<PendingChange>

    @Upsert
    suspend fun upsert(change: PendingChange)

    @Query("DELETE FROM pending_change WHERE id = :id")
    suspend fun delete(id: Long)
}
