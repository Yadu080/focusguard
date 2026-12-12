package dev.focusguard.domain

import java.time.Instant
import java.time.ZoneId

/** Daily limits reset at local midnight. */
object LimitRules {

    const val MIN_MINUTES = 1
    const val MAX_MINUTES = 24 * 60

    fun remainingMs(limitMinutes: Int, usedMs: Long): Long =
        (limitMinutes * 60_000L - usedMs).coerceAtLeast(0L)

    fun dayStartMs(nowMs: Long, zone: ZoneId): Long =
        Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
            .atStartOfDay(zone).toInstant().toEpochMilli()

    fun nextResetMs(nowMs: Long, zone: ZoneId): Long =
        Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate().plusDays(1)
            .atStartOfDay(zone).toInstant().toEpochMilli()
}
