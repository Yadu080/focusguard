package dev.focusguard.domain

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** A weekly window in which some apps are closed. */
data class Schedule(
    val id: Long = 0,
    val name: String,
    val enabled: Boolean = true,
    /** Minutes after midnight. A start later than the end runs through midnight. */
    val startMinute: Int,
    /** Equal to the start means all day. */
    val endMinute: Int,
    /** Bit 0 is Monday, bit 6 is Sunday: the day a window starts on. */
    val days: Int,
    /** False closes the chosen apps; true closes everything except them. */
    val allowOnly: Boolean,
    val apps: Set<String>,
)

object ScheduleRules {

    const val EVERY_DAY = 0b111_1111
    private const val DAY_MINUTES = 24 * 60

    /** [day] counts from Monday = 0. */
    fun activeAt(schedule: Schedule, day: Int, minute: Int): Boolean {
        if (!schedule.enabled) return false
        val start = schedule.startMinute
        val end = schedule.endMinute
        fun startsOn(d: Int) = schedule.days and (1 shl d) != 0
        return when {
            start == end -> startsOn(day)
            start < end -> startsOn(day) && minute >= start && minute < end
            // Through midnight: the early hours belong to yesterday's window.
            else -> (startsOn(day) && minute >= start) || (startsOn((day + 6) % 7) && minute < end)
        }
    }

    fun activeAt(schedule: Schedule, time: ZonedDateTime): Boolean =
        activeAt(schedule, time.dayOfWeek.value - 1, time.hour * 60 + time.minute)

    fun activeAt(schedule: Schedule, nowMs: Long, zone: ZoneId): Boolean =
        activeAt(schedule, Instant.ofEpochMilli(nowMs).atZone(zone))

    /** Whether this schedule keeps the app closed while it is on. */
    fun covers(schedule: Schedule, packageName: String): Boolean =
        (packageName in schedule.apps) != schedule.allowOnly

    /** The schedule closing the app right now, if any. */
    fun blocking(schedules: List<Schedule>, packageName: String, nowMs: Long, zone: ZoneId): Schedule? {
        if (schedules.isEmpty()) return null
        val time = Instant.ofEpochMilli(nowMs).atZone(zone)
        return schedules.firstOrNull { covers(it, packageName) && activeAt(it, time) }
    }

    /** When the schedule next switches on or off, or null if it never does. */
    fun nextChange(schedule: Schedule, nowMs: Long, zone: ZoneId): Long? {
        val now = Instant.ofEpochMilli(nowMs).atZone(zone)
        val active = activeAt(schedule, now)
        val edges =
            if (schedule.startMinute == schedule.endMinute) listOf(0)
            else listOf(schedule.startMinute, schedule.endMinute)
        return (0L..8L).asSequence()
            .flatMap { offset ->
                val date = now.toLocalDate().plusDays(offset)
                edges.asSequence().map { minute ->
                    ZonedDateTime.of(date, LocalTime.of(minute / 60, minute % 60), zone).toInstant().toEpochMilli()
                }.sorted()
            }
            .firstOrNull { it > nowMs && activeAt(schedule, it, zone) != active }
    }

    /**
     * Whether replacing [old] with [new] (null deletes it) would ever leave something open that
     * was closed before. Strict mode makes such changes wait.
     */
    fun loosens(old: Schedule, new: Schedule?): Boolean {
        if (!old.enabled) return false
        if (new == null || !new.enabled || old.allowOnly != new.allowOnly) return true
        val fewerClosed =
            if (new.allowOnly) !old.apps.containsAll(new.apps) else !new.apps.containsAll(old.apps)
        if (fewerClosed) return true
        return (0 until 7).any { day ->
            (0 until DAY_MINUTES).any { activeAt(old, day, it) && !activeAt(new, day, it) }
        }
    }
}
