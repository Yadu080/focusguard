package dev.focusguard.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FocusTest {

    private val plan = FocusPlan(focusMinutes = 25, breakMinutes = 5, rounds = 2)

    @Test fun roundsAlternateWithBreaksAndThenFinish() {
        val first = Pomodoro.start(plan, 0)
        assertEquals(25 * 60_000L, first.endsAtMs)

        val rest = Pomodoro.next(first, first.endsAtMs)!!
        assertEquals(Phase.BREAK, rest.phase)

        val second = Pomodoro.next(rest, rest.endsAtMs)!!
        assertEquals(Phase.FOCUS, second.phase)
        assertEquals(2, second.round)
        assertNull(Pomodoro.next(second, second.endsAtMs))
    }

    @Test fun sessionSurvivesBeingSaved() {
        val session = Pomodoro.start(plan, 1_000)
        assertEquals(session, FocusSession.decode(session.encode()))
        assertNull(FocusSession.decode("nonsense"))
    }

    @Test fun warningsAtFiveAndOneMinute() {
        assertNull(Warnings.level(6 * 60_000L))
        assertEquals(5, Warnings.level(5 * 60_000L))
        assertEquals(1, Warnings.level(30_000L))
        assertNull(Warnings.level(0))
        assertEquals(5 * 60_000L, Warnings.nextEventMs(10 * 60_000L))
        assertEquals(2 * 60_000L, Warnings.nextEventMs(3 * 60_000L))
        assertEquals(20_000L, Warnings.nextEventMs(20_000L))
    }

    @Test fun roundsAddUpByDay() {
        var days = FocusLog.addRound(emptyList(), 100, 25)
        days = FocusLog.addRound(days, 100, 25)
        assertEquals(listOf(FocusDay(100, 50, 2)), FocusLog.parse(FocusLog.format(days)))
    }

    @Test fun streakSurvivesUntilAWholeDayIsMissed() {
        val days = listOf(FocusDay(98, 25, 1), FocusDay(99, 25, 1), FocusDay(100, 25, 1))
        assertEquals(3, FocusLog.streak(days, 100))
        assertEquals(3, FocusLog.streak(days, 101))
        assertEquals(0, FocusLog.streak(days, 102))
    }

    @Test fun sproutGrowsWithFocusedTime() {
        assertEquals(0, FocusLog.stage(0))
        assertEquals(1, FocusLog.stage(25))
        assertEquals(4, FocusLog.stage(9_999))
    }

    @Test fun pausingKeepsTheTimeLeftAndResumingCarriesOn() {
        val session = Pomodoro.start(plan, 0)
        val paused = Pomodoro.pause(session, 60_000)
        assertEquals(24 * 60_000L, paused.leftMs(999_999))
        assertEquals(false, paused.focusing(60_000))
        assertEquals(paused, FocusSession.decode(paused.encode()))

        val resumed = Pomodoro.resume(paused, 500_000)
        assertEquals(500_000 + 24 * 60_000L, resumed.endsAtMs)
        assertEquals(true, resumed.focusing(500_000))
    }
}
