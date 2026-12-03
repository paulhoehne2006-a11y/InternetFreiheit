package com.example.internet_freiheit.ui.block

import com.example.internet_freiheit.domain.model.BlockReason
import com.example.internet_freiheit.ui.auth.lock.PinUnlockController

/** What the lock overlay is covering. */
sealed interface BlockTarget {
    val packageName: String

    data class App(override val packageName: String) : BlockTarget

    /** A protected screen inside a system settings or installer package. */
    data class ProtectedSettings(override val packageName: String) : BlockTarget
}

enum class BlockStage { MESSAGE, PIN, PARENT_OPTIONS }

data class BlockOverlayState(
    val target: BlockTarget,
    val appLabel: String? = null,
    val reason: BlockReason? = null,
    /** Wall-clock end of a timed lock, e.g. "17:00". */
    val endTimeText: String? = null,
    val stage: BlockStage = BlockStage.MESSAGE,
    /** Present only while [stage] is [BlockStage.PIN]. */
    val pinController: PinUnlockController? = null,
)

/** User actions on the lock overlay. */
interface BlockOverlayActions {
    fun goHome()

    fun requestParentPin()

    fun cancelParentPin()

    fun onParentAuthenticated()

    fun grantAllowance(durationMillis: Long)

    fun openParentArea()

    fun cancelParentOptions()
}
