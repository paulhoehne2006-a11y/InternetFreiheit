package com.example.internet_freiheit.service

import com.example.internet_freiheit.R
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.Display
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewGroup
import android.view.WindowManager
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.internet_freiheit.ui.common.ObscuredTouchHint
import com.example.internet_freiheit.ui.common.isObscuredPress

/**
 * Full-screen window that hosts Compose content outside of an activity. Used with
 * TYPE_ACCESSIBILITY_OVERLAY (from the accessibility service) or TYPE_APPLICATION_OVERLAY
 * (fallback with the "display over other apps" permission). Must be used on the main thread.
 */
class OverlayWindowHost(
    context: Context,
    private val windowType: Int,
    private val onBack: () -> Unit,
    private val content: @Composable () -> Unit,
) {
    private val windowContext: Context = createHostContext(context, windowType)
    private val windowManager: WindowManager = windowContext.getSystemService(WindowManager::class.java)
    private var root: BackInterceptingLayout? = null
    private var owner: OverlayLifecycleOwner? = null

    val isAttached: Boolean
        get() = root != null

    fun attach(): Boolean {
        if (root != null) return true
        val lifecycleOwner = OverlayLifecycleOwner().apply { create() }
        val composeView = ComposeView(windowContext).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent(content)
        }
        val layout = BackInterceptingLayout(windowContext, onBack).apply {
            filterTouchesWhenObscured = true
            addView(composeView, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            setViewTreeLifecycleOwner(lifecycleOwner)
            setViewTreeSavedStateRegistryOwner(lifecycleOwner)
        }
        return try {
            windowManager.addView(layout, layoutParams())
            root = layout
            owner = lifecycleOwner
            lifecycleOwner.resume()
            true
        } catch (e: RuntimeException) {
            // BadTokenException, SecurityException or any other refusal of the window manager.
            Log.w(TAG, "Overlay window could not be added", e)
            lifecycleOwner.destroy()
            false
        }
    }

    fun detach() {
        try {
            root?.let(windowManager::removeViewImmediate)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Overlay window already removed", e)
        } finally {
            owner?.destroy()
            root = null
            owner = null
        }
    }

    private fun layoutParams() = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.MATCH_PARENT,
        windowType,
        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
            (if (windowContext.resources.getBoolean(R.bool.secure_windows)) WindowManager.LayoutParams.FLAG_SECURE else 0),
        PixelFormat.TRANSLUCENT,
    ).apply {
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        fitInsetsTypes = 0
        title = WINDOW_TITLE
    }

    /** Routes the system back gesture/key to [onBack] instead of letting it reach the app below. */
    @SuppressLint("ViewConstructor")
    private class BackInterceptingLayout(context: Context, private val onBack: () -> Unit) : FrameLayout(context) {
        private var backCallback: Any? = null
        private val obscuredTouchHint = ObscuredTouchHint()

        /** Touches through another app's window are dropped (tapjacking defense); say why instead of seeming frozen. */
        override fun onFilterTouchEventForSecurity(event: MotionEvent): Boolean {
            val accepted = super.onFilterTouchEventForSecurity(event)
            if (!accepted && event.isObscuredPress() && obscuredTouchHint.shouldShow(SystemClock.elapsedRealtime())) {
                obscuredTouchHint.show(context, R.string.obscured_touch_hint_overlay)
            }
            return accepted
        }

        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) onBack()
                return true
            }
            return super.dispatchKeyEvent(event)
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val callback = OnBackInvokedCallback { onBack() }
                findOnBackInvokedDispatcher()?.registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_OVERLAY,
                    callback,
                )
                backCallback = callback
            }
        }

        override fun onDetachedFromWindow() {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                (backCallback as? OnBackInvokedCallback)?.let { findOnBackInvokedDispatcher()?.unregisterOnBackInvokedCallback(it) }
            }
            backCallback = null
            super.onDetachedFromWindow()
        }
    }

    private class OverlayLifecycleOwner : SavedStateRegistryOwner {
        private val lifecycleRegistry = LifecycleRegistry(this)
        private val savedStateController = SavedStateRegistryController.create(this)

        override val lifecycle: Lifecycle
            get() = lifecycleRegistry

        override val savedStateRegistry: SavedStateRegistry
            get() = savedStateController.savedStateRegistry

        fun create() {
            savedStateController.performAttach()
            savedStateController.performRestore(null)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        }

        fun resume() {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }

        fun destroy() {
            if (lifecycleRegistry.currentState == Lifecycle.State.RESUMED) {
                lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            }
            if (lifecycleRegistry.currentState == Lifecycle.State.STARTED) {
                lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            }
            if (lifecycleRegistry.currentState == Lifecycle.State.CREATED) {
                lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
            }
        }
    }

    private companion object {
        const val TAG = "OverlayWindowHost"
        const val WINDOW_TITLE = "InternetFreiheit lock"

        fun createHostContext(baseContext: Context, type: Int): Context {
            if (type != WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY) return baseContext
            val display = baseContext.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
                ?: return baseContext
            return baseContext.createWindowContext(display, type, null)
        }
    }
}
