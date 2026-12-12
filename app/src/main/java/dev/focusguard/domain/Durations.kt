package dev.focusguard.domain

/** Time formatting and the steps used by the limit editor. */
object Durations {

    /** "45m", "2h" or "1h 05m". */
    fun format(minutes: Long): String {
        val hours = minutes / 60
        val rest = minutes % 60
        return when {
            hours == 0L -> "${rest}m"
            rest == 0L -> "${hours}h"
            else -> "${hours}h ${rest.toString().padStart(2, '0')}m"
        }
    }

    /** Used time rounds down and remaining time rounds up, so the two never overstate a limit. */
    fun usedMinutes(ms: Long): Long = ms / 60_000L

    fun leftMinutes(ms: Long): Long = (ms + 59_999L) / 60_000L

    /** One-minute steps below 5 minutes, five up to 2 hours, then quarter hours. */
    fun stepUp(minutes: Int): Int = when {
        minutes < 5 -> minutes + 1
        minutes < 120 -> minutes + 5
        else -> minutes + 15
    }.coerceAtMost(LimitRules.MAX_MINUTES)

    fun stepDown(minutes: Int): Int = when {
        minutes <= 5 -> minutes - 1
        minutes <= 120 -> minutes - 5
        else -> minutes - 15
    }.coerceAtLeast(LimitRules.MIN_MINUTES)
}
