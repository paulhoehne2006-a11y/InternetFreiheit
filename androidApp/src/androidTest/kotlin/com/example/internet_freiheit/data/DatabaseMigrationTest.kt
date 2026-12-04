package com.example.internet_freiheit.data

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.internet_freiheit.data.local.db.AppDatabase
import com.example.internet_freiheit.domain.model.QuickMode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Data of every earlier app version must survive the update to the current schema. */
@RunWith(AndroidJUnit4::class)
class DatabaseMigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    @Test
    fun migratesFromEveryVersionToTheLatest() {
        for (from in 1..4) {
            val name = "migration-$from.db"
            helper.createDatabase(name, from).close()
            helper.runMigrationsAndValidate(name, 5, true).close()
        }
    }

    @Test
    fun quickModeStateKeepsItsValuesAcrossVersion4To5() {
        val name = "quick-mode.db"
        helper.createDatabase(name, 4).use { db ->
            db.execSQL(
                "INSERT INTO quick_mode_states (mode, is_active, schedule_start_minute, schedule_end_minute, schedule_enabled, updated_at) " +
                    "VALUES ('BEDTIME', 0, 1230, 420, 1, 42)",
            )
        }
        helper.runMigrationsAndValidate(name, 5, true).close()

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
        try {
            val state = runBlocking { database.quickModeStateDao().get(QuickMode.BEDTIME) }!!
            assertEquals(1230, state.scheduleStartMinute)
            assertEquals(true, state.isScheduleEnabled)
            assertNull(state.scheduleSkippedEpochDay)
        } finally {
            database.close()
        }
    }
}
