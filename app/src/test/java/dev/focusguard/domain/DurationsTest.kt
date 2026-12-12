package dev.focusguard.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class DurationsTest {

    @Test fun formatsMinutesAndHours() {
        assertEquals("0m", Durations.format(0))
        assertEquals("45m", Durations.format(45))
        assertEquals("2h", Durations.format(120))
        assertEquals("1h 05m", Durations.format(65))
    }

    @Test fun usedRoundsDownAndLeftRoundsUp() {
        assertEquals(1L, Durations.usedMinutes(119_000))
        assertEquals(2L, Durations.leftMinutes(61_000))
        assertEquals(0L, Durations.leftMinutes(0))
    }

    @Test fun editorStepsStayInRange() {
        assertEquals(5, Durations.stepUp(4))
        assertEquals(35, Durations.stepUp(30))
        assertEquals(135, Durations.stepUp(120))
        assertEquals(1440, Durations.stepUp(1440))
        assertEquals(4, Durations.stepDown(5))
        assertEquals(25, Durations.stepDown(30))
        assertEquals(1, Durations.stepDown(1))
    }
}
