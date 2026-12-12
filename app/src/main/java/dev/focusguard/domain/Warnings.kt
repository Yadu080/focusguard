package dev.focusguard.domain

/** A heads-up at five minutes and at one minute before a limit runs out. */
object Warnings {

    private const val FIRST_MS = 5 * 60_000L
    private const val LAST_MS = 60_000L

    /** Which heads-up applies with this much time left, or null for none. */
    fun level(remainingMs: Long): Int? = when {
        remainingMs <= 0L -> null
        remainingMs <= LAST_MS -> 1
        remainingMs <= FIRST_MS -> 5
        else -> null
    }

    /** How long until something happens next: a heads-up, or the time running out. */
    fun nextEventMs(remainingMs: Long): Long = when {
        remainingMs > FIRST_MS -> remainingMs - FIRST_MS
        remainingMs > LAST_MS -> remainingMs - LAST_MS
        else -> remainingMs
    }
}
