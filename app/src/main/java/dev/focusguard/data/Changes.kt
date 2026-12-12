package dev.focusguard.data

import dev.focusguard.domain.LimitRules
import dev.focusguard.domain.Schedule
import dev.focusguard.domain.ScheduleRules
import dev.focusguard.domain.StrictRules

/**
 * Every change to a limit or schedule goes through here, so strict mode cannot be skipped: what
 * tightens happens at once, what loosens waits ten minutes and then has to be confirmed.
 */
class Changes(
    private val limits: LimitDao,
    private val repository: LimitRepository,
    private val schedules: ScheduleDao,
    private val pending: PendingDao,
    private val strict: () -> Boolean,
    private val turnStrictOff: () -> Unit,
    /** Lifts "used up" latches for one app, or all of them. */
    private val release: (String?) -> Unit,
    private val boot: () -> Int,
    private val sinceBootMs: () -> Long,
    private val notify: () -> Unit,
) {

    enum class Kind { LIMIT_MINUTES, LIMIT_OFF, LIMIT_REMOVE, SCHEDULE_SAVE, SCHEDULE_OFF, SCHEDULE_REMOVE, STRICT_OFF }

    // Each returns true when done now, false when it has to wait.

    suspend fun setLimit(packageName: String, minutes: Int): Boolean {
        require(minutes in LimitRules.MIN_MINUTES..LimitRules.MAX_MINUTES)
        val current = limits.find(packageName)
        val loosens = current != null && current.enabled && minutes > current.limitMinutes
        return request(loosens, Kind.LIMIT_MINUTES, packageName, minutes.toString())
    }

    suspend fun setLimitEnabled(packageName: String, enabled: Boolean): Boolean {
        val current = limits.find(packageName) ?: return true
        if (enabled) {
            forget(LIMIT_KINDS, packageName)
            repository.setEnabled(packageName, true)
            return true
        }
        return request(current.enabled, Kind.LIMIT_OFF, packageName, "")
    }

    suspend fun removeLimit(packageName: String): Boolean =
        request(limits.find(packageName)?.enabled == true, Kind.LIMIT_REMOVE, packageName, "")

    suspend fun saveSchedule(schedule: Schedule): Boolean {
        val current = if (schedule.id == 0L) null else schedules.find(schedule.id)?.toSchedule()
        val loosens = current != null && ScheduleRules.loosens(current, schedule)
        return request(loosens, Kind.SCHEDULE_SAVE, schedule.id.toString(), encode(schedule))
    }

    suspend fun setScheduleEnabled(id: Long, enabled: Boolean): Boolean {
        val current = schedules.find(id)?.toSchedule() ?: return true
        if (enabled) {
            forget(SCHEDULE_KINDS, id.toString())
            schedules.upsert(ScheduleRow.from(current.copy(enabled = true)))
            notify()
            return true
        }
        return request(current.enabled, Kind.SCHEDULE_OFF, id.toString(), "")
    }

    suspend fun removeSchedule(id: Long): Boolean =
        request(schedules.find(id)?.enabled == true, Kind.SCHEDULE_REMOVE, id.toString(), "")

    suspend fun requestStrictOff(): Boolean = request(strict(), Kind.STRICT_OFF, "", "")

    /** Carries out a held change once its wait is over. */
    suspend fun apply(change: PendingChange): Boolean {
        val now = sinceBootMs()
        if (change.boot != boot() || StrictRules.remainingMs(change.requestedAt, now) > 0 ||
            StrictRules.expired(change.requestedAt, now)
        ) return false
        carryOut(Kind.valueOf(change.kind), change.target, change.value)
        pending.delete(change.id)
        notify()
        return true
    }

    suspend fun cancel(change: PendingChange) = pending.delete(change.id)

    /** Starts over the waits a restart interrupted and drops lapsed ones. */
    suspend fun tidy() {
        val boot = boot()
        val now = sinceBootMs()
        pending.all().forEach {
            when {
                it.boot != boot -> pending.upsert(it.copy(boot = boot, requestedAt = now))
                StrictRules.expired(it.requestedAt, now) -> pending.delete(it.id)
            }
        }
    }

    private suspend fun request(loosens: Boolean, kind: Kind, target: String, value: String): Boolean {
        // A newer wish about the same thing replaces the older one.
        val group = when (kind) {
            in LIMIT_KINDS -> LIMIT_KINDS
            in SCHEDULE_KINDS -> SCHEDULE_KINDS
            else -> setOf(kind)
        }
        val waits = loosens && strict()
        // Asking again for exactly what is already waiting does not restart the wait.
        if (waits && pending.all().any { it.kind == kind.name && it.target == target && it.value == value }) {
            return false
        }
        if (target != "0") forget(group, target)
        if (waits) {
            pending.upsert(
                PendingChange(kind = kind.name, target = target, value = value, boot = boot(), requestedAt = sinceBootMs()),
            )
            return false
        }
        carryOut(kind, target, value)
        notify()
        return true
    }

    private suspend fun forget(kinds: Set<Kind>, target: String) {
        val names = kinds.map { it.name }.toSet()
        pending.all().filter { it.kind in names && it.target == target }.forEach { pending.delete(it.id) }
    }

    private suspend fun carryOut(kind: Kind, target: String, value: String) {
        when (kind) {
            Kind.LIMIT_MINUTES -> {
                repository.set(target, value.toInt())
                release(target)
            }
            Kind.LIMIT_OFF -> {
                repository.setEnabled(target, false)
                release(target)
            }
            Kind.LIMIT_REMOVE -> {
                repository.remove(target)
                release(target)
            }
            Kind.SCHEDULE_SAVE -> schedules.upsert(ScheduleRow.from(decode(target.toLong(), value)))
            Kind.SCHEDULE_OFF -> schedules.find(target.toLong())?.let { schedules.upsert(it.copy(enabled = false)) }
            Kind.SCHEDULE_REMOVE -> schedules.delete(target.toLong())
            Kind.STRICT_OFF -> {
                turnStrictOff()
                release(null)
            }
        }
    }

    companion object {
        private val LIMIT_KINDS = setOf(Kind.LIMIT_MINUTES, Kind.LIMIT_OFF, Kind.LIMIT_REMOVE)
        private val SCHEDULE_KINDS = setOf(Kind.SCHEDULE_SAVE, Kind.SCHEDULE_OFF, Kind.SCHEDULE_REMOVE)

        /** The name comes last because it may contain anything. */
        fun encode(schedule: Schedule): String = with(schedule) {
            "$startMinute,$endMinute,$days,$allowOnly,$enabled|${apps.joinToString(",")}|$name"
        }

        fun decode(id: Long, text: String): Schedule {
            val (times, apps, name) = text.split("|", limit = 3)
            val (start, end, days, allowOnly, enabled) = times.split(",")
            return Schedule(
                id, name, enabled.toBoolean(), start.toInt(), end.toInt(), days.toInt(), allowOnly.toBoolean(),
                apps.split(",").filter { it.isNotEmpty() }.toSet(),
            )
        }
    }
}
