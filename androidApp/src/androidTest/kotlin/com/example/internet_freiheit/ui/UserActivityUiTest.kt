package com.example.internet_freiheit.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.internet_freiheit.ui.common.LocalUserActivityReporter
import com.example.internet_freiheit.ui.common.reportsUserActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Dialogs are separate windows: their input must still reach the parent area's inactivity lock. */
@RunWith(AndroidJUnit4::class)
class UserActivityUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun tapsInsideADialogCountAsUserActivity() {
        var reports = 0
        var confirmed = 0
        composeRule.setContent {
            CompositionLocalProvider(LocalUserActivityReporter provides { reports++ }) {
                AlertDialog(
                    onDismissRequest = {},
                    modifier = Modifier.reportsUserActivity(),
                    title = { Text("Aufgabe bearbeiten") },
                    confirmButton = { TextButton(onClick = { confirmed++ }) { Text("Speichern") } },
                )
            }
        }

        composeRule.onNodeWithText("Speichern").performClick()
        composeRule.waitForIdle()

        assertTrue("a tap in the dialog must be reported", reports > 0)
        // Reporting never consumes the input.
        assertEquals(1, confirmed)
    }
}
