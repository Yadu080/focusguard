package dev.focusguard.domain

import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class LimitRulesTest {

    private fun ms(local: String, zone: ZoneId) =
        LocalDateTime.parse(local).atZone(zone).toInstant().toEpochMilli()

    @Test fun remainingNeverGoesNegative() {
        assertEquals(60_000L, LimitRules.remainingMs(2, 60_000L))
        assertEquals(0L, LimitRules.remainingMs(2, 500_000L))
    }

    @Test fun dayRunsFromLocalMidnightToTheNext() {
        val zone = ZoneId.of("Asia/Kolkata")
        val now = ms("2026-12-12T23:59:59", zone)
        assertEquals(ms("2026-12-12T00:00:00", zone), LimitRules.dayStartMs(now, zone))
        assertEquals(ms("2026-12-13T00:00:00", zone), LimitRules.nextResetMs(now, zone))
    }

    @Test fun daylightSavingDayIsTwentyThreeHoursLong() {
        val zone = ZoneId.of("Europe/London")
        val now = ms("2026-03-29T12:00:00", zone)
        val hours = (LimitRules.nextResetMs(now, zone) - LimitRules.dayStartMs(now, zone)) / 3_600_000L
        assertEquals(23L, hours)
    }
}
