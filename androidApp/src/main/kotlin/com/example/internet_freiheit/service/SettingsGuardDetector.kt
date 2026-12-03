package com.example.internet_freiheit.service

import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.regex.Pattern

/**
 * Heuristics that recognize system screens which could be used to disable or remove the protection:
 * app info / uninstall of this app, device admin, accessibility, VPN, developer options,
 * date & time, usage access and reset options.
 */
class SettingsGuardDetector(
    ownLabels: Collection<String>,
) {
    private val ownLabelPatterns = ownLabels.filter { it.isNotBlank() }.map(::phrasePattern)

    fun isSensitive(
        packageName: String,
        event: AccessibilityEvent,
        root: AccessibilityNodeInfo?,
        windowTitle: CharSequence?,
    ): Boolean {
        if (packageName in VPN_DIALOG_PACKAGES) return true

        val className = event.className?.toString().orEmpty()
        if (SENSITIVE_CLASS_HINTS.any { className.contains(it, ignoreCase = true) }) return true

        val titles = buildList {
            windowTitle?.toString()?.let(::add)
            event.text.forEach { add(it.toString()) }
        }.toMutableList()

        val texts = ArrayList<String>()
        if (root != null) collect(root, depth = 0, inToolbar = false, titles = titles, texts = texts)

        if (titles.any(::isSensitiveTitle)) return true

        val mentionsThisApp = texts.any { text -> ownLabelPatterns.any { it.matcher(text).find() } }
        if (!mentionsThisApp) return false
        if (packageName in INSTALLER_PACKAGES) return true
        return texts.any { text -> ACTION_PATTERNS.any { it.matcher(text).find() } }
    }

    private fun collect(
        node: AccessibilityNodeInfo,
        depth: Int,
        inToolbar: Boolean,
        titles: MutableList<String>,
        texts: MutableList<String>,
    ) {
        if (depth > MAX_DEPTH || texts.size > MAX_TEXTS) return
        val viewId = node.viewIdResourceName.orEmpty()
        val toolbar = inToolbar || TOOLBAR_ID_HINTS.any { viewId.contains(it, ignoreCase = true) }
        node.text?.toString()?.takeIf { it.isNotBlank() }?.let { text ->
            texts += text
            if (toolbar || node.isHeading) titles += text
        }
        node.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let { description ->
            texts += description
            if (toolbar) titles += description
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collect(child, depth + 1, toolbar, titles, texts)
        }
    }

    private fun isSensitiveTitle(title: String): Boolean {
        val normalized = title.trim()
        return SENSITIVE_TITLES.any { normalized.equals(it, ignoreCase = true) }
    }

    companion object {
        val SETTINGS_PACKAGES = setOf(
            "com.android.settings",
            "com.google.android.permissioncontroller",
            "com.android.permissioncontroller",
        )

        val INSTALLER_PACKAGES = setOf(
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
        )

        /** Consent dialogs of other VPN apps would silently replace the internet filter. */
        val VPN_DIALOG_PACKAGES = setOf("com.android.vpndialogs")

        val GUARDED_PACKAGES: Set<String> = SETTINGS_PACKAGES + INSTALLER_PACKAGES + VPN_DIALOG_PACKAGES

        private const val MAX_DEPTH = 30
        private const val MAX_TEXTS = 400

        private val TOOLBAR_ID_HINTS = listOf("toolbar", "action_bar", "collapsing", "header_title", "app_bar")

        private val SENSITIVE_CLASS_HINTS = listOf(
            "DeviceAdmin",
            "DevelopmentSettings",
            "DateTimeSettings",
            "VpnSettings",
            "AccessibilitySettings",
            "ToggleAccessibilityService",
            "UsageAccess",
            "ResetDashboard",
        )

        private val SENSITIVE_TITLES = listOf(
            "Entwickleroptionen", "Developer options",
            "Datum und Uhrzeit", "Datum & Uhrzeit", "Date & time", "Date and time",
            "VPN",
            "Geräteadministratoren", "Apps zur Geräteverwaltung", "Geräteadministrator-Apps",
            "Device admin apps", "Device administrators",
            "Bedienungshilfen", "Barrierefreiheit", "Eingabehilfe", "Accessibility",
            "Nutzungsdatenzugriff", "Zugriff auf Nutzungsdaten", "Usage access",
            "Über anderen Apps einblenden", "Display over other apps",
            "Optionen zum Zurücksetzen", "Zurücksetzen", "Reset options",
        )

        private val ACTION_PATTERNS = listOf(
            "Deinstallieren", "Uninstall",
            "Beenden erzwingen", "Stoppen erzwingen", "Force stop",
            "Deaktivieren", "Deactivate",
            "Ausschalten", "Turn off",
            "Verwenden", "Use",
            "Speicher leeren", "Clear storage", "Daten löschen", "Clear data",
            "Berechtigungen", "Permissions",
        ).map(::phrasePattern)

        private fun phrasePattern(phrase: String): Pattern =
            Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(phrase) + "(?![\\p{L}\\p{N}])", Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE)
    }
}
