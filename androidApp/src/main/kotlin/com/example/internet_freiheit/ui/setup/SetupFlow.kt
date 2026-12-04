package com.example.internet_freiheit.ui.setup

import com.example.internet_freiheit.domain.model.ProtectionStatus
import com.example.internet_freiheit.ui.permissions.ProtectionItem

/** Welcome (leads to PIN creation), one step per [ProtectionItem], then a summary. */
sealed interface SetupStep {
    data object Welcome : SetupStep

    data class Permission(val item: ProtectionItem) : SetupStep

    data object Done : SetupStep
}

/** Step order and rules of the setup assistant, free of Android dependencies. */
object SetupFlow {
    /** PIN, one step per permission and the summary: the bar is only full once everything is done. */
    val STEP_COUNT = ProtectionItem.entries.size + 2

    /** Without a PIN the assistant starts at the beginning, otherwise at the first missing permission. */
    fun initialStep(pinConfigured: Boolean, status: ProtectionStatus): SetupStep = when {
        !pinConfigured -> SetupStep.Welcome
        else -> ProtectionItem.entries.firstOrNull { !it.isGranted(status) }?.let(SetupStep::Permission) ?: SetupStep.Done
    }

    /** The following step, or null if the current one must not be left yet (missing required permission). */
    fun next(step: SetupStep, status: ProtectionStatus): SetupStep? {
        val item = (step as? SetupStep.Permission)?.item ?: return null
        if (item.isRequired && !item.isGranted(status)) return null
        return ProtectionItem.entries.getOrNull(item.ordinal + 1)?.let(SetupStep::Permission) ?: SetupStep.Done
    }

    /** The previous step; the PIN already exists, so there is no way back to the welcome screen. */
    fun previous(step: SetupStep): SetupStep? = when (step) {
        SetupStep.Welcome -> null
        is SetupStep.Permission -> ProtectionItem.entries.getOrNull(step.item.ordinal - 1)?.let(SetupStep::Permission)
        SetupStep.Done -> SetupStep.Permission(ProtectionItem.entries.last())
    }

    fun stepNumber(step: SetupStep): Int = when (step) {
        SetupStep.Welcome -> 1
        is SetupStep.Permission -> step.item.ordinal + 2
        SetupStep.Done -> STEP_COUNT
    }

    fun canFinish(status: ProtectionStatus): Boolean = ProtectionItem.entries.none { it.isRequired && !it.isGranted(status) }

    fun missingOptional(status: ProtectionStatus): List<ProtectionItem> =
        ProtectionItem.entries.filter { !it.isRequired && !it.isGranted(status) }
}
