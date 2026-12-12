package dev.focusguard.data

import android.content.Context
import android.content.Intent
import dev.focusguard.domain.LimitRules
import kotlinx.coroutines.flow.Flow

/** Sent inside the app only, so the guard process reloads after the UI changes a limit. */
const val ACTION_LIMITS_CHANGED = "dev.focusguard.LIMITS_CHANGED"

fun Context.notifyLimitsChanged() {
    sendBroadcast(Intent(ACTION_LIMITS_CHANGED).setPackage(packageName))
}

class LimitRepository(private val dao: LimitDao, private val onChanged: () -> Unit) {

    val limits: Flow<List<AppLimit>> = dao.observeAll()

    /** A new limit starts switched on; editing one keeps it as it was. */
    suspend fun set(packageName: String, minutes: Int, nowMs: Long = System.currentTimeMillis()) {
        require(minutes in LimitRules.MIN_MINUTES..LimitRules.MAX_MINUTES)
        val current = dao.find(packageName)
        dao.upsert(AppLimit(packageName, minutes, current?.enabled ?: true, current?.createdAt ?: nowMs, nowMs))
        onChanged()
    }

    /** Pauses or resumes a limit without losing its time. */
    suspend fun setEnabled(packageName: String, enabled: Boolean, nowMs: Long = System.currentTimeMillis()) {
        val current = dao.find(packageName) ?: return
        dao.upsert(current.copy(enabled = enabled, updatedAt = nowMs))
        onChanged()
    }

    suspend fun remove(packageName: String) {
        dao.delete(packageName)
        onChanged()
    }
}
