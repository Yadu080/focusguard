package dev.focusguard.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [AppLimit::class, DailyUsage::class, ScheduleRow::class, PendingChange::class],
    version = 2,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class FocusDatabase : RoomDatabase() {

    abstract fun limits(): LimitDao

    abstract fun history(): HistoryDao

    abstract fun schedules(): ScheduleDao

    abstract fun pending(): PendingDao

    companion object {
        @Volatile private var instance: FocusDatabase? = null

        /** One instance per process; the UI and guard processes each open the same file. */
        fun get(context: Context): FocusDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext, FocusDatabase::class.java, "focusguard.db",
            ).build().also { instance = it }
        }
    }
}
