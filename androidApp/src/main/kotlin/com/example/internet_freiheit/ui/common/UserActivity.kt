package com.example.internet_freiheit.ui.common

import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyInputModifierNode
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.window.DialogWindowProvider

/**
 * Receives every user input of the parent area (see [ParentAreaAutoLock.onUserActivity]). Provided
 * by the activity; does nothing where no one listens, e.g. on the block overlay.
 */
val LocalUserActivityReporter = staticCompositionLocalOf<() -> Unit> { {} }

/**
 * Accessibility events that only a person causes: TalkBack moving its focus or activating an
 * element, Switch Access, typing. Content updates such as a ticking countdown are left out, so they
 * cannot keep the parent area open.
 */
fun isUserDrivenAccessibilityEvent(eventType: Int): Boolean = when (eventType) {
    AccessibilityEvent.TYPE_VIEW_CLICKED,
    AccessibilityEvent.TYPE_VIEW_LONG_CLICKED,
    AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED,
    AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED,
    -> true
    else -> false
}

/** Reports user-driven accessibility events of a window, whose touches the app never sees with TalkBack on. */
class UserActivityAccessibilityDelegate(private val onUserActivity: () -> Unit) : View.AccessibilityDelegate() {
    override fun onRequestSendAccessibilityEvent(host: ViewGroup, child: View, event: AccessibilityEvent): Boolean {
        if (isUserDrivenAccessibilityEvent(event.eventType)) onUserActivity()
        return super.onRequestSendAccessibilityEvent(host, child, event)
    }
}

/**
 * Counts every touch, key press and accessibility action inside this element as user activity,
 * without consuming anything. Meant for dialog content: dialogs are separate windows, so their
 * input never reaches the activity.
 */
fun Modifier.reportsUserActivity(): Modifier = this then ReportsUserActivityElement

private data object ReportsUserActivityElement : ModifierNodeElement<ReportsUserActivityNode>() {
    override fun create() = ReportsUserActivityNode()

    override fun update(node: ReportsUserActivityNode) = Unit

    override fun InspectorInfo.inspectableProperties() {
        name = "reportsUserActivity"
    }
}

private class ReportsUserActivityNode :
    Modifier.Node(),
    PointerInputModifierNode,
    KeyInputModifierNode,
    CompositionLocalConsumerModifierNode {

    private var dialogRoot: View? = null

    override fun onAttach() {
        // In a dialog, also catch TalkBack navigation and activation of that window.
        val root = (currentValueOf(LocalView).parent as? DialogWindowProvider)?.window?.decorView ?: return
        if (root.accessibilityDelegate != null) return
        root.accessibilityDelegate = UserActivityAccessibilityDelegate { report() }
        dialogRoot = root
    }

    override fun onDetach() {
        dialogRoot?.let { root ->
            if (root.accessibilityDelegate is UserActivityAccessibilityDelegate) root.accessibilityDelegate = null
        }
        dialogRoot = null
    }

    override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {
        if (pass == PointerEventPass.Initial && pointerEvent.type == PointerEventType.Press) report()
    }

    override fun onCancelPointerInput() = Unit

    override fun onPreKeyEvent(event: KeyEvent): Boolean {
        report()
        return false
    }

    override fun onKeyEvent(event: KeyEvent): Boolean = false

    private fun report() {
        if (isAttached) currentValueOf(LocalUserActivityReporter).invoke()
    }
}
