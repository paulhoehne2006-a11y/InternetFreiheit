package com.example.internet_freiheit.ui.common

import android.content.Context
import android.view.MotionEvent
import android.widget.Toast
import androidx.annotation.StringRes
import com.example.internet_freiheit.R

/**
 * Explains touches the tapjacking defense (`filterTouchesWhenObscured`) drops because another
 * app's window covers ours, e.g. a blue-light filter. Without it the screen would just seem frozen.
 * Shown at most once per [minIntervalMillis].
 */
class ObscuredTouchHint(private val minIntervalMillis: Long = DEFAULT_INTERVAL_MILLIS) {
    private var lastShownElapsed: Long? = null

    /** Whether a dropped press at [nowElapsed] should show the hint. */
    fun shouldShow(nowElapsed: Long): Boolean {
        val last = lastShownElapsed
        if (last != null && nowElapsed - last < minIntervalMillis) return false
        lastShownElapsed = nowElapsed
        return true
    }

    fun show(context: Context, @StringRes message: Int = R.string.obscured_touch_hint) {
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }

    companion object {
        const val DEFAULT_INTERVAL_MILLIS = 5_000L
    }
}

/** A finger went down while another app's window covered this point of ours. */
fun MotionEvent.isObscuredPress(): Boolean =
    actionMasked == MotionEvent.ACTION_DOWN && (flags and MotionEvent.FLAG_WINDOW_IS_OBSCURED) != 0
