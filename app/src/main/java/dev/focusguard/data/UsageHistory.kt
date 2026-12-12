package dev.focusguard.data

import java.time.LocalDate

/**
 * Android keeps detailed usage only for a few days, so finished days are saved here. Nothing is
 * scheduled for it: the guard calls this on the first app switch of a new day, and the statistics
 * screen when opened.
 */
class UsageHistory(private val usage: UsageReader, private val dao: HistoryDao) {

    fun snapshot(today: LocalDate = LocalDate.now()) {
        val last = today.toEpochDay() - 1
        val first = last - DAYS_BACK + 1
        val saved = dao.days(first, last).toSet()
        for (day in first..last) {
            if (day in saved) continue
            val totals = usage.totals(LocalDate.ofEpochDay(day)) ?: return
            dao.insert(totals.map { (packageName, usedMs) -> DailyUsage(day, packageName, usedMs) })
        }
        dao.deleteBefore(today.toEpochDay() - DAYS_KEPT)
    }

    private companion object {
        /** How far back Android's record is still likely to be complete. */
        const val DAYS_BACK = 7
        const val DAYS_KEPT = 400
    }
}
