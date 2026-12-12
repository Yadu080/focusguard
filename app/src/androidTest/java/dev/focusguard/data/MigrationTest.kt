package dev.focusguard.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Limits set with the first version must survive the update. */
class MigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), FocusDatabase::class.java)

    @Test fun version1LimitsSurviveTheUpdate() {
        helper.createDatabase(NAME, 1).use {
            it.execSQL(
                "INSERT INTO app_limit (package_name, limit_minutes, enabled, created_at, updated_at) " +
                    "VALUES ('com.example.video', 45, 1, 1, 2)",
            )
        }
        helper.runMigrationsAndValidate(NAME, 2, true).use { database ->
            database.query("SELECT limit_minutes FROM app_limit").use {
                it.moveToFirst()
                assertEquals(45, it.getInt(0))
            }
            database.query("SELECT COUNT(*) FROM schedule").use {
                it.moveToFirst()
                assertEquals(0, it.getInt(0))
            }
        }
    }

    private companion object {
        const val NAME = "migration-test"
    }
}
