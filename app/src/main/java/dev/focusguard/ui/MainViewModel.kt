package dev.focusguard.ui

import android.app.Application
import android.os.SystemClock
import android.text.format.DateFormat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.focusguard.R
import dev.focusguard.data.AppInfo
import dev.focusguard.data.AppLimit
import dev.focusguard.data.Changes
import dev.focusguard.data.FocusDatabase
import dev.focusguard.data.InstalledApps
import dev.focusguard.data.Latch
import dev.focusguard.data.LimitRepository
import dev.focusguard.data.PendingChange
import dev.focusguard.data.ScheduleRow
import dev.focusguard.data.UsageReader
import dev.focusguard.data.notifyLimitsChanged
import dev.focusguard.design.Appearance
import dev.focusguard.design.LookStore
import dev.focusguard.domain.Durations
import dev.focusguard.domain.LimitRules
import dev.focusguard.domain.Schedule
import dev.focusguard.domain.ScheduleRules
import dev.focusguard.focus.FocusStore
import dev.focusguard.protect.Protection
import java.text.Collator
import java.time.ZoneId
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class LimitRow(
    val packageName: String,
    val label: String,
    val installed: Boolean,
    val limitMinutes: Int,
    val enabled: Boolean,
    /** Null when usage cannot be read. */
    val usedMs: Long?,
)

data class ScheduleItem(val schedule: Schedule, val onNow: Boolean)

/** A change strict mode is holding, described for the screen. */
data class PendingItem(val change: PendingChange, val title: String)

data class HomeState(
    val rows: List<LimitRow>,
    val schedules: List<ScheduleItem>,
    val pending: List<PendingItem>,
    val usageAccess: Boolean,
    val serviceOn: Boolean,
    val resetsAt: String,
) {
    val protecting: Boolean get() = usageAccess && serviceOn
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app: Application get() = getApplication()
    private val database = FocusDatabase.get(application)
    private val repository = LimitRepository(database.limits()) { application.notifyLimitsChanged() }
    private val changes = Changes(
        limits = database.limits(),
        repository = repository,
        schedules = database.schedules(),
        pending = database.pending(),
        strict = { FocusStore.settings(app).strict },
        turnStrictOff = { FocusStore.saveSettings(app, FocusStore.settings(app).copy(strict = false)) },
        release = { Latch.release(app, it) },
        boot = { Latch.bootCount(app) },
        sinceBootMs = SystemClock::elapsedRealtime,
        notify = { app.notifyLimitsChanged() },
    )
    private val usage = UsageReader(application)
    private val apps = InstalledApps(application)
    private val refreshes = MutableStateFlow(0)

    val home: StateFlow<HomeState?> = combine(
        repository.limits, database.schedules().observeAll(), database.pending().observeAll(), refreshes,
    ) { limits, schedules, pending, _ -> describe(limits, schedules, pending) }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val installed = MutableStateFlow<List<AppInfo>?>(null)
    val appearance = MutableStateFlow(LookStore.read(application))

    /** The schedule being edited, kept here so it survives a visit to the app picker. */
    val draft = MutableStateFlow<Schedule?>(null)

    /** Fires when strict mode holds a change back. */
    val held = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    fun refresh() {
        viewModelScope.launch(Dispatchers.IO) {
            changes.tidy()
            refreshes.update { it + 1 }
        }
    }

    fun loadInstalled() {
        viewModelScope.launch(Dispatchers.IO) { installed.value = apps.limitable() }
    }

    fun choose(choice: Appearance) {
        appearance.value = choice
        LookStore.write(app, choice)
    }

    fun setLimit(packages: List<String>, minutes: Int) = change {
        packages.map { changes.setLimit(it, minutes) }.all { it }
    }

    fun setEnabled(packageName: String, enabled: Boolean) = change { changes.setLimitEnabled(packageName, enabled) }

    /** [removed] runs only if the limit went at once, so it can offer an undo. */
    fun remove(packageName: String, removed: () -> Unit) {
        viewModelScope.launch {
            if (withContext(Dispatchers.IO) { changes.removeLimit(packageName) }) removed() else held.emit(Unit)
        }
    }

    fun restore(row: LimitRow) {
        viewModelScope.launch {
            repository.set(row.packageName, row.limitMinutes)
            repository.setEnabled(row.packageName, row.enabled)
        }
    }

    fun saveSchedule(schedule: Schedule) = change { changes.saveSchedule(schedule) }

    fun setScheduleEnabled(id: Long, enabled: Boolean) = change { changes.setScheduleEnabled(id, enabled) }

    fun removeSchedule(id: Long) = change { changes.removeSchedule(id) }

    fun setStrict(on: Boolean) = change {
        if (on) {
            FocusStore.saveSettings(app, FocusStore.settings(app).copy(strict = true))
            app.notifyLimitsChanged()
            true
        } else {
            changes.requestStrictOff()
        }
    }

    fun apply(change: PendingChange) {
        viewModelScope.launch(Dispatchers.IO) {
            changes.apply(change)
            refreshes.update { it + 1 }
        }
    }

    fun cancel(change: PendingChange) {
        viewModelScope.launch { changes.cancel(change) }
    }

    private fun change(block: suspend () -> Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            if (!block()) held.emit(Unit)
            refreshes.update { it + 1 }
        }
    }

    private fun describe(
        limits: List<AppLimit>,
        scheduleRows: List<ScheduleRow>,
        pending: List<PendingChange>,
    ): HomeState {
        val nowMs = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val used = if (limits.isEmpty()) null else usage.today(limits.map { it.packageName }, nowMs)
        val byName = Collator.getInstance()
        val rows = limits.map { limit ->
            val label = apps.label(limit.packageName)
            LimitRow(
                packageName = limit.packageName,
                label = label ?: limit.packageName,
                installed = label != null,
                limitMinutes = limit.limitMinutes,
                enabled = limit.enabled,
                usedMs = used?.get(limit.packageName)?.usedMs,
            )
        }.sortedWith { a, b -> byName.compare(a.label, b.label) }

        val schedules = scheduleRows.map { it.toSchedule() }
        val names = schedules.associate { it.id.toString() to it.name }
        val resetsAt = DateFormat.getTimeFormat(app)
            .format(Date(LimitRules.nextResetMs(nowMs, zone)))
        return HomeState(
            rows = rows,
            schedules = schedules.map { ScheduleItem(it, ScheduleRules.activeAt(it, nowMs, zone)) },
            pending = pending.map { PendingItem(it, title(it, names)) },
            usageAccess = usage.hasAccess(),
            serviceOn = Protection.guardOn(app),
            resetsAt = resetsAt,
        )
    }

    private fun title(change: PendingChange, scheduleNames: Map<String, String>): String {
        fun name(target: String) = apps.label(target) ?: target
        fun schedule(target: String) = scheduleNames[target] ?: ""
        return when (Changes.Kind.valueOf(change.kind)) {
            Changes.Kind.LIMIT_MINUTES -> app.getString(
                R.string.pending_raise, name(change.target), Durations.format(change.value.toLong()),
            )
            Changes.Kind.LIMIT_OFF -> app.getString(R.string.pending_limit_off, name(change.target))
            Changes.Kind.LIMIT_REMOVE -> app.getString(R.string.pending_limit_remove, name(change.target))
            Changes.Kind.SCHEDULE_SAVE -> app.getString(R.string.pending_schedule_change, schedule(change.target))
            Changes.Kind.SCHEDULE_OFF -> app.getString(R.string.pending_schedule_off, schedule(change.target))
            Changes.Kind.SCHEDULE_REMOVE -> app.getString(R.string.pending_schedule_remove, schedule(change.target))
            Changes.Kind.STRICT_OFF -> app.getString(R.string.pending_strict_off)
        }
    }
}
