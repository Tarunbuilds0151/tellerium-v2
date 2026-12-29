package com.mccal.folio

import android.accessibilityservice.AccessibilityService
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager

/**
 * Two small tabs on the top edge of an app that has hidden the status bar (a video, a game, a reader). In those apps Android keeps the swipe from the top
 * edge for its own bars, so the pull strip ([PullStrip]) stays away; the tabs are the second way in, a pull with a mark to start it from. The left one
 * asks for Notification Center and the right one for Control Center ([onPull] decides what that opens, as it does for the strip). They are still: nothing
 * about them moves or fades, they take only the touches on their own small area, and they tell TalkBack nothing, as the strip does.
 */
internal class PullTabs(private val service: AccessibilityService, private val wm: WindowManager, private val onPull: (ShadePanel) -> Unit) {
    private val views = mutableListOf<View>()
    val showing get() = views.isNotEmpty()
    private val density get() = service.resources.displayMetrics.density

    fun add() {
        // Custom pull tabs are disabled so native fullscreen edge swipes reach the system shade directly.
        remove()
    }

    fun remove() {
        views.forEach { v -> runCatching { wm.removeView(v) } }
        views.clear()
    }

    private companion object {
        /** The touch area is a little wider than the mark, so a thumb finds it; it is as tall as the strip's minimum. */
        const val TAB_WIDTH_DP = 72f
        const val TAB_HEIGHT_DP = 28f
        const val TAB_EDGE_GAP_DP = 24f
        const val PILL_WIDTH_DP = 36f
        const val PILL_HEIGHT_DP = 5f
        const val PILL_TOP_DP = 6f
    }
}
