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
    ): Boolean = isSensitive(
        packageName = packageName,
        className = event.className?.toString().orEmpty(),
        eventTexts = event.text.map { it.toString() },
        root = root,
        windowTitle = windowTitle,
    )

    fun isSensitive(
        packageName: String,
        className: String,
        eventTexts: List<String>,
        root: AccessibilityNodeInfo?,
        windowTitle: CharSequence?,
    ): Boolean {
        if (packageName in ALWAYS_SENSITIVE_PACKAGES) return true

        if (SENSITIVE_CLASS_HINTS.any { className.contains(it, ignoreCase = true) }) return true

        val titles = buildList {
            windowTitle?.toString()?.let(::add)
            addAll(eventTexts)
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
        if (normalized.isEmpty()) return false
        return SENSITIVE_TITLE_PATTERNS.any { it.matcher(normalized).find() }
    }

    companion object {
        private const val SAMSUNG_DEVICE_CARE_PACKAGE = "com.samsung.android.lool"

        val SETTINGS_PACKAGES = setOf(
            "com.android.settings",
            "com.google.android.permissioncontroller",
            "com.android.permissioncontroller",
            SAMSUNG_DEVICE_CARE_PACKAGE,
        )

        val INSTALLER_PACKAGES = setOf(
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
        )

        /** Consent dialogs of other VPN apps would silently replace the internet filter. */
        val VPN_DIALOG_PACKAGES = setOf("com.android.vpndialogs")

        val GUARDED_PACKAGES: Set<String> = SETTINGS_PACKAGES + INSTALLER_PACKAGES + VPN_DIALOG_PACKAGES

        private val ALWAYS_SENSITIVE_PACKAGES: Set<String> = VPN_DIALOG_PACKAGES + SAMSUNG_DEVICE_CARE_PACKAGE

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
            "LanguageSettings",
            "LocalePicker",
            "UserSettings",
            "MultiUser",
            "PrivateDns",
            "AppNotificationSettings",
            "BatteryOptimization",
            "HighPower",
            SAMSUNG_DEVICE_CARE_PACKAGE,
        )

        private val SENSITIVE_TITLES = listOf(
            "Entwickleroptionen", "Developer options",
            "Datum und Uhrzeit", "Datum & Uhrzeit", "Date & time", "Date and time",
            "VPN",
            "Privates DNS", "Private DNS",
            "Geräteadministratoren", "Apps zur Geräteverwaltung", "Geräteadministrator-Apps",
            "Device admin apps", "Device administrators",
            "Bedienungshilfen", "Barrierefreiheit", "Eingabehilfe", "Accessibility",
            "Nutzungsdatenzugriff", "Zugriff auf Nutzungsdaten", "Usage access",
            "Über anderen Apps einblenden", "Display over other apps",
            "Optionen zum Zurücksetzen", "Zurücksetzen", "Reset options",
            "Sprachen", "Languages",
            "Mehrere Nutzer", "Multiple users",
            "Gast", "Guest",
            "Akkuoptimierung", "Battery optimization",
            "Gerätewartung", "Device care",
        )

        private val SENSITIVE_TITLE_PATTERNS = SENSITIVE_TITLES.map(::phrasePattern)

        private val ACTION_PATTERNS = listOf(
            "Deinstallieren", "Uninstall",
            "Beenden erzwingen", "Stoppen erzwingen", "Stopp erzwingen", "Force stop",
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
