package dev.focusguard.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import dev.focusguard.domain.Schedule
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "schedule")
data class ScheduleRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val enabled: Boolean,
    @ColumnInfo(name = "start_minute") val startMinute: Int,
    @ColumnInfo(name = "end_minute") val endMinute: Int,
    val days: Int,
    @ColumnInfo(name = "allow_only") val allowOnly: Boolean,
    /** Package names separated by commas. */
    val apps: String,
) {
    fun toSchedule() = Schedule(
        id, name, enabled, startMinute, endMinute, days, allowOnly,
        apps.split(",").filter { it.isNotEmpty() }.toSet(),
    )

    companion object {
        fun from(schedule: Schedule) = ScheduleRow(
            schedule.id, schedule.name, schedule.enabled, schedule.startMinute, schedule.endMinute,
            schedule.days, schedule.allowOnly, schedule.apps.sorted().joinToString(","),
        )
    }
}

@Dao
interface ScheduleDao {
    @Query("SELECT * FROM schedule ORDER BY start_minute, id")
    fun observeAll(): Flow<List<ScheduleRow>>

    /** Blocking, for the guard process's background thread. */
    @Query("SELECT * FROM schedule WHERE enabled = 1")
    fun enabledNow(): List<ScheduleRow>

    @Query("SELECT * FROM schedule WHERE id = :id")
    suspend fun find(id: Long): ScheduleRow?

    @Upsert
    suspend fun upsert(row: ScheduleRow): Long

    @Query("DELETE FROM schedule WHERE id = :id")
    suspend fun delete(id: Long)
}
