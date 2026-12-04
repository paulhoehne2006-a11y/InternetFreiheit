package com.example.internet_freiheit.data

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.internet_freiheit.data.local.db.AppDatabase
import com.example.internet_freiheit.domain.model.AccessMode
import com.example.internet_freiheit.domain.model.AppCategory
import com.example.internet_freiheit.domain.model.QuickMode
import com.example.internet_freiheit.domain.model.TamperEventType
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

    @Test
    fun existingAppRulesAndTamperLogSurviveMigrationFromVersion1To5() {
        val name = "v1-to-v5-data.db"
        helper.createDatabase(name, 1).use { db ->
            db.execSQL(
                "INSERT INTO app_rules (" +
                    "package_name, category, access_mode, weekday_start_minute, weekday_end_minute, " +
                    "weekend_start_minute, weekend_end_minute, daily_limit_minutes, always_allowed, internet_blocked, updated_at" +
                    ") VALUES ('com.example.game', 'GAME', 'TIME_WINDOW', 900, 1080, 600, 1140, 45, 0, 1, 1700000000000)",
            )
            db.execSQL(
                "INSERT INTO tamper_log (event_type, wall_clock_ms, elapsed_realtime_ms, boot_count, details) " +
                    "VALUES ('WRONG_PIN', 1700000001000, 50000, 3, 'legacy-entry')",
            )
        }
        helper.runMigrationsAndValidate(name, 5, true).close()

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
        try {
            val rule = runBlocking { database.appRuleDao().get("com.example.game") }!!
            assertEquals("com.example.game", rule.packageName)
            assertEquals(AppCategory.GAME, rule.category)
            assertEquals(AccessMode.TIME_WINDOW, rule.accessMode)
            assertEquals(900, rule.weekdayStartMinute)
            assertEquals(1080, rule.weekdayEndMinute)
            assertEquals(600, rule.weekendStartMinute)
            assertEquals(1140, rule.weekendEndMinute)
            assertEquals(45, rule.dailyLimitMinutes)
            assertEquals(false, rule.alwaysAllowed)
            assertEquals(true, rule.internetBlocked)
            assertEquals(1700000000000L, rule.updatedAtMillis)
            assertNull(rule.weekendDailyLimitMinutes)

            val entries = runBlocking { database.tamperLogDao().getSince(0L) }
            assertEquals(1, entries.size)
            val entry = entries.single()
            assertEquals(TamperEventType.WRONG_PIN, entry.type)
            assertEquals(1700000001000L, entry.wallClockMillis)
            assertEquals(50000L, entry.elapsedRealtimeMillis)
            assertEquals(3, entry.bootCount)
            assertEquals("legacy-entry", entry.details)
        } finally {
            database.close()
        }
    }
}
