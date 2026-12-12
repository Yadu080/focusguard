package dev.focusguard.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LimitRepositoryTest {

    private lateinit var database: FocusDatabase
    private lateinit var repository: LimitRepository
    private var changes = 0

    @Before fun open() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        database = Room.inMemoryDatabaseBuilder(context, FocusDatabase::class.java).build()
        repository = LimitRepository(database.limits()) { changes++ }
    }

    @After fun close() = database.close()

    @Test fun savesEditsAndRemovesALimit() = runBlocking {
        repository.set("app.one", 30, nowMs = 100)
        repository.set("app.one", 45, nowMs = 200)

        assertEquals(listOf(AppLimit("app.one", 45, true, 100, 200)), repository.limits.first())
        assertEquals(1, database.limits().enabledNow().size)

        repository.remove("app.one")
        assertEquals(emptyList<AppLimit>(), repository.limits.first())
        assertEquals(3, changes)
    }

    @Test fun pausedLimitIsKeptButNotEnforced() = runBlocking {
        repository.set("app.one", 30, nowMs = 100)
        repository.setEnabled("app.one", false, nowMs = 200)

        assertEquals(listOf(AppLimit("app.one", 30, false, 100, 200)), repository.limits.first())
        assertEquals(0, database.limits().enabledNow().size)
    }

    @Test fun rejectsALimitOutsideOneMinuteToOneDay() {
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repository.set("app.one", 0) }
        }
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repository.set("app.one", 1441) }
        }
    }
}
