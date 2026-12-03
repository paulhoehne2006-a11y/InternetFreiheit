package com.example.internet_freiheit.data.settings

import com.example.internet_freiheit.domain.model.ProtectionSettings
import kotlinx.serialization.Serializable

@Serializable
data class StoredProtectionSettings(
    val blockAllInternet: Boolean = false,
    val setupCompleted: Boolean = false,
    val breakReminderEnabled: Boolean = false,
) {
    fun toDomain(): ProtectionSettings = ProtectionSettings(
        blockAllInternet = blockAllInternet,
        setupCompleted = setupCompleted,
        breakReminderEnabled = breakReminderEnabled,
    )

    companion object {
        fun fromDomain(settings: ProtectionSettings): StoredProtectionSettings = StoredProtectionSettings(
            blockAllInternet = settings.blockAllInternet,
            setupCompleted = settings.setupCompleted,
            breakReminderEnabled = settings.breakReminderEnabled,
        )
    }
}
