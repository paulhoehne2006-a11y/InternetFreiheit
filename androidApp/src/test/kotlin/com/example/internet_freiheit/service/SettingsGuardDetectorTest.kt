package com.example.internet_freiheit.service

import android.view.accessibility.AccessibilityNodeInfo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsGuardDetectorTest {

    private class FakeNode(
        private val nodeText: CharSequence? = null,
        private val nodeDescription: CharSequence? = null,
        private val viewId: String? = null,
        private val heading: Boolean = false,
        private val children: List<FakeNode> = emptyList(),
    ) : AccessibilityNodeInfo() {
        override fun getText(): CharSequence? = nodeText
        override fun getContentDescription(): CharSequence? = nodeDescription
        override fun getViewIdResourceName(): String? = viewId
        override fun isHeading(): Boolean = heading
        override fun getChildCount(): Int = children.size
        override fun getChild(index: Int): AccessibilityNodeInfo = children[index]
    }

    private val detector = SettingsGuardDetector(ownLabels = listOf("InternetFreiheit", "Internet Freiheit"))

    @Test
    fun detectsLanguageSettingsByClassAndTitles() {
        assertTrue(
            detector.isSensitive(
                packageName = "com.android.settings",
                className = "com.android.settings.localepicker.LanguageSettingsActivity",
                eventTexts = emptyList(),
                root = null,
                windowTitle = null,
            ),
        )
        assertTrue(
            detector.isSensitive(
                packageName = "com.android.settings",
                className = "com.android.settings.SubSettings",
                eventTexts = emptyList(),
                root = null,
                windowTitle = "Sprachen",
            ),
        )
        assertTrue(
            detector.isSensitive(
                packageName = "com.android.settings",
                className = "com.android.settings.SubSettings",
                eventTexts = listOf("Languages"),
                root = null,
                windowTitle = "Settings",
            ),
        )
    }

    @Test
    fun detectsMultiUserAndGuestSettings() {
        assertTrue(
            detector.isSensitive(
                packageName = "com.android.settings",
                className = "com.android.settings.users.UserSettings",
                eventTexts = emptyList(),
                root = null,
                windowTitle = null,
            ),
        )
        assertTrue(
            detector.isSensitive(
                packageName = "com.android.settings",
                className = "com.android.settings.SubSettings",
                eventTexts = emptyList(),
                root = null,
                windowTitle = "Mehrere Nutzer",
            ),
        )
        assertTrue(
            detector.isSensitive(
                packageName = "com.android.settings",
                className = "com.android.settings.SubSettings",
                eventTexts = listOf("Guest"),
                root = null,
                windowTitle = null,
            ),
        )
        assertTrue(
            detector.isSensitive(
                packageName = "com.android.settings",
                className = "com.android.settings.SubSettings",
                eventTexts = emptyList(),
                root = FakeNode(
                    viewId = "com.android.settings:id/action_bar",
                    children = listOf(FakeNode(nodeText = "Gast")),
                ),
                windowTitle = "Einstellungen",
            ),
        )
    }

    @Test
    fun alwaysGuardsSamsungDeviceCare() {
        assertTrue(
            detector.isSensitive(
                packageName = "com.samsung.android.lool",
                className = "com.samsung.android.sm.score.ui.ScoreBoardActivity",
                eventTexts = emptyList(),
                root = null,
                windowTitle = "Akku & Speicher",
            ),
        )
        assertTrue(
            detector.isSensitive(
                packageName = "com.android.settings",
                className = "com.samsung.android.lool.MainActivity",
                eventTexts = emptyList(),
                root = null,
                windowTitle = null,
            ),
        )
    }

    @Test
    fun detectsForceStopOnlyForOwnApp() {
        val ownAppInfoScreen = FakeNode(
            children = listOf(
                FakeNode(viewId = "com.android.settings:id/header_title", nodeText = "InternetFreiheit", heading = true),
                FakeNode(nodeText = "Stopp erzwingen"),
            ),
        )
        assertTrue(
            detector.isSensitive(
                packageName = "com.android.settings",
                className = "com.android.settings.applications.InstalledAppDetails",
                eventTexts = emptyList(),
                root = ownAppInfoScreen,
                windowTitle = "App-Info",
            ),
        )

        val otherAppInfoScreen = FakeNode(
            children = listOf(
                FakeNode(viewId = "com.android.settings:id/header_title", nodeText = "Taschenrechner", heading = true),
                FakeNode(nodeText = "Stopp erzwingen"),
            ),
        )
        assertFalse(
            detector.isSensitive(
                packageName = "com.android.settings",
                className = "com.android.settings.applications.InstalledAppDetails",
                eventTexts = emptyList(),
                root = otherAppInfoScreen,
                windowTitle = "App-Info",
            ),
        )
    }

    @Test
    fun matchesSensitiveTitlesByTokenBoundaryNotInsideWords() {
        // Standalone token or phrase inside a longer title matches.
        assertTrue(
            detector.isSensitive(
                packageName = "com.android.settings",
                className = "com.android.settings.SubSettings",
                eventTexts = emptyList(),
                root = null,
                windowTitle = "System-Sprachen & Eingabe",
            ),
        )
        assertTrue(
            detector.isSensitive(
                packageName = "com.android.settings",
                className = "com.android.settings.SubSettings",
                eventTexts = emptyList(),
                root = null,
                windowTitle = "Firmen-VPN verwalten",
            ),
        )

        // Substring embedded inside another word must NOT trigger a false positive.
        assertFalse(
            detector.isSensitive(
                packageName = "com.android.settings",
                className = "com.android.settings.SubSettings",
                eventTexts = emptyList(),
                root = null,
                windowTitle = "Gastgeber-Einstellungen",
            ),
        )
        assertFalse(
            detector.isSensitive(
                packageName = "com.android.settings",
                className = "com.android.settings.SubSettings",
                eventTexts = emptyList(),
                root = null,
                windowTitle = "SuperVPNs",
            ),
        )
        assertFalse(
            detector.isSensitive(
                packageName = "com.android.settings",
                className = "com.android.settings.SubSettings",
                eventTexts = emptyList(),
                root = null,
                windowTitle = "Fremdsprachenlernen",
            ),
        )
    }

    @Test
    fun distinguishesOwnAppInHeaderWithActionFromHarmlessScreen() {
        // Own app name shown in a benign settings list without destructive actions stays allowed.
        val ownAppHarmlessScreen = FakeNode(
            children = listOf(
                FakeNode(viewId = "com.android.settings:id/collapsing_toolbar", nodeText = "InternetFreiheit", heading = true),
                FakeNode(nodeText = "Version 1.2.0"),
                FakeNode(nodeText = "Lizenzen"),
            ),
        )
        assertFalse(
            detector.isSensitive(
                packageName = "com.android.settings",
                className = "com.android.settings.SubSettings",
                eventTexts = emptyList(),
                root = ownAppHarmlessScreen,
                windowTitle = "App-Details",
            ),
        )

        // In the package installer, merely mentioning our own app is already sensitive.
        assertTrue(
            detector.isSensitive(
                packageName = "com.google.android.packageinstaller",
                className = "com.android.packageinstaller.UninstallerActivity",
                eventTexts = emptyList(),
                root = ownAppHarmlessScreen,
                windowTitle = "App entfernen",
            ),
        )

        // Completely unrelated harmless settings screen (e.g. Display / Sound).
        val displayScreen = FakeNode(
            children = listOf(
                FakeNode(viewId = "com.android.settings:id/toolbar", nodeText = "Display", heading = true),
                FakeNode(nodeText = "Helligkeit"),
                FakeNode(nodeText = "Dunkles Design"),
            ),
        )
        assertFalse(
            detector.isSensitive(
                packageName = "com.android.settings",
                className = "com.android.settings.DisplaySettings",
                eventTexts = listOf("Display"),
                root = displayScreen,
                windowTitle = "Display",
            ),
        )
    }
}
