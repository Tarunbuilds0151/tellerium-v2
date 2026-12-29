package com.mccal.folio

import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import kotlin.math.abs
import kotlin.math.roundToInt

/** What a press and hold on a Control Center control opens a card for (see [CcHoldCard]). */
internal enum class CcHold { BRIGHTNESS, VOLUME }

/** A slider position as the number the card shows beside it: 0 to 1 as 0% to 100%, held inside that range. */
internal fun ccPercentLabel(value: Float): String = "${(value.coerceIn(0f, 1f) * 100).roundToInt()}%"

/**
 * Full-capsule iOS 27 Liquid Glass vertical slider (`cornerRadius = width / 2`), with:
 * - crisp white vertical fill (`#F2FFFFFF`)
 * - adaptive bottom-centered icon (dark over white fill, bright over dark glass track)
 * - subtle over-drag rubber-band stretch at 0% and 100%
 * - bright specular glass rim highlight while dragging
 * - haptic boundary ticks at 0% and 100%
 */
@Composable
internal fun LiquidGlassVerticalCapsuleSlider(
    value: Float,
    icon: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
    width: Dp = FolioLiquid.CC_SLIDER_WIDTH.dp,
    height: Dp = FolioLiquid.CC_SLIDER_HEIGHT.dp,
    iconSize: Dp = FolioLiquid.CC_SLIDER_ICON_SIZE.dp,
    iconBottomPadding: Dp = FolioLiquid.CC_SLIDER_ICON_BOTTOM_PAD.dp,
    onStart: () -> Unit = {},
    onHold: (Boolean) -> Unit = {},
    onValue: (Float) -> Unit,
) {
    val reduce = LocalReduceMotion.current
    val view = LocalView.current
    val density = LocalDensity.current
    val clampedValue = value.coerceIn(0f, 1f)
    val latestValue by rememberUpdatedState(clampedValue)
    val latestOnStart by rememberUpdatedState(onStart)
    val latestOnHold by rememberUpdatedState(onHold)
    val latestOnValue by rememberUpdatedState(onValue)

    var isDragging by remember { mutableStateOf(false) }
    var overDrag by remember { mutableFloatStateOf(0f) }
    var lastBoundary by remember { mutableIntStateOf(0) }

    val shown by animateFloatAsState(
        targetValue = clampedValue,
        animationSpec = if (reduce || isDragging) snap() else FolioMotion.spring(FolioMotion.Snap),
        label = contentDescription,
    )
    val stretchY by animateFloatAsState(
        targetValue = if (reduce) 1f else 1f + abs(overDrag) * 0.13f,
        animationSpec = if (reduce) snap() else FolioMotion.spring(FolioMotion.Control),
        label = "slider stretchY", // english-only
    )
    val squashX by animateFloatAsState(
        targetValue = if (reduce) 1f else 1f - abs(overDrag) * 0.055f,
        animationSpec = if (reduce) snap() else FolioMotion.spring(FolioMotion.Control),
        label = "slider squashX", // english-only
    )
    val overDragShiftPx by animateFloatAsState(
        targetValue = if (reduce) 0f else -overDrag * with(density) { FolioLiquid.OVERDRAG_SHIFT.dp.toPx() } * 2.4f,
        animationSpec = if (reduce) snap() else FolioMotion.spring(FolioMotion.Control),
        label = "slider shiftY", // english-only
    )

    val capsuleShape = RoundedCornerShape(width / 2)
    val iconCoverFraction = remember(height, iconSize, iconBottomPadding) {
        ((iconBottomPadding + iconSize * 0.5f) / height).coerceIn(0.08f, 0.35f)
    }
    val iconTint by animateColorAsState(
        targetValue = if (shown >= iconCoverFraction) FolioColors.LiquidIconOnWhite else FolioColors.LiquidIconOnGlass,
        label = "slider icon tint", // english-only
    )

    fun fireBoundaryTick() {
        runCatching { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
    }

    Box(
        modifier = modifier
            .width(width)
            .height(height)
            .graphicsLayer {
                scaleY = stretchY.coerceAtMost(FolioLiquid.OVERDRAG_STRETCH_MAX)
                scaleX = squashX.coerceAtLeast(0.95f)
                translationY = overDragShiftPx
            }
            .clip(capsuleShape)
            .background(FolioColors.LiquidSliderTrack)
            .background(FolioColors.LiquidGlassSurface)
            .border(
                width = FolioLiquid.RIM_WIDTH.dp,
                brush = FolioLiquid.specularRimBrush(highlighted = isDragging),
                shape = capsuleShape,
            )
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    latestOnStart()
                    val tapped = (1f - offset.y / size.height.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                    if (tapped <= 0.005f || tapped >= 0.995f) fireBoundaryTick()
                    latestOnValue(tapped)
                }
            }
            .pointerInput(Unit) {
                var accumulator = 0f
                detectVerticalDragGestures(
                    onDragStart = {
                        accumulator = latestValue
                        lastBoundary = when {
                            accumulator <= 0.005f -> -1
                            accumulator >= 0.995f -> 1
                            else -> 0
                        }
                        isDragging = true
                        latestOnStart()
                        latestOnHold(true)
                    },
                    onDragEnd = {
                        isDragging = false
                        overDrag = 0f
                        latestOnHold(false)
                    },
                    onDragCancel = {
                        isDragging = false
                        overDrag = 0f
                        latestOnHold(false)
                    },
                ) { change, dragAmount ->
                    change.consume()
                    val span = size.height.toFloat().coerceAtLeast(1f)
                    accumulator += -dragAmount / span
                    val clamped = accumulator.coerceIn(0f, 1f)
                    overDrag = when {
                        accumulator > 1f -> (accumulator - 1f).coerceAtMost(0.35f)
                        accumulator < 0f -> accumulator.coerceAtLeast(-0.35f)
                        else -> 0f
                    }
                    if (clamped <= 0.005f && lastBoundary != -1) {
                        fireBoundaryTick()
                        lastBoundary = -1
                    } else if (clamped >= 0.995f && lastBoundary != 1) {
                        fireBoundaryTick()
                        lastBoundary = 1
                    } else if (clamped in 0.03f..0.97f) {
                        lastBoundary = 0
                    }
                    latestOnValue(clamped)
                }
            }
            .semantics {
                this.contentDescription = contentDescription
                progressBarRangeInfo = ProgressBarRangeInfo(clampedValue, 0f..1f)
                setProgress { target ->
                    latestOnStart()
                    latestOnValue(target.coerceIn(0f, 1f))
                    true
                }
            },
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(shown)
                .background(FolioColors.LiquidSliderFill),
        )
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = iconBottomPadding)
                .size(iconSize),
        )
    }
}

/**
 * Centered iOS 27 Liquid Glass Volume overlay over a dimmed blurred backdrop (tap outside to dismiss).
 * Shows Media, Ring, and Alarm as 3 sleek vertical capsule sliders side-by-side (~72.dp x 240.dp) with
 * capsule corners, adaptive bottom icons, short labels below, and haptic ticks at 0% and 100%.
 */
@Composable
internal fun LiquidGlassVolumeOverlay(
    mediaVolume: Float,
    ringVolume: Float,
    alarmVolume: Float,
    mediaIcon: ImageVector,
    ringIcon: ImageVector,
    alarmIcon: ImageVector,
    onMediaChange: (Float) -> Unit,
    onRingChange: (Float) -> Unit,
    onAlarmChange: (Float) -> Unit,
    onDismiss: () -> Unit,
    onHold: (Boolean) -> Unit = {},
    useDialogWindow: Boolean = true,
) {
    val content: @Composable () -> Unit = {
        val reduce = LocalReduceMotion.current
        var entered by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { entered = true }
        val progress by animateFloatAsState(
            targetValue = if (entered) 1f else 0f,
            animationSpec = if (reduce) snap() else FolioMotion.spring(FolioMotion.Quick),
            label = "volume overlay", // english-only
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(if (useDialogWindow) Color.Transparent else FolioColors.LiquidOverlayBackdrop)
                .then(dismissScrim(onDismiss))
                .systemBarsPadding()
                .graphicsLayer {
                    alpha = progress
                    val scale = if (reduce) 1f else 0.94f + 0.06f * progress
                    scaleX = scale
                    scaleY = scale
                },
            contentAlignment = Alignment.Center,
        ) {
            val containerShape = RoundedCornerShape(FolioRadius.LIQUID_OVERLAY.dp)
            Column(
                modifier = Modifier
                    .padding(horizontal = FolioSpace.LARGE.dp)
                    .clip(containerShape)
                    .background(FolioColors.LiquidGlassSurfaceDark)
                    .background(FolioColors.LiquidGlassSurface)
                    .border(FolioLiquid.RIM_WIDTH.dp, FolioLiquid.specularRimBrush(), containerShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .padding(horizontal = FolioSpace.XL.dp, vertical = FolioSpace.XL.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(FolioSpace.LARGE.dp),
            ) {
                Text(
                    text = stringResource(R.string.cc_volume_title),
                    color = FolioColors.LiquidActiveWhite,
                    style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                BoxWithConstraints(contentAlignment = Alignment.Center) {
                    val gap = FolioLiquid.VOLUME_CAPSULE_GAP.dp
                    val maxPerCapsule = ((maxWidth - gap * 2) / 3f)
                    val capsuleWidth = minOf(FolioLiquid.VOLUME_CAPSULE_WIDTH.dp, maxPerCapsule).coerceAtLeast(FolioSpace.XXL.dp)
                    val capsuleHeight = FolioLiquid.VOLUME_CAPSULE_HEIGHT.dp
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(gap),
                        verticalAlignment = Alignment.Top,
                    ) {
                        VolumeCapsuleColumn(
                            label = stringResource(R.string.cc_hold_media),
                            value = mediaVolume,
                            icon = mediaIcon,
                            width = capsuleWidth,
                            height = capsuleHeight,
                            onHold = onHold,
                            onValue = onMediaChange,
                        )
                        VolumeCapsuleColumn(
                            label = stringResource(R.string.cc_hold_ring),
                            value = ringVolume,
                            icon = ringIcon,
                            width = capsuleWidth,
                            height = capsuleHeight,
                            onHold = onHold,
                            onValue = onRingChange,
                        )
                        VolumeCapsuleColumn(
                            label = stringResource(R.string.cc_hold_alarm),
                            value = alarmVolume,
                            icon = alarmIcon,
                            width = capsuleWidth,
                            height = capsuleHeight,
                            onHold = onHold,
                            onValue = onAlarmChange,
                        )
                    }
                }
            }
        }
    }

    if (useDialogWindow) {
        FolioDialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
            FolioDialogWindow(dim = 0.52f, blurRadiusDp = FolioLiquid.OVERLAY_BLUR)
            content()
        }
    } else {
        content()
    }
}

@Composable
private fun VolumeCapsuleColumn(
    label: String,
    value: Float,
    icon: ImageVector,
    width: Dp,
    height: Dp,
    onHold: (Boolean) -> Unit,
    onValue: (Float) -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(FolioSpace.SMALL.dp),
    ) {
        LiquidGlassVerticalCapsuleSlider(
            value = value,
            icon = icon,
            contentDescription = label,
            width = width,
            height = height,
            iconSize = FolioLiquid.VOLUME_ICON_SIZE.dp,
            iconBottomPadding = FolioLiquid.VOLUME_ICON_BOTTOM_PAD.dp,
            onHold = onHold,
            onValue = onValue,
        )
        Text(
            text = label,
            color = FolioColors.LiquidActiveWhite,
            fontSize = FolioType.FOOTNOTE.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = stringResource(R.string.cc_percent, (value.coerceIn(0f, 1f) * 100f).roundToInt()),
            color = FolioColors.SecondaryLabel,
            fontSize = FolioType.CAPTION.sp,
        )
    }
}

/**
 * Centered iOS 27 Liquid Glass Brightness overlay over a dimmed blurred backdrop (tap outside to dismiss).
 * Displays a large vertical Liquid Glass capsule slider (~110.dp x 280.dp) with an Auto-Brightness glass pill
 * toggle directly beneath it.
 */
@Composable
internal fun LiquidGlassBrightnessOverlay(
    brightness: Float,
    autoBrightness: Boolean,
    brightnessIcon: ImageVector,
    autoBrightnessIcon: ImageVector,
    onBrightnessChange: (Float) -> Unit,
    onToggleAutoBrightness: () -> Unit,
    onDismiss: () -> Unit,
    onStart: () -> Unit = {},
    onHold: (Boolean) -> Unit = {},
    useDialogWindow: Boolean = true,
) {
    val label = stringResource(R.string.cc_brightness_title)
    val autoLabel = stringResource(R.string.cc_auto_brightness_pill)
    val autoState = stringResource(if (autoBrightness) R.string.cc_state_on else R.string.cc_state_off)
    val content: @Composable () -> Unit = {
        val reduce = LocalReduceMotion.current
        var entered by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { entered = true }
        val progress by animateFloatAsState(
            targetValue = if (entered) 1f else 0f,
            animationSpec = if (reduce) snap() else FolioMotion.spring(FolioMotion.Quick),
            label = "brightness overlay", // english-only
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(if (useDialogWindow) Color.Transparent else FolioColors.LiquidOverlayBackdrop)
                .then(dismissScrim(onDismiss))
                .systemBarsPadding()
                .graphicsLayer {
                    alpha = progress
                    val scale = if (reduce) 1f else 0.94f + 0.06f * progress
                    scaleX = scale
                    scaleY = scale
                },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .padding(FolioSpace.LARGE.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(FolioSpace.XL.dp),
            ) {
                Text(
                    text = stringResource(R.string.cc_percent, (brightness.coerceIn(0f, 1f) * 100f).roundToInt()),
                    color = FolioColors.LiquidActiveWhite,
                    fontSize = FolioType.TITLE3.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                LiquidGlassVerticalCapsuleSlider(
                    value = brightness,
                    icon = brightnessIcon,
                    contentDescription = label,
                    width = FolioLiquid.BRIGHTNESS_CAPSULE_WIDTH.dp,
                    height = FolioLiquid.BRIGHTNESS_CAPSULE_HEIGHT.dp,
                    iconSize = FolioLiquid.BRIGHTNESS_ICON_SIZE.dp,
                    iconBottomPadding = FolioLiquid.BRIGHTNESS_ICON_BOTTOM_PAD.dp,
                    onStart = onStart,
                    onHold = onHold,
                    onValue = onBrightnessChange,
                )
                LiquidGlassAutoBrightnessPill(
                    icon = autoBrightnessIcon,
                    label = autoLabel,
                    state = autoState,
                    on = autoBrightness,
                    onClick = onToggleAutoBrightness,
                )
            }
        }
    }

    if (useDialogWindow) {
        FolioDialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
            FolioDialogWindow(dim = 0.52f, blurRadiusDp = FolioLiquid.OVERLAY_BLUR)
            content()
        }
    } else {
        content()
    }
}

@Composable
internal fun LiquidGlassAutoBrightnessPill(
    icon: ImageVector,
    label: String,
    state: String,
    on: Boolean,
    onClick: () -> Unit,
) {
    val pillShape = CircleShape
    Row(
        modifier = Modifier
            .heightIn(min = FolioLiquid.AUTO_PILL_HEIGHT.dp)
            .clip(pillShape)
            .background(if (on) FolioColors.LiquidActiveWhite else FolioColors.LiquidGlassSurfaceDark)
            .background(if (on) Color.Transparent else FolioColors.LiquidGlassSurface)
            .border(
                width = FolioLiquid.RIM_WIDTH.dp,
                brush = FolioLiquid.specularRimBrush(highlighted = on),
                shape = pillShape,
            )
            .toggleable(on, role = Role.Switch, onValueChange = { onClick() })
            .semantics { contentDescription = "$label, $state" }
            .padding(horizontal = FolioSpace.XL.dp, vertical = FolioSpace.COMPACT.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FolioSpace.SMALL.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (on) FolioColors.LiquidIconOnWhite else FolioColors.LiquidIconOnGlass,
            modifier = Modifier.size(FolioLiquid.CC_CAPSULE_ICON_SIZE.dp),
        )
        Text(
            text = label,
            color = if (on) FolioColors.LiquidIconOnWhite else FolioColors.LiquidActiveWhite,
            fontSize = FolioType.SUBHEAD.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = state,
            color = if (on) FolioColors.LiquidIconOnWhite.copy(alpha = 0.7f) else FolioColors.SecondaryLabel,
            fontSize = FolioType.FOOTNOTE.sp,
        )
    }
}

/**
 * Legacy compatibility hold card styled with iOS 27 Liquid Glass surface, 1.dp specular rim, and dimmed blurred backdrop.
 */
@Composable
internal fun CcHoldCard(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val reduce = LocalReduceMotion.current
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val progress by animateFloatAsState(
        if (entered) 1f else 0f,
        if (reduce) snap() else FolioMotion.spring(FolioMotion.Quick),
        label = "hold card", // english-only
    )
    val cardShape = RoundedCornerShape(FolioRadius.LIQUID_OVERLAY.dp)
    FolioDialog(onDismiss) {
        FolioDialogWindow(dim = 0.52f, blurRadiusDp = FolioLiquid.OVERLAY_BLUR)
        Column(
            Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = FolioLiquid.SETUP_CARD_MAX_WIDTH.dp)
                .heightIn(max = (FolioLiquid.BRIGHTNESS_CAPSULE_HEIGHT * 2).dp)
                .graphicsLayer {
                    alpha = progress
                    val s = if (reduce) 1f else 0.94f + 0.06f * progress
                    scaleX = s
                    scaleY = s
                }
                .clip(cardShape)
                .background(FolioColors.LiquidGlassSurfaceDark)
                .background(FolioColors.LiquidGlassSurface)
                .border(FolioLiquid.RIM_WIDTH.dp, FolioLiquid.specularRimBrush(), cardShape)
                .verticalScroll(rememberScrollState())
                .padding(FolioSpace.LARGE.dp),
            verticalArrangement = Arrangement.spacedBy(FolioSpace.MEDIUM.dp),
        ) {
            Text(title, color = FolioColors.LiquidActiveWhite, fontSize = FolioType.CALLOUT.sp, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

/**
 * Liquid Glass horizontal bar slider for compatibility callers.
 */
@Composable
internal fun CcHoldSlider(
    icon: ImageVector,
    label: String,
    value: Float,
    onStart: () -> Unit = {},
    onHold: (Boolean) -> Unit = {},
    onValue: (Float) -> Unit,
) {
    val reduce = LocalReduceMotion.current
    val shown by animateFloatAsState(
        value.coerceIn(0f, 1f),
        if (reduce) snap() else FolioMotion.spring(FolioMotion.Snap),
        label = label,
    )
    val trackShape = CircleShape
    Column(verticalArrangement = Arrangement.spacedBy(FolioSpace.TINY.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = FolioColors.LiquidActiveWhite, fontSize = FolioType.FOOTNOTE.sp, fontWeight = FontWeight.SemiBold)
            Text(ccPercentLabel(value), color = FolioColors.SecondaryLabel, fontSize = FolioType.FOOTNOTE.sp)
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(FolioRow.NAV.dp)
                .clip(trackShape)
                .background(FolioColors.LiquidSliderTrack)
                .background(FolioColors.LiquidGlassSurface)
                .border(FolioLiquid.RIM_WIDTH.dp, FolioLiquid.specularRimBrush(), trackShape)
                .pointerInput(Unit) { detectTapGestures { offset -> onStart(); onValue((offset.x / size.width).coerceIn(0f, 1f)) } }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { onStart(); onHold(true) },
                        onDragEnd = { onHold(false) },
                        onDragCancel = { onHold(false) },
                    ) { change, _ ->
                        change.consume(); onValue((change.position.x / size.width).coerceIn(0f, 1f))
                    }
                }
                .semantics {
                    contentDescription = label
                    progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f)
                    setProgress { target -> onStart(); onValue(target.coerceIn(0f, 1f)); true }
                },
        ) {
            Box(Modifier.align(Alignment.CenterStart).fillMaxHeight().fillMaxWidth(shown).background(FolioColors.LiquidSliderFill))
            Icon(
                icon,
                null,
                tint = if (shown > 0.1f) FolioColors.LiquidIconOnWhite else FolioColors.LiquidIconOnGlass,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = FolioSpace.COMFY.dp)
                    .size(FolioLiquid.VOLUME_ICON_SIZE.dp),
            )
        }
    }
}

/**
 * Compatibility action row (suppresses the removed "Open volume panel" stock button if referenced by older callers).
 */
@Composable
internal fun CcHoldAction(text: String, onClick: () -> Unit) {
    if (text == stringResource(R.string.cc_hold_open_volume)) return
    val pillShape = CircleShape
    Box(
        Modifier
            .fillMaxWidth()
            .clip(pillShape)
            .background(FolioColors.LiquidGlassSurface)
            .border(FolioLiquid.RIM_WIDTH.dp, FolioLiquid.specularRimBrush(), pillShape)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = FolioTouch.MIN.dp)
            .padding(vertical = FolioSpace.MEDIUM.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = FolioColors.LiquidActiveWhite, fontSize = FolioType.SUBHEAD.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** A switch row on a hold card, in light-on-dark glass colors. */
@Composable
internal fun CcHoldSwitch(label: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = FolioTouch.MIN.dp)
            .toggleable(checked, role = Role.Switch, onValueChange = onChecked),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, color = FolioColors.LiquidActiveWhite, fontSize = FolioType.SUBHEAD.sp, modifier = Modifier.weight(1f))
        androidx.compose.material3.Switch(checked, null)
    }
}

/**
 * Centered iOS 27 Liquid Glass hold view for Brightness (`~110.dp x 280.dp` capsule slider) over a dimmed blurred
 * backdrop, with glass pill toggle(s) directly beneath it. Tap outside or press Back to dismiss.
 */
@Composable
internal fun CcHoldTall(
    icon: ImageVector,
    label: String,
    value: Float,
    onDismiss: () -> Unit,
    onStart: () -> Unit = {},
    onHold: (Boolean) -> Unit = {},
    toggles: @Composable RowScope.() -> Unit = {},
    onValue: (Float) -> Unit,
) {
    val reduce = LocalReduceMotion.current
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val progress by animateFloatAsState(
        if (entered) 1f else 0f,
        if (reduce) snap() else FolioMotion.spring(FolioMotion.Quick),
        label = "hold tall", // english-only
    )
    FolioDialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        FolioDialogWindow(dim = 0.52f, blurRadiusDp = FolioLiquid.OVERLAY_BLUR)
        Box(
            Modifier
                .fillMaxSize()
                .then(dismissScrim(onDismiss))
                .systemBarsPadding()
                .graphicsLayer {
                    alpha = progress
                    val scale = if (reduce) 1f else 0.94f + 0.06f * progress
                    scaleX = scale
                    scaleY = scale
                },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .padding(FolioSpace.LARGE.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(FolioSpace.XL.dp),
            ) {
                Text(
                    text = stringResource(R.string.cc_percent, (value.coerceIn(0f, 1f) * 100f).roundToInt()),
                    color = FolioColors.LiquidActiveWhite,
                    fontSize = FolioType.TITLE3.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                LiquidGlassVerticalCapsuleSlider(
                    value = value,
                    icon = icon,
                    contentDescription = label,
                    width = FolioLiquid.BRIGHTNESS_CAPSULE_WIDTH.dp,
                    height = FolioLiquid.BRIGHTNESS_CAPSULE_HEIGHT.dp,
                    iconSize = FolioLiquid.BRIGHTNESS_ICON_SIZE.dp,
                    iconBottomPadding = FolioLiquid.BRIGHTNESS_ICON_BOTTOM_PAD.dp,
                    onStart = onStart,
                    onHold = onHold,
                    onValue = onValue,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(FolioSpace.MEDIUM.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    content = toggles,
                )
            }
        }
    }
}

/** A glass pill switch with its icon, label, and state for [CcHoldTall]. */
@Composable
internal fun CcHoldToggle(icon: ImageVector, label: String, state: String, on: Boolean, onClick: () -> Unit) {
    LiquidGlassAutoBrightnessPill(
        icon = icon,
        label = label,
        state = state,
        on = on,
        onClick = onClick,
    )
}
