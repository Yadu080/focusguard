package dev.focusguard.domain

/**
 * Focus rounds finished on one day, and rounds given up part way. [epochDay] counts days since 1970.
 */
data class FocusDay(val epochDay: Long, val minutes: Int, val rounds: Int, val wilted: Int = 0)

/** The history behind streaks, stats and how far Nib's sprout has grown. */
object FocusLog {

    /** Total focused minutes needed to reach each sprout stage. */
    val stageMinutes = listOf(0, 25, 150, 600, 1500)

    private const val DAYS_KEPT = 400

    fun parse(text: String): List<FocusDay> = text.lineSequence().mapNotNull { line ->
        runCatching {
            val parts = line.trim().split(",")
            FocusDay(parts[0].toLong(), parts[1].toInt(), parts[2].toInt(), parts.getOrNull(3)?.toInt() ?: 0)
        }.getOrNull()
    }.toList()

    fun format(days: List<FocusDay>): String =
        days.joinToString("\n") { "${it.epochDay},${it.minutes},${it.rounds},${it.wilted}" }

    fun addRound(days: List<FocusDay>, epochDay: Long, minutes: Int): List<FocusDay> =
        change(days, epochDay) { it.copy(minutes = it.minutes + minutes, rounds = it.rounds + 1) }

    fun addWilted(days: List<FocusDay>, epochDay: Long): List<FocusDay> =
        change(days, epochDay) { it.copy(wilted = it.wilted + 1) }

    private fun change(days: List<FocusDay>, epochDay: Long, edit: (FocusDay) -> FocusDay): List<FocusDay> {
        val day = days.firstOrNull { it.epochDay == epochDay } ?: FocusDay(epochDay, 0, 0)
        return (days.filter { it.epochDay != epochDay } + edit(day)).sortedBy { it.epochDay }.takeLast(DAYS_KEPT)
    }

    /** Days in a row with a finished round, ending today, or yesterday if today has none yet. */
    fun streak(days: List<FocusDay>, today: Long): Int {
        val active = days.filter { it.rounds > 0 }.map { it.epochDay }.toSet()
        var day = if (today in active) today else today - 1
        var count = 0
        while (day in active) {
            count++
            day--
        }
        return count
    }

    fun stage(totalMinutes: Int): Int = stageMinutes.indexOfLast { totalMinutes >= it }.coerceAtLeast(0)
}
