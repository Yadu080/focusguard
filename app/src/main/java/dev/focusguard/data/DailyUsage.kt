package dev.focusguard.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

/** One app's screen time on one finished day. [day] counts days since 1970. */
@Entity(tableName = "daily_usage", primaryKeys = ["day", "package_name"])
data class DailyUsage(
    val day: Long,
    @ColumnInfo(name = "package_name") val packageName: String,
    @ColumnInfo(name = "used_ms") val usedMs: Long,
)

/** Blocking calls, for background threads only. */
@Dao
interface HistoryDao {
    @Query("SELECT * FROM daily_usage WHERE day BETWEEN :from AND :to")
    fun between(from: Long, to: Long): List<DailyUsage>

    @Query("SELECT DISTINCT day FROM daily_usage WHERE day BETWEEN :from AND :to")
    fun days(from: Long, to: Long): List<Long>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insert(rows: List<DailyUsage>)

    @Query("DELETE FROM daily_usage WHERE day < :day")
    fun deleteBefore(day: Long)
}
