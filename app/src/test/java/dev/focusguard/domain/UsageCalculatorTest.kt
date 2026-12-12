package dev.focusguard.domain

import dev.focusguard.domain.UsageEvent.Type.PAUSED
import dev.focusguard.domain.UsageEvent.Type.RESUMED
import dev.focusguard.domain.UsageEvent.Type.SHUTDOWN
import dev.focusguard.domain.UsageEvent.Type.STARTUP
import dev.focusguard.domain.UsageEvent.Type.STOPPED
import org.junit.Assert.assertEquals
import org.junit.Test

class UsageCalculatorTest {

    private val app = "com.example.video"

    private fun s(seconds: Int) = seconds * 1_000L

    private fun event(type: UsageEvent.Type, atSeconds: Int, screen: String = "Main", pkg: String = app) =
        UsageEvent(type, s(atSeconds), pkg, screen)

    private fun usage(vararg events: UsageEvent, from: Int = 0, to: Int = 1_000) =
        UsageCalculator.usage(events.toList(), app, s(from), s(to))

    @Test fun ordinarySessionEndsAtThePause() {
        val result = usage(event(RESUMED, 10), event(PAUSED, 70), event(STOPPED, 71))
        assertEquals(AppUsage(s(60), visible = false), result)
    }

    @Test fun otherAppsAreIgnored() {
        val result = usage(
            event(RESUMED, 10, pkg = "other"), event(RESUMED, 20), event(PAUSED, 30),
            event(STOPPED, 31), event(PAUSED, 40, pkg = "other"),
        )
        assertEquals(s(10), result.usedMs)
    }

    @Test fun appStillOpenCountsUpToNow() {
        assertEquals(AppUsage(s(90), visible = true, resumed = true), usage(event(RESUMED, 10), to = 100))
    }

    @Test fun pictureInPictureCountsUntilStopped() {
        val result = usage(event(RESUMED, 10), event(PAUSED, 20), event(STOPPED, 320))
        assertEquals(AppUsage(s(310), visible = false), result)
    }

    @Test fun pictureInPictureStillOpenIsVisible() {
        val result = usage(event(RESUMED, 10), event(PAUSED, 20), to = 200)
        assertEquals(AppUsage(s(190), visible = true), result)
    }

    @Test fun justPausedIsNotYetCalledVisible() {
        val result = usage(event(RESUMED, 10), event(PAUSED, 20), to = 25)
        assertEquals(AppUsage(s(10), visible = false), result)
    }

    @Test fun movingBetweenScreensOfOneAppIsNotCountedTwice() {
        val result = usage(
            event(RESUMED, 10, "A"), event(PAUSED, 40, "A"), event(RESUMED, 40, "B"),
            event(STOPPED, 41, "A"), event(PAUSED, 70, "B"), event(STOPPED, 71, "B"),
        )
        assertEquals(s(60), result.usedMs)
    }

    @Test fun stopOfAReplacedCopyDoesNotEndTheNewOne() {
        val result = usage(
            event(RESUMED, 10), event(PAUSED, 40), event(RESUMED, 40), event(STOPPED, 41), to = 100,
        )
        assertEquals(AppUsage(s(90), visible = true, resumed = true), result)
    }

    @Test fun stopWithoutAPauseStillEndsTheSession() {
        val result = usage(event(RESUMED, 10), event(STOPPED, 40), to = 500)
        assertEquals(AppUsage(s(30), visible = false), result)
    }

    @Test fun sessionAcrossMidnightCountsOnlyTodaysPart() {
        val result = usage(event(RESUMED, 50), event(PAUSED, 130), event(STOPPED, 131), from = 100)
        assertEquals(s(30), result.usedMs)
    }

    @Test fun sessionFromYesterdayCountsNothing() {
        val result = usage(event(RESUMED, 10), event(PAUSED, 50), event(STOPPED, 51), from = 100)
        assertEquals(0L, result.usedMs)
    }

    @Test fun shutdownEndsTheSession() {
        val result = usage(event(RESUMED, 10), event(SHUTDOWN, 40), event(STARTUP, 400))
        assertEquals(AppUsage(s(30), visible = false), result)
    }

    @Test fun powerLossCountsUpToTheLastEvent() {
        val result = usage(event(RESUMED, 10), event(RESUMED, 25, pkg = "other"), event(STARTUP, 900))
        assertEquals(s(15), result.usedMs)
    }

    @Test fun noEventsMeansNoUsage() {
        assertEquals(AppUsage(0L, visible = false), usage())
    }

    @Test fun totalsCountEveryAppAndCloseThemAtShutdown() {
        val events = listOf(
            event(RESUMED, 10), event(PAUSED, 40), event(STOPPED, 41),
            event(RESUMED, 50, pkg = "other"), UsageEvent(SHUTDOWN, s(80)),
            event(RESUMED, 995, pkg = "never.ran"), event(PAUSED, 995, pkg = "never.ran"),
        )
        assertEquals(mapOf(app to s(30), "other" to s(30)), UsageCalculator.totals(events, 0, s(1_000)))
    }
}
