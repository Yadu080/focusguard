package dev.focusguard.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface LimitDao {
    @Query("SELECT * FROM app_limit")
    fun observeAll(): Flow<List<AppLimit>>

    /** Blocking, for the guard process's background thread. */
    @Query("SELECT * FROM app_limit WHERE enabled = 1")
    fun enabledNow(): List<AppLimit>

    @Query("SELECT * FROM app_limit WHERE package_name = :packageName")
    suspend fun find(packageName: String): AppLimit?

    @Upsert
    suspend fun upsert(limit: AppLimit)

    @Query("DELETE FROM app_limit WHERE package_name = :packageName")
    suspend fun delete(packageName: String)
}
