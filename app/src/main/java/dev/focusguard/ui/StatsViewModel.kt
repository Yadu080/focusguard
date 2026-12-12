package dev.focusguard.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.focusguard.data.EssentialApps
import dev.focusguard.data.FocusDatabase
import dev.focusguard.data.InstalledApps
import dev.focusguard.data.UsageHistory
import dev.focusguard.data.UsageReader
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

data class AppTime(val packageName: String, val label: String, val ms: Long)

/** One day, its apps longest first. [day] counts days since 1970. */
data class DayStats(val day: Long, val apps: List<AppTime>) {
    val totalMs: Long = apps.sumOf { it.ms }
}

data class StatsState(
    val access: Boolean,
    /** The last seven days, oldest first; the last one is today. */
    val days: List<DayStats> = emptyList(),
    /** Today hour by hour. */
    val hours: List<Long> = emptyList(),
    /** Daily limit in minutes of each limited app. */
    val limits: Map<String, Int> = emptyMap(),
    /** Apps that cannot be limited. */
    val essential: Set<String> = emptySet(),
)

class StatsViewModel(application: Application) : AndroidViewModel(application) {

    val state = MutableStateFlow<StatsState?>(null)

    fun load() {
        viewModelScope.launch(Dispatchers.IO) { state.value = read() }
    }

    private fun read(): StatsState {
        val app = getApplication<Application>()
        val usage = UsageReader(app)
        if (!usage.hasAccess()) return StatsState(access = false)
        val database = FocusDatabase.get(app)
        val today = LocalDate.now()
        val nowMs = System.currentTimeMillis()
        UsageHistory(usage, database.history()).snapshot(today)

        val day = today.toEpochDay()
        val saved = database.history().between(day - 6, day - 1).groupBy { it.day }
        val apps = InstalledApps(app)
        val names = HashMap<String, String?>()
        fun stats(of: Long, totals: Map<String, Long>) = DayStats(
            of,
            totals.mapNotNull { (packageName, ms) ->
                names.getOrPut(packageName) { apps.label(packageName) }?.let { AppTime(packageName, it, ms) }
            }.sortedByDescending { it.ms },
        )
        val past = (6 downTo 1).map { back ->
            stats(day - back, saved[day - back].orEmpty().associate { it.packageName to it.usedMs })
        }
        return StatsState(
            access = true,
            days = past + stats(day, usage.totals(today, nowMs).orEmpty()),
            hours = usage.hourly(today, nowMs).orEmpty(),
            limits = database.limits().enabledNow().associate { it.packageName to it.limitMinutes },
            essential = EssentialApps(app).all(),
        )
    }
}
