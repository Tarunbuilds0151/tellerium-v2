package com.mccal.folio

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager

/**
 * A thin strip over the top edge of other apps that turns a pull down into Folio's panel: the left half asks for Notification Center and
 * the right half for Control Center ([onPull] decides what that opens, Folio's own or the phone's). The strip sits where the status bar
 * is, so it takes the touches there; it draws nothing and tells TalkBack nothing. The rules (which half, what a pull is, how tall the
 * strip is, when it exists) are the pure functions in ShadeLayout.kt; this class only holds the window.
 */
internal class PullStrip(private val service: AccessibilityService, private val wm: WindowManager, private val onPull: (ShadePanel) -> Unit) {
    private var view: View? = null
    val showing get() = view != null
    private val density get() = service.resources.displayMetrics.density

    fun add() {
        // Custom CC/NC overlay strip is disabled so the native Android/HyperOS status bar handles pulls directly.
        remove()
    }

    fun remove() {
        view?.let { runCatching { wm.removeView(it) } }
        view = null
    }
}
