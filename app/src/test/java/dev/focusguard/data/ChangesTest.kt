package dev.focusguard.data

import dev.focusguard.domain.Schedule
import dev.focusguard.domain.StrictRules
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Strict mode: what tightens happens at once, what loosens waits. */
class ChangesTest {

    private val limits = FakeLimits()
    private val schedules = FakeSchedules()
    private val pending = FakePending()
    private var strict = true
    private var boot = 1
    private var now = 1_000L
    private val released = mutableListOf<String?>()

    private val changes = Changes(
        limits = limits,
        repository = LimitRepository(limits) {},
        schedules = schedules,
        pending = pending,
        strict = { strict },
        turnStrictOff = { strict = false },
        release = { released += it },
        boot = { boot },
        sinceBootMs = { now },
        notify = {},
    )

    @Test fun tighteningHappensAtOnceAndRaisingWaits() = runBlocking {
        assertTrue(changes.setLimit("app", 30))
        assertTrue(changes.setLimit("app", 20))
        assertFalse(changes.setLimit("app", 60))
        assertEquals(20, limits.rows.getValue("app").limitMinutes)

        val change = pending.rows.values.single()
        assertFalse(changes.apply(change))
        now += StrictRules.WAIT_MS
        assertTrue(changes.apply(change))
        assertEquals(60, limits.rows.getValue("app").limitMinutes)
        assertTrue(pending.rows.isEmpty())
        assertTrue("app" in released)
    }

    @Test fun askingAgainKeepsTheSameCountdown() = runBlocking {
        changes.setLimit("app", 30)
        changes.setLimit("app", 60)
        now += StrictRules.WAIT_MS
        assertFalse(changes.setLimit("app", 60))
        assertTrue(changes.apply(pending.rows.values.single()))
    }

    @Test fun removingAndPausingWaitButResumingDoesNot() = runBlocking {
        changes.setLimit("app", 30)
        assertFalse(changes.removeLimit("app"))
        assertFalse(changes.setLimitEnabled("app", false))
        // The newer wish replaced the older one.
        assertEquals(listOf(Changes.Kind.LIMIT_OFF.name), pending.rows.values.map { it.kind })
        assertTrue(changes.setLimitEnabled("app", true))
        assertTrue(pending.rows.isEmpty())
        assertTrue(limits.rows.getValue("app").enabled)
    }

    @Test fun aRestartStartsTheWaitAgainAndOldOnesLapse() = runBlocking {
        changes.setLimit("app", 30)
        changes.removeLimit("app")
        boot = 2
        now = 5_000
        changes.tidy()
        val restarted = pending.rows.values.single()
        assertEquals(2, restarted.boot)
        assertEquals(5_000, restarted.requestedAt)

        now += StrictRules.WAIT_MS + StrictRules.READY_MS + 1
        changes.tidy()
        assertTrue(pending.rows.isEmpty())
        assertEquals(30, limits.rows.getValue("app").limitMinutes)
    }

    @Test fun looseningAScheduleWaitsAndKeepsItsNameAndApps() = runBlocking {
        val night = Schedule(
            name = "Night, | focus", startMinute = 1260, endMinute = 420, days = 127, allowOnly = false,
            apps = setOf("a", "b"),
        )
        assertTrue(changes.saveSchedule(night))
        val saved = schedules.rows.values.single().toSchedule()
        assertFalse(changes.saveSchedule(saved.copy(apps = setOf("a"), name = "Shorter")))
        assertEquals(setOf("a", "b"), schedules.rows.values.single().toSchedule().apps)

        now += StrictRules.WAIT_MS
        assertTrue(changes.apply(pending.rows.values.single()))
        assertEquals(saved.copy(apps = setOf("a"), name = "Shorter"), schedules.rows.values.single().toSchedule())
    }

    @Test fun leavingStrictModeWaitsAndThenReleasesEverything() = runBlocking {
        assertFalse(changes.requestStrictOff())
        assertTrue(strict)
        now += StrictRules.WAIT_MS
        assertTrue(changes.apply(pending.rows.values.single()))
        assertFalse(strict)
        assertNull(released.single())
    }

    @Test fun withoutStrictModeNothingWaits() = runBlocking {
        strict = false
        changes.setLimit("app", 30)
        assertTrue(changes.setLimit("app", 300))
        assertTrue(changes.removeLimit("app"))
        assertTrue(limits.rows.isEmpty())
    }

    private class FakeLimits : LimitDao {
        val rows = LinkedHashMap<String, AppLimit>()
        override fun observeAll(): Flow<List<AppLimit>> = flowOf(rows.values.toList())
        override fun enabledNow() = rows.values.filter { it.enabled }
        override suspend fun find(packageName: String) = rows[packageName]
        override suspend fun upsert(limit: AppLimit) {
            rows[limit.packageName] = limit
        }

        override suspend fun delete(packageName: String) {
            rows.remove(packageName)
        }
    }

    private class FakeSchedules : ScheduleDao {
        val rows = LinkedHashMap<Long, ScheduleRow>()
        override fun observeAll(): Flow<List<ScheduleRow>> = flowOf(rows.values.toList())
        override fun enabledNow() = rows.values.filter { it.enabled }
        override suspend fun find(id: Long) = rows[id]
        override suspend fun upsert(row: ScheduleRow): Long {
            val id = if (row.id == 0L) rows.size + 1L else row.id
            rows[id] = row.copy(id = id)
            return id
        }

        override suspend fun delete(id: Long) {
            rows.remove(id)
        }
    }

    private class FakePending : PendingDao {
        val rows = LinkedHashMap<Long, PendingChange>()
        private var next = 0L
        override fun observeAll(): Flow<List<PendingChange>> = flowOf(rows.values.toList())
        override suspend fun all() = rows.values.toList()
        override suspend fun upsert(change: PendingChange) {
            val id = if (change.id == 0L) ++next else change.id
            rows[id] = change.copy(id = id)
        }

        override suspend fun delete(id: Long) {
            rows.remove(id)
        }
    }
}
