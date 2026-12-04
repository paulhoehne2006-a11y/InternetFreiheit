package com.example.internet_freiheit.ui.setup

import com.example.internet_freiheit.domain.model.ProtectionStatus
import com.example.internet_freiheit.ui.permissions.ProtectionItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupFlowTest {

    private fun status(
        accessibility: Boolean = false,
        usage: Boolean = false,
        overlay: Boolean = false,
        optional: Boolean = false,
    ) = ProtectionStatus(
        accessibilityServiceEnabled = accessibility,
        usageAccessGranted = usage,
        deviceAdminActive = optional,
        overlayPermissionGranted = overlay,
        notificationsGranted = optional,
        batteryOptimizationIgnored = optional,
        vpnPermissionGranted = optional,
    )

    private val core = status(accessibility = true, usage = true, overlay = true)

    @Test
    fun startsWithWelcomeWithoutPin() {
        assertEquals(SetupStep.Welcome, SetupFlow.initialStep(pinConfigured = false, status = core))
    }

    @Test
    fun resumesAtFirstMissingPermission() {
        assertEquals(
            SetupStep.Permission(ProtectionItem.USAGE_ACCESS),
            SetupFlow.initialStep(pinConfigured = true, status = status(accessibility = true)),
        )
        assertEquals(SetupStep.Done, SetupFlow.initialStep(pinConfigured = true, status = status(true, true, true, optional = true)))
    }

    @Test
    fun requiredPermissionBlocksNextOptionalCanBeSkipped() {
        assertNull(SetupFlow.next(SetupStep.Permission(ProtectionItem.ACCESSIBILITY), status()))
        assertEquals(
            SetupStep.Permission(ProtectionItem.USAGE_ACCESS),
            SetupFlow.next(SetupStep.Permission(ProtectionItem.ACCESSIBILITY), status(accessibility = true)),
        )
        assertEquals(
            SetupStep.Permission(ProtectionItem.BATTERY),
            SetupFlow.next(SetupStep.Permission(ProtectionItem.NOTIFICATIONS), core),
        )
        assertEquals(SetupStep.Done, SetupFlow.next(SetupStep.Permission(ProtectionItem.entries.last()), core))
    }

    @Test
    fun backNeverReturnsToWelcome() {
        assertNull(SetupFlow.previous(SetupStep.Permission(ProtectionItem.entries.first())))
        assertNull(SetupFlow.previous(SetupStep.Welcome))
        assertEquals(SetupStep.Permission(ProtectionItem.entries.last()), SetupFlow.previous(SetupStep.Done))
    }

    @Test
    fun finishNeedsOnlyCorePermissions() {
        assertTrue(SetupFlow.canFinish(core))
        assertFalse(SetupFlow.canFinish(status(accessibility = true, usage = true)))
        assertEquals(
            listOf(ProtectionItem.NOTIFICATIONS, ProtectionItem.BATTERY, ProtectionItem.VPN, ProtectionItem.DEVICE_ADMIN),
            SetupFlow.missingOptional(core),
        )
    }

    @Test
    fun stepNumbersCoverPinAndPermissions() {
        assertEquals(1, SetupFlow.stepNumber(SetupStep.Welcome))
        assertEquals(2, SetupFlow.stepNumber(SetupStep.Permission(ProtectionItem.ACCESSIBILITY)))
        assertEquals(SetupFlow.STEP_COUNT, SetupFlow.stepNumber(SetupStep.Done))
        // The last permission is not yet the end.
        assertEquals(SetupFlow.STEP_COUNT - 1, SetupFlow.stepNumber(SetupStep.Permission(ProtectionItem.entries.last())))
    }
}
