package com.mccal.folio

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import androidx.compose.ui.geometry.Rect
import kotlin.math.roundToInt

internal fun Rect.toAndroidBounds() = android.graphics.Rect(left.roundToInt(), top.roundToInt(), right.roundToInt(), bottom.roundToInt())

/**
 * Builds Android launch transition options anchored strictly to the tapped icon's on-screen bounds,
 * preferring clip-reveal on API 23+ and falling back to scale-up animation cleanly.
 */
internal fun launchActivityOptions(anchorView: View?, screenBounds: android.graphics.Rect?): ActivityOptions? {
    if (anchorView == null || screenBounds == null || screenBounds.isEmpty) return null
    val viewLocation = IntArray(2)
    anchorView.getLocationOnScreen(viewLocation)
    val localLeft = (screenBounds.left - viewLocation[0]).coerceAtLeast(0)
    val localTop = (screenBounds.top - viewLocation[1]).coerceAtLeast(0)
    val width = screenBounds.width().coerceAtLeast(1)
    val height = screenBounds.height().coerceAtLeast(1)
    return runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            ActivityOptions.makeClipRevealAnimation(anchorView, localLeft, localTop, width, height)
        } else {
            ActivityOptions.makeScaleUpAnimation(anchorView, localLeft, localTop, width, height)
        }
    }.getOrElse {
        runCatching {
            ActivityOptions.makeScaleUpAnimation(anchorView, localLeft, localTop, width, height)
        }.getOrNull()
    }
}

internal fun launchActivityBundle(anchorView: View?, screenBounds: android.graphics.Rect?): Bundle? =
    launchActivityOptions(anchorView, screenBounds)?.toBundle()

internal fun startActivityWithIconBounds(
    context: Context,
    anchorView: View?,
    screenBounds: android.graphics.Rect?,
    intent: Intent,
) {
    val bundle = launchActivityBundle(anchorView, screenBounds)
    if (bundle != null) {
        context.startActivity(intent, bundle)
    } else {
        context.startActivity(intent)
    }
}
