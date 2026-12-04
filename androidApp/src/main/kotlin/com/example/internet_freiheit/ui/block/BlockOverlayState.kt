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

enum class BlockStage {
    MESSAGE,
    PIN,
    PARENT_OPTIONS,

    /** The child picks how long a special allowance should last. */
    RELEASE_DURATION,

    /** Release PIN entry for the chosen special allowance. */
    RELEASE_PIN,
}

data class BlockOverlayState(
    val target: BlockTarget,
    val appLabel: String? = null,
    val reason: BlockReason? = null,
    /** Wall-clock end of a timed lock, e.g. "17:00". */
    val endTimeText: String? = null,
    val stage: BlockStage = BlockStage.MESSAGE,
    /** Present only while [stage] is [BlockStage.PIN] or [BlockStage.RELEASE_PIN]. */
    val pinController: PinUnlockController? = null,
    /** A release PIN exists, so the child can ask for a special allowance here. */
    val releaseAvailable: Boolean = false,
    /** Reward minutes the child could redeem to raise today's daily limits. */
    val rewardBalanceMinutes: Int = 0,
    val isRedeeming: Boolean = false,
    /** Redeeming did not work (e.g. the balance changed meanwhile). */
    val redeemFailed: Boolean = false,
    /** Minutes just redeemed when the overlay stays open because another rule still blocks the app. */
    val redeemSucceededMinutes: Int? = null,
) {
    /** A special allowance lifts only time-based rules; it cannot help against these. */
    val specialAllowanceHelps: Boolean
        get() = reason !is BlockReason.Punishment && reason != BlockReason.AppBlocked
}

/** User actions on the lock overlay. */
interface BlockOverlayActions {
    fun goHome()

    fun requestParentPin()

    fun cancelParentPin()

    fun onParentAuthenticated()

    fun grantAllowance(durationMillis: Long)

    fun openParentArea()

    fun cancelParentOptions()

    fun requestSpecialAllowance()

    fun chooseSpecialAllowanceDuration(durationMillis: Long)

    fun onSpecialAllowanceGranted()

    /** Back to the lock message from any special allowance step. */
    fun cancelSpecialAllowance()

    /** Opens the child's overview with tasks and rewards. */
    fun openChildHome()

    /** Redeems reward minutes right on the lock screen. */
    fun redeemReward(minutes: Int)
}
