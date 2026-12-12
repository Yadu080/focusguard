package dev.focusguard.domain

import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScheduleTest {

    private val zone = ZoneId.of("Europe/London")

    // Nine at night until seven, starting Fridays only.
    private val night = Schedule(
        name = "Night", startMinute = 21 * 60, endMinute = 7 * 60, days = 1 shl 4, allowOnly = false,
        apps = setOf("app.video"),
    )

    private fun at(day: Int, hour: Int, minute: Int = 0) =
        LocalDateTime.of(2026, 12, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    @Test fun aWindowThroughMidnightBelongsToTheDayItStarted() {
        // 11 December 2026 is a Friday.
        assertFalse(ScheduleRules.activeAt(night, at(11, 20, 59), zone))
        assertTrue(ScheduleRules.activeAt(night, at(11, 21), zone))
        assertTrue(ScheduleRules.activeAt(night, at(12, 6, 59), zone))
        assertFalse(ScheduleRules.activeAt(night, at(12, 7), zone))
        assertFalse(ScheduleRules.activeAt(night, at(12, 22), zone))
    }

    @Test fun nextChangeIsTheEndWhileOnAndTheNextStartWhileOff() {
        assertEquals(at(12, 7), ScheduleRules.nextChange(night, at(11, 23), zone))
        assertEquals(at(18, 21), ScheduleRules.nextChange(night, at(12, 8), zone))
        assertNull(ScheduleRules.nextChange(night.copy(days = 0), at(12, 8), zone))
    }

    @Test fun equalStartAndEndCoversTheWholeDay() {
        val saturday = night.copy(startMinute = 0, endMinute = 0, days = 1 shl 5)
        assertTrue(ScheduleRules.activeAt(saturday, at(12, 0), zone))
        assertTrue(ScheduleRules.activeAt(saturday, at(12, 23, 59), zone))
        assertFalse(ScheduleRules.activeAt(saturday, at(13, 0), zone))
        assertEquals(at(13, 0), ScheduleRules.nextChange(saturday, at(12, 12), zone))
    }

    @Test fun blockListClosesItsAppsAndAllowListClosesTheRest() {
        val now = at(11, 22)
        assertEquals(night, ScheduleRules.blocking(listOf(night), "app.video", now, zone))
        assertNull(ScheduleRules.blocking(listOf(night), "app.study", now, zone))

        val study = night.copy(allowOnly = true, apps = setOf("app.study"))
        assertNull(ScheduleRules.blocking(listOf(study), "app.study", now, zone))
        assertEquals(study, ScheduleRules.blocking(listOf(study), "app.video", now, zone))
    }

    @Test fun onlyLooseningEditsAreLoosening() {
        assertFalse(ScheduleRules.loosens(night, night.copy(startMinute = 20 * 60)))
        assertFalse(ScheduleRules.loosens(night, night.copy(apps = night.apps + "app.social")))
        assertFalse(ScheduleRules.loosens(night, night.copy(days = ScheduleRules.EVERY_DAY)))
        assertTrue(ScheduleRules.loosens(night, night.copy(endMinute = 6 * 60)))
        assertTrue(ScheduleRules.loosens(night, night.copy(apps = emptySet())))
        assertTrue(ScheduleRules.loosens(night, night.copy(enabled = false)))
        assertTrue(ScheduleRules.loosens(night, null))
        assertFalse(ScheduleRules.loosens(night.copy(enabled = false), null))

        val study = night.copy(allowOnly = true, apps = setOf("app.study"))
        assertTrue(ScheduleRules.loosens(study, study.copy(apps = study.apps + "app.video")))
        assertFalse(ScheduleRules.loosens(study, study.copy(apps = emptySet())))
    }

    @Test fun strictWaitLastsTenMinutesAndThenLapses() {
        assertEquals(StrictRules.WAIT_MS, StrictRules.remainingMs(1_000, 1_000))
        assertEquals(0, StrictRules.remainingMs(1_000, 1_000 + StrictRules.WAIT_MS))
        assertFalse(StrictRules.expired(0, StrictRules.WAIT_MS + 1))
        assertTrue(StrictRules.expired(0, StrictRules.WAIT_MS + StrictRules.READY_MS + 1))
    }
}
