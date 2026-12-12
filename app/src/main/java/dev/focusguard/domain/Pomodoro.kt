package dev.focusguard.domain

/** How long to focus, how long to rest, and how many times. */
data class FocusPlan(val focusMinutes: Int = 25, val breakMinutes: Int = 5, val rounds: Int = 4) {

    fun encode() = "$focusMinutes,$breakMinutes,$rounds"

    companion object {
        val presets = listOf(FocusPlan(25, 5, 4), FocusPlan(50, 10, 3), FocusPlan(90, 20, 2))

        fun decode(text: String): FocusPlan? = runCatching {
            val (focus, rest, rounds) = text.trim().split(",").map(String::toInt)
            FocusPlan(focus, rest, rounds)
        }.getOrNull()
    }
}

enum class Phase { FOCUS, BREAK }

/**
 * A running or paused session: which phase and round, and when that phase ends. While paused,
 * [pausedLeftMs] holds the time still to go and [endsAtMs] means nothing.
 */
data class FocusSession(
    val plan: FocusPlan,
    val phase: Phase,
    val round: Int,
    val endsAtMs: Long,
    val pausedLeftMs: Long? = null,
) {
    val paused: Boolean get() = pausedLeftMs != null

    fun leftMs(nowMs: Long): Long = pausedLeftMs ?: (endsAtMs - nowMs).coerceIn(0L, phaseMs)

    /** A focus round is running right now: not a break, not paused, not over. */
    fun focusing(nowMs: Long): Boolean = phase == Phase.FOCUS && !paused && nowMs < endsAtMs

    val phaseMs: Long
        get() = (if (phase == Phase.FOCUS) plan.focusMinutes else plan.breakMinutes) * 60_000L

    fun encode() = "${plan.encode()};$phase;$round;$endsAtMs" + (pausedLeftMs?.let { ";$it" } ?: "")

    companion object {
        fun decode(text: String): FocusSession? = runCatching {
            val parts = text.trim().split(";")
            require(parts.size in 4..5)
            FocusSession(
                FocusPlan.decode(parts[0])!!, Phase.valueOf(parts[1]), parts[2].toInt(), parts[3].toLong(),
                parts.getOrNull(4)?.toLong(),
            )
        }.getOrNull()
    }
}

object Pomodoro {

    fun start(plan: FocusPlan, nowMs: Long) =
        FocusSession(plan, Phase.FOCUS, 1, nowMs + plan.focusMinutes * 60_000L)

    fun pause(session: FocusSession, nowMs: Long): FocusSession =
        if (session.paused) session else session.copy(pausedLeftMs = session.leftMs(nowMs))

    fun resume(session: FocusSession, nowMs: Long): FocusSession {
        val left = session.pausedLeftMs ?: return session
        return session.copy(endsAtMs = nowMs + left, pausedLeftMs = null)
    }

    /** What follows the current phase, or null once the last focus round is done. */
    fun next(session: FocusSession, nowMs: Long): FocusSession? = when (session.phase) {
        Phase.FOCUS ->
            if (session.round >= session.plan.rounds) null
            else session.copy(phase = Phase.BREAK, endsAtMs = nowMs + session.plan.breakMinutes * 60_000L)

        Phase.BREAK -> session.copy(
            phase = Phase.FOCUS,
            round = session.round + 1,
            endsAtMs = nowMs + session.plan.focusMinutes * 60_000L,
        )
    }
}
