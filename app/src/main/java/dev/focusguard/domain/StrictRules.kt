package dev.focusguard.domain

/**
 * Strict mode makes loosening a restriction wait. The wait is measured in time since the phone
 * started, so changing the clock does not shorten it, and a restart begins it again.
 */
object StrictRules {

    const val WAIT_MS = 10 * 60_000L

    /** How long a change stays ready to apply before it lapses. */
    const val READY_MS = 60 * 60_000L

    fun remainingMs(requestedAtMs: Long, nowMs: Long): Long = (requestedAtMs + WAIT_MS - nowMs).coerceAtLeast(0L)

    fun expired(requestedAtMs: Long, nowMs: Long): Boolean = nowMs - requestedAtMs > WAIT_MS + READY_MS
}
