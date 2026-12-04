package com.example.internet_freiheit.data

import com.example.internet_freiheit.data.system.GuardStateSchema
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** Signatures stored by earlier versions must stay valid, or every update would look like tampering. */
class GuardStateSchemaTest {

    /** The guard state's signed payload exactly as version 1 built it. */
    private fun versionOnePayload(state: Map<String, Any?>): String {
        val v1Keys = listOf(
            "heartbeat_uptime", "heartbeat_boot_count", "heartbeat_wall_offset", "accessibility_enabled", "time_zone",
            "vpn_lockdown", "last_logged_boot", "clock_ref_offset", "clock_ref_boot_count", "clock_ref_elapsed",
            "pre_tamper_clock_ref_offset", "pre_tamper_clock_ref_boot_count", "pre_tamper_clock_ref_elapsed",
            "data_reset_log_pending", "data_reset_notice", "admin_disable_req_pending", "rejection_window_start",
            "rejection_boot_count", "rejection_suppressed", "break_boot_count", "break_start_elapsed",
            "break_off_elapsed", "break_start_wall", "break_off_wall",
        )
        val sb = StringBuilder("guard_state:v1").append('\n')
        for (key in v1Keys) {
            sb.append(key).append('=')
            when (val value = state[key]) {
                null -> sb.append("<absent>")
                is Boolean -> sb.append("B:").append(value)
                is Int -> sb.append("I:").append(value)
                is Long -> sb.append("L:").append(value)
                is String -> sb.append("S:").append(value.length).append(':').append(value)
            }
            sb.append('\n')
        }
        return sb.toString()
    }

    private val sampleState = mapOf<String, Any?>(
        "heartbeat_uptime" to 123_456L,
        "heartbeat_boot_count" to 7,
        "time_zone" to "Europe/Berlin",
        "accessibility_enabled" to true,
        "break_start_wall" to 1_800_000_000_000L,
    )

    @Test
    fun thePayloadOfExistingStateIsUnchanged() {
        assertEquals(versionOnePayload(sampleState), String(GuardStateSchema.payload(sampleState), Charsets.UTF_8))
    }

    @Test
    fun keysAddedLaterOnlyCountWhileTheyAreSet() {
        val withResetLogPending = sampleState + (GuardStateSchema.KEY_INTEGRITY_RESET_LOG_PENDING to true)

        assertNotEquals(versionOnePayload(sampleState), String(GuardStateSchema.payload(withResetLogPending), Charsets.UTF_8))
        val cleared = sampleState + (GuardStateSchema.KEY_INTEGRITY_RESET_LOG_PENDING to null)
        assertEquals(versionOnePayload(sampleState), String(GuardStateSchema.payload(cleared), Charsets.UTF_8))
    }
}
