package dev.focusguard.data

import android.Manifest
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Process
import dev.focusguard.domain.AppUsage
import dev.focusguard.domain.LimitRules
import dev.focusguard.domain.UsageCalculator
import dev.focusguard.domain.UsageEvent
import java.time.LocalDate
import java.time.ZoneId

/** Reads the system's usage record. Nothing is stored; each answer is worked out on demand. */
class UsageReader(private val context: Context) {

    private val stats = context.getSystemService(UsageStatsManager::class.java)

    fun hasAccess(): Boolean {
        val mode = context.getSystemService(AppOpsManager::class.java).unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName,
        )
        return if (mode == AppOpsManager.MODE_DEFAULT) {
            context.checkSelfPermission(Manifest.permission.PACKAGE_USAGE_STATS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            mode == AppOpsManager.MODE_ALLOWED
        }
    }

    /** Usage since local midnight, or null when the record cannot be read (no access, locked). */
    fun today(packages: Collection<String>, nowMs: Long): Map<String, AppUsage>? {
        val fromMs = LimitRules.dayStartMs(nowMs, ZoneId.systemDefault())
        val wanted = packages.toSet()
        val events = events(fromMs - LOOKBACK_MS, nowMs) { it in wanted } ?: return null
        return wanted.associateWith { UsageCalculator.usage(events, it, fromMs, nowMs) }
    }

    /** Screen time of every app on one day, the launcher and system UI left out. */
    fun totals(date: LocalDate, nowMs: Long = System.currentTimeMillis()): Map<String, Long>? {
        val (fromMs, toMs) = span(date, nowMs)
        val events = screenEvents(fromMs, toMs) ?: return null
        return UsageCalculator.totals(events, fromMs, toMs)
    }

    /** Screen time in each of the 24 hours of one day. */
    fun hourly(date: LocalDate, nowMs: Long = System.currentTimeMillis()): List<Long>? {
        val (fromMs, toMs) = span(date, nowMs)
        val events = screenEvents(fromMs, toMs) ?: return null
        val zone = ZoneId.systemDefault()
        return (0 until 24).map { hour ->
            val start = date.atTime(hour, 0).atZone(zone)
            val from = start.toInstant().toEpochMilli()
            val to = minOf(start.plusHours(1).toInstant().toEpochMilli(), toMs)
            if (to <= from) 0L
            else UsageCalculator.totals(events, from, to).values.sum().coerceAtMost(to - from)
        }
    }

    private fun span(date: LocalDate, nowMs: Long): Pair<Long, Long> {
        val zone = ZoneId.systemDefault()
        val fromMs = date.atStartOfDay(zone).toInstant().toEpochMilli()
        return fromMs to minOf(date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(), nowMs)
    }

    private fun screenEvents(fromMs: Long, toMs: Long): List<UsageEvent>? {
        val hidden = setOfNotNull("com.android.systemui", EssentialApps(context).launcher())
        return events(fromMs - LOOKBACK_MS, toMs) { it !in hidden }
    }

    private fun events(fromMs: Long, toMs: Long, wanted: (String) -> Boolean): List<UsageEvent>? {
        if (!hasAccess()) return null
        val record = stats.queryEvents(fromMs, toMs) ?: return null
        val events = ArrayList<UsageEvent>()
        val next = UsageEvents.Event()
        while (record.getNextEvent(next)) {
            val type = when (next.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> UsageEvent.Type.RESUMED
                UsageEvents.Event.ACTIVITY_PAUSED -> UsageEvent.Type.PAUSED
                UsageEvents.Event.ACTIVITY_STOPPED -> UsageEvent.Type.STOPPED
                UsageEvents.Event.DEVICE_SHUTDOWN -> UsageEvent.Type.SHUTDOWN
                UsageEvents.Event.DEVICE_STARTUP -> UsageEvent.Type.STARTUP
                else -> continue
            }
            val deviceWide = type == UsageEvent.Type.SHUTDOWN || type == UsageEvent.Type.STARTUP
            val name = next.packageName.orEmpty()
            if (!deviceWide && !wanted(name)) continue
            events.add(UsageEvent(type, next.timeStamp, name, next.className.orEmpty()))
        }
        return events
    }

    private companion object {
        /** Reach back before midnight to see sessions that started yesterday. */
        const val LOOKBACK_MS = 12 * 60 * 60 * 1000L
    }
}
