package com.mccal.folio

import android.content.Context
import android.content.Intent
import android.provider.MediaStore
import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AirplanemodeActive
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BrightnessLow
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/*
 * iOS 27 Liquid Glass 4-column Control Center grid:
 * - Calibrated for 360.dp compact width (16.dp horizontal padding, 12.dp gutter):
 *   - 1x1 circles: ~73.dp
 *   - 2x1 capsules: ~158.dp x 68.dp
 *   - 1x2 vertical sliders: ~73.dp x 158.dp
 * - Uses ONE shared backdrop blur behind the panel (no per-tile stacked live blurs for 120Hz performance),
 *   1.dp specular rim gradient, concentric inner badges, and spring press physics (scale 0.94).
 * - Top block: 2x2 Connectivity circles (Wi-Fi, Mobile Data, Bluetooth, Airplane) beside Brightness & Volume 1x2 sliders.
 * - Middle row: 4 circular toggles (Flashlight, Auto-Rotate, QR Scanner, Music Recognition).
 * - Bottom 2-column capsule rows: Focus, Low Power Mode, Personal Hotspot, Quick Share, Screen Recording, Screen Mirroring.
 */

internal fun ios27LiquidHeight(gridWidthDp: Float, cellDp: Float, gapDp: Float): Float {
    val circle = ((gridWidthDp - gapDp * 3f) / 4f).coerceAtLeast(FolioTouch.MIN.toFloat())
    val sliderHeight = circle * 2f + gapDp
    val capsuleHeight = (circle * (FolioLiquid.CC_CAPSULE_HEIGHT.toFloat() / FolioLiquid.CC_TILE_CIRCLE.toFloat()))
        .coerceIn(FolioLiquid.CC_CAPSULE_HEIGHT.toFloat() * 0.85f, FolioLiquid.CC_CAPSULE_HEIGHT.toFloat() * 1.12f)
    return sliderHeight + gapDp + circle + gapDp + capsuleHeight * 3f + gapDp * 2f
}

@Composable
internal fun Ios27LiquidControlCenter(
    status: DeviceStatus,
    controls: DeviceControls,
    focusModes: List<FocusMode>,
    activeFocus: String?,
    onFocus: (String?) -> Unit,
    panelOpen: Boolean,
    onOpenIntent: (Intent) -> Unit,
    onOpenFirst: (Int, List<Intent>) -> Unit,
    onBrightnessHold: () -> Unit,
    onVolumeHold: () -> Unit,
    onNeedsSetup: (NativeToggleKind) -> Unit,
    onOpenSettings: ((NativeToggleKind) -> Unit)? = null,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var focusOpen by remember { mutableStateOf(false) }
    val openToggleSettings: (NativeToggleKind) -> Unit = { kind ->
        onOpenSettings?.invoke(kind) ?: ModQuickToggle.openSystemSettings(context, kind)
    }

    LaunchedEffect(Unit) {
        ModRadioState.ensureObserving(context)
    }

    val wifiOn = ModRadioState.wifiOn ?: (status.wifiConnected && !status.airplane)
    val dataOn = !(ModRadioState.airplaneOn ?: status.airplane) &&
        (ModRadioState.dataOn ?: ((status.cellularLevel ?: 0) > 0))
    val bluetoothOn = ModRadioState.bluetoothOn ?: controls.bluetoothOn
    val airplaneOn = ModRadioState.airplaneOn ?: status.airplane
    val hotspotOn = ModRadioState.hotspotOn ?: false
    val lowPowerOn = ModRadioState.lowPowerOn ?: controls.powerSaveOn
    val flashlightOn = ModRadioState.flashlightOn || controls.torchOn
    val autoRotateOn = ModRadioState.autoRotateOn
    val dndOn = ModRadioState.dndOn || controls.dndOn
    val currentFocus = focusModes.firstOrNull { it.id == activeFocus }

    val showFeedback: (String) -> Unit = { msg ->
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ios27-cc"),
        contentAlignment = Alignment.TopCenter,
    ) {
        val gutter = if (maxWidth < FolioLiquid.CC_HOLD_CARD_WIDTH.dp) FolioSpace.SMALL.dp else FolioLiquid.CC_GUTTER.dp
        val maxGridWidth = (FolioLiquid.CC_TILE_CIRCLE * 4 + FolioLiquid.CC_GUTTER * 3 + FolioSpace.HUGE * 2).dp
        val gridWidth = minOf(maxWidth, maxGridWidth)
        val circleSize = ((gridWidth - gutter * 3f) / 4f).coerceAtLeast(FolioTouch.MIN.dp)
        val twoColWidth = circleSize * 2f + gutter
        val sliderHeight = circleSize * 2f + gutter
        val capsuleHeight = (circleSize * (FolioLiquid.CC_CAPSULE_HEIGHT.toFloat() / FolioLiquid.CC_TILE_CIRCLE.toFloat()))
            .coerceIn(FolioLiquid.CC_CAPSULE_HEIGHT.dp * 0.85f, FolioLiquid.CC_CAPSULE_HEIGHT.dp * 1.12f)

        Column(
            modifier = Modifier.width(gridWidth),
            verticalArrangement = Arrangement.spacedBy(gutter),
        ) {
            // Top 4-column block: Left 2x2 Connectivity circles + Right Brightness & Volume 1x2 vertical capsules.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(gutter),
                verticalAlignment = Alignment.Top,
            ) {
                Column(
                    modifier = Modifier.width(twoColWidth),
                    verticalArrangement = Arrangement.spacedBy(gutter),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(gutter),
                    ) {
                        LiquidCcCircleButton(
                            icon = Icons.Rounded.Wifi,
                            label = stringResource(R.string.cc_tile_wifi),
                            on = wifiOn,
                            activeFill = FolioColors.IosBlue,
                            activeInk = Color.White,
                            size = circleSize,
                            modifier = Modifier.ccLiquidEnter(0, panelOpen),
                            onLongClick = { openToggleSettings(NativeToggleKind.WIFI) },
                        ) {
                            ModQuickToggle.performNativeToggle(context, NativeToggleKind.WIFI, onNeedsSetup, showFeedback)
                        }

                        LiquidCcCircleButton(
                            icon = Icons.Rounded.SignalCellularAlt,
                            label = stringResource(R.string.cc_mobile_data),
                            on = dataOn,
                            activeFill = FolioColors.IosGreen,
                            activeInk = Color.White,
                            size = circleSize,
                            modifier = Modifier.ccLiquidEnter(1, panelOpen),
                            onLongClick = { openToggleSettings(NativeToggleKind.MOBILE_DATA) },
                        ) {
                            ModQuickToggle.performNativeToggle(context, NativeToggleKind.MOBILE_DATA, onNeedsSetup, showFeedback)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(gutter),
                    ) {
                        LiquidCcCircleButton(
                            icon = Icons.Rounded.Bluetooth,
                            label = stringResource(R.string.cc_tile_bluetooth),
                            on = bluetoothOn,
                            activeFill = FolioColors.IosBlue,
                            activeInk = Color.White,
                            size = circleSize,
                            modifier = Modifier.ccLiquidEnter(2, panelOpen),
                            onLongClick = { openToggleSettings(NativeToggleKind.BLUETOOTH) },
                        ) {
                            ModQuickToggle.performNativeToggle(context, NativeToggleKind.BLUETOOTH, onNeedsSetup, showFeedback)
                        }

                        LiquidCcCircleButton(
                            icon = Icons.Rounded.AirplanemodeActive,
                            label = stringResource(R.string.cc_tile_airplane),
                            on = airplaneOn,
                            activeFill = FolioColors.IosOrange,
                            activeInk = Color.White,
                            size = circleSize,
                            modifier = Modifier.ccLiquidEnter(3, panelOpen),
                            onLongClick = { openToggleSettings(NativeToggleKind.AIRPLANE) },
                        ) {
                            ModQuickToggle.performNativeToggle(context, NativeToggleKind.AIRPLANE, onNeedsSetup, showFeedback)
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .width(twoColWidth)
                        .ccLiquidEnter(1, panelOpen),
                    horizontalArrangement = Arrangement.spacedBy(gutter),
                    verticalAlignment = Alignment.Top,
                ) {
                    Box(
                        modifier = Modifier.longPressOverlayTrigger(
                            onLongPress = onBrightnessHold,
                            onHaptic = { haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
                        ),
                    ) {
                        LiquidGlassVerticalCapsuleSlider(
                            value = controls.brightness,
                            icon = if (controls.brightness < 0.35f) Icons.Rounded.BrightnessLow else Icons.Rounded.LightMode,
                            contentDescription = stringResource(R.string.cc_tile_brightness),
                            width = circleSize,
                            height = sliderHeight,
                            iconSize = FolioLiquid.CC_SLIDER_ICON_SIZE.dp,
                            iconBottomPadding = FolioLiquid.CC_SLIDER_ICON_BOTTOM_PAD.dp,
                            onStart = {
                                if (!Settings.System.canWrite(context)) {
                                    onOpenIntent(controls.writeSettingsIntent())
                                }
                            },
                            onHold = controls::holdBrightness,
                            onValue = { value -> controls.changeBrightness(value) },
                        )
                    }

                    Box(
                        modifier = Modifier.longPressOverlayTrigger(
                            onLongPress = onVolumeHold,
                            onHaptic = { haptic.performHapticFeedback(HapticFeedbackType.LongPress) },
                        ),
                    ) {
                        LiquidGlassVerticalCapsuleSlider(
                            value = controls.volume,
                            icon = when {
                                controls.volume <= 0.01f -> Icons.AutoMirrored.Rounded.VolumeOff
                                controls.volume < 0.5f -> Icons.AutoMirrored.Rounded.VolumeDown
                                else -> Icons.AutoMirrored.Rounded.VolumeUp
                            },
                            contentDescription = stringResource(R.string.cc_tile_volume),
                            width = circleSize,
                            height = sliderHeight,
                            iconSize = FolioLiquid.CC_SLIDER_ICON_SIZE.dp,
                            iconBottomPadding = FolioLiquid.CC_SLIDER_ICON_BOTTOM_PAD.dp,
                            onHold = controls::holdVolume,
                            onValue = { value -> controls.changeVolume(value) },
                        )
                    }
                }
            }

            // Middle row: 4 equal 1x1 circular Liquid Glass action buttons.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .ccLiquidEnter(3, panelOpen),
                horizontalArrangement = Arrangement.spacedBy(gutter),
            ) {
                LiquidCcCircleButton(
                    icon = Icons.Rounded.FlashlightOn,
                    label = stringResource(R.string.cc_tile_flashlight),
                    on = flashlightOn,
                    activeFill = FolioColors.LiquidActiveWhite,
                    activeInk = FolioColors.LiquidIconOnWhite,
                    size = circleSize,
                ) {
                    ModQuickToggle.performNativeToggle(context, NativeToggleKind.FLASHLIGHT, onNeedsSetup, showFeedback)
                }

                LiquidCcCircleButton(
                    icon = Icons.Rounded.ScreenRotation,
                    label = stringResource(R.string.cc_tile_autorotate),
                    on = autoRotateOn,
                    activeFill = FolioColors.LiquidActiveWhite,
                    activeInk = FolioColors.LiquidIconOnWhite,
                    size = circleSize,
                    onLongClick = { openToggleSettings(NativeToggleKind.AUTO_ROTATE) },
                ) {
                    ModQuickToggle.performNativeToggle(context, NativeToggleKind.AUTO_ROTATE, onNeedsSetup, showFeedback)
                }

                LiquidCcCircleButton(
                    icon = Icons.Rounded.QrCodeScanner,
                    label = stringResource(R.string.cc_qr_scanner),
                    on = false,
                    activeFill = FolioColors.LiquidActiveWhite,
                    activeInk = FolioColors.LiquidIconOnWhite,
                    size = circleSize,
                ) { openQrScanner(onOpenFirst) }

                LiquidCcCircleButton(
                    icon = Icons.Rounded.GraphicEq,
                    label = stringResource(R.string.cc_music_recognition),
                    on = false,
                    activeFill = FolioColors.IosBlue,
                    activeInk = Color.White,
                    size = circleSize,
                ) { openMusicRecognition(context, onOpenFirst) }
            }

            // Inline Focus picker sheet expanded when Focus has multiple modes.
            if (focusOpen && focusModes.isNotEmpty()) {
                val focusCardShape = RoundedCornerShape(FolioRadius.LIQUID_CARD.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(focusCardShape)
                        .background(FolioColors.LiquidGlassSurfaceDark)
                        .background(FolioColors.LiquidGlassSurface)
                        .border(FolioLiquid.RIM_WIDTH.dp, FolioLiquid.specularRimBrush(), focusCardShape)
                        .padding(vertical = FolioSpace.SMALL.dp),
                ) {
                    focusModes.forEach { mode ->
                        val on = mode.id == activeFocus
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onFocus(if (on) null else mode.id)
                                    focusOpen = false
                                }
                                .padding(horizontal = FolioSpace.COMFY.dp, vertical = FolioSpace.SMALL.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RoundToggle(mode.icon(), mode.name, on, Color(mode.color), (FolioSpace.XL + FolioSpace.LARGE).dp) {
                                onFocus(if (on) null else mode.id)
                                focusOpen = false
                            }
                            Spacer(Modifier.width(FolioSpace.MEDIUM.dp))
                            Text(
                                text = mode.name,
                                color = FolioColors.LiquidActiveWhite,
                                fontSize = FolioType.SUBHEAD.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            if (on) {
                                Text(
                                    text = stringResource(R.string.cc_state_on),
                                    color = FolioColors.SecondaryLabel,
                                    fontSize = FolioType.FOOTNOTE.sp,
                                )
                            }
                        }
                    }
                }
            }

            // Bottom grid: 2 columns x 3 rows of 2x1 Liquid Glass capsule pills (~158.dp x 68.dp).
            Column(verticalArrangement = Arrangement.spacedBy(gutter)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .ccLiquidEnter(4, panelOpen),
                    horizontalArrangement = Arrangement.spacedBy(gutter),
                ) {
                    val focusActive = if (focusModes.isNotEmpty()) currentFocus != null else dndOn
                    LiquidCcPill(
                        icon = currentFocus?.icon() ?: Icons.Rounded.DarkMode,
                        label = currentFocus?.name ?: stringResource(R.string.cc_tile_focus),
                        detail = stringResource(if (focusActive) R.string.cc_state_on else R.string.cc_state_off),
                        on = focusActive,
                        accent = currentFocus?.let { Color(it.color) } ?: FolioColors.IosIndigo,
                        height = capsuleHeight,
                        showChevron = focusModes.isNotEmpty(),
                        modifier = Modifier.weight(1f),
                        onLongClick = {
                            if (focusModes.isNotEmpty()) focusOpen = !focusOpen
                            else openToggleSettings(NativeToggleKind.DND_FOCUS)
                        },
                    ) {
                        if (focusModes.isNotEmpty()) {
                            if (currentFocus != null) onFocus(null) else focusOpen = !focusOpen
                        } else {
                            ModQuickToggle.performNativeToggle(context, NativeToggleKind.DND_FOCUS, onNeedsSetup, showFeedback)
                        }
                    }

                    LiquidCcPill(
                        icon = Icons.Rounded.BatterySaver,
                        label = stringResource(R.string.cc_low_power_mode),
                        detail = stringResource(if (lowPowerOn) R.string.cc_state_on else R.string.cc_state_off),
                        on = lowPowerOn,
                        accent = FolioColors.IosYellow,
                        badgeInkWhenOn = FolioColors.LiquidIconOnWhite,
                        height = capsuleHeight,
                        modifier = Modifier.weight(1f),
                        onLongClick = { openToggleSettings(NativeToggleKind.LOW_POWER) },
                    ) {
                        ModQuickToggle.performNativeToggle(context, NativeToggleKind.LOW_POWER, onNeedsSetup, showFeedback)
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .ccLiquidEnter(5, panelOpen),
                    horizontalArrangement = Arrangement.spacedBy(gutter),
                ) {
                    LiquidCcPill(
                        icon = Icons.Rounded.WifiTethering,
                        label = stringResource(R.string.cc_personal_hotspot),
                        detail = stringResource(if (hotspotOn) R.string.cc_state_on else R.string.cc_state_off),
                        on = hotspotOn,
                        accent = FolioColors.IosGreen,
                        height = capsuleHeight,
                        modifier = Modifier.weight(1f),
                        onLongClick = { openToggleSettings(NativeToggleKind.HOTSPOT) },
                    ) {
                        ModQuickToggle.performNativeToggle(context, NativeToggleKind.HOTSPOT, onNeedsSetup, showFeedback)
                    }

                    LiquidCcPill(
                        icon = Icons.Rounded.Sensors,
                        label = stringResource(R.string.cc_quick_share),
                        detail = stringResource(R.string.cc_receiving_off),
                        on = false,
                        accent = FolioColors.IosBlue,
                        height = capsuleHeight,
                        modifier = Modifier.weight(1f),
                        onLongClick = { onOpenIntent(Intent(Settings.ACTION_WIRELESS_SETTINGS)) },
                    ) { openQuickShare(context, onOpenIntent) }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .ccLiquidEnter(6, panelOpen),
                    horizontalArrangement = Arrangement.spacedBy(gutter),
                ) {
                    LiquidCcPill(
                        icon = Icons.Rounded.Videocam,
                        label = stringResource(R.string.cc_screen_recording),
                        detail = stringResource(R.string.cc_tap_to_open),
                        on = false,
                        accent = FolioColors.IosRed,
                        height = capsuleHeight,
                        modifier = Modifier.weight(1f),
                    ) {
                        onOpenFirst(
                            R.string.cc_screen_recording,
                            listOf(
                                Intent("com.android.systemui.screenrecord.ScreenRecordDialog"), // english-only
                                Intent(MediaStore.Audio.Media.RECORD_SOUND_ACTION),
                                Intent(Settings.ACTION_DISPLAY_SETTINGS),
                            ),
                        )
                    }

                    LiquidCcPill(
                        icon = Icons.Rounded.Cast,
                        label = stringResource(R.string.screen_mirroring),
                        detail = stringResource(R.string.cc_state_off),
                        on = false,
                        accent = FolioColors.IosBlue,
                        height = capsuleHeight,
                        showChevron = true,
                        modifier = Modifier.weight(1f),
                    ) { onOpenFirst(R.string.screen_mirroring, listOf(Intent(Settings.ACTION_CAST_SETTINGS))) }
                }
            }
        }
    }
}

@Composable
private fun LiquidCcPill(
    icon: ImageVector,
    label: String,
    detail: String?,
    on: Boolean,
    accent: Color,
    height: Dp,
    modifier: Modifier = Modifier,
    badgeInkWhenOn: Color = Color.White,
    showChevron: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val reduce = LocalReduceMotion.current
    val shape: Shape = CircleShape

    val bg by animateColorAsState(
        targetValue = if (on) FolioColors.LiquidActiveWhite else FolioColors.LiquidGlassSurfaceDark,
        animationSpec = if (reduce) snap() else FolioMotion.spring(FolioMotion.Quick),
        label = "liquid cc pill bg", // english-only
    )
    val badgeBg by animateColorAsState(
        targetValue = if (on) accent else FolioColors.LiquidGlassSurface,
        animationSpec = if (reduce) snap() else FolioMotion.spring(FolioMotion.Quick),
        label = "liquid cc badge bg", // english-only
    )
    val titleColor = if (on) FolioColors.LiquidIconOnWhite else FolioColors.LiquidActiveWhite
    val subtitleColor = if (on) FolioColors.LiquidIconOnWhite.copy(alpha = 0.68f) else FolioColors.SecondaryLabel
    val stateText = detail?.takeIf { it.isNotBlank() } ?: stringResource(if (on) R.string.cc_state_on else R.string.cc_state_off)
    // Concentric badge sizing: outer radius = height / 2, inset = FolioSpace.MEDIUM (12.dp) -> inner radius = height/2 - 12.dp.
    val badgeSize = (height - FolioSpace.XXL.dp).coerceAtLeast(FolioSpace.HUGE.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .liquidSpringPress(pressed)
            .clip(shape)
            .background(bg)
            .then(if (on) Modifier else Modifier.background(FolioColors.LiquidGlassSurface))
            .border(
                width = FolioLiquid.RIM_WIDTH.dp,
                brush = FolioLiquid.specularRimBrush(highlighted = on || pressed),
                shape = shape,
            )
            .combinedClickable(
                interactionSource = source,
                indication = null,
                role = Role.Button,
                onLongClick = onLongClick,
                onClick = {
                    haptic.performHapticFeedback(if (!on) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                    onClick()
                },
            )
            .padding(horizontal = FolioSpace.MEDIUM.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = label
                stateDescription = stateText
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(badgeSize)
                .clip(CircleShape)
                .background(badgeBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (on) badgeInkWhenOn else FolioColors.LiquidIconOnGlass,
                modifier = Modifier.size(FolioLiquid.CC_CAPSULE_ICON_SIZE.dp),
            )
        }
        Spacer(Modifier.width(FolioSpace.COMPACT.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = label,
                    color = titleColor,
                    fontSize = FolioType.FOOTNOTE.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = FolioType.COMPACT.sp,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (showChevron && detail.isNullOrBlank()) {
                    Spacer(Modifier.width(FolioSpace.TINY.dp))
                    Icon(
                        imageVector = Icons.Rounded.UnfoldMore,
                        contentDescription = null,
                        tint = titleColor.copy(alpha = 0.50f),
                        modifier = Modifier.size(FolioSpace.COMFY.dp),
                    )
                }
            }
            if (!detail.isNullOrBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = detail,
                        color = subtitleColor,
                        fontSize = FolioType.CAPTION.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = FolioType.FOOTNOTE.sp,
                    )
                    if (showChevron) {
                        Spacer(Modifier.width(FolioSpace.HAIR.dp))
                        Icon(
                            imageVector = Icons.Rounded.UnfoldMore,
                            contentDescription = null,
                            tint = subtitleColor,
                            modifier = Modifier.size(FolioSpace.MEDIUM.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LiquidCcCircleButton(
    icon: ImageVector,
    label: String,
    on: Boolean,
    activeFill: Color,
    activeInk: Color,
    size: Dp,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val reduce = LocalReduceMotion.current
    val bg by animateColorAsState(
        targetValue = if (on) activeFill else FolioColors.LiquidGlassSurfaceDark,
        animationSpec = if (reduce) snap() else FolioMotion.spring(FolioMotion.Quick),
        label = "liquid cc circle bg", // english-only
    )
    val ink = if (on) activeInk else FolioColors.LiquidIconOnGlass
    val stateText = stringResource(if (on) R.string.cc_state_on else R.string.cc_state_off)

    Box(modifier, contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(size)
                .liquidSpringPress(pressed)
                .clip(CircleShape)
                .background(bg)
                .then(if (on) Modifier else Modifier.background(FolioColors.LiquidGlassSurface))
                .border(
                    width = FolioLiquid.RIM_WIDTH.dp,
                    brush = FolioLiquid.specularRimBrush(highlighted = on || pressed),
                    shape = CircleShape,
                )
                .combinedClickable(
                    interactionSource = source,
                    indication = null,
                    role = Role.Button,
                    onLongClick = onLongClick,
                    onClick = {
                        haptic.performHapticFeedback(if (!on) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                        onClick()
                    },
                )
                .semantics {
                    contentDescription = label
                    stateDescription = stateText
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = ink,
                modifier = Modifier.size(FolioLiquid.CC_TILE_ICON_SIZE.dp),
            )
        }
    }
}

@Composable
private fun Modifier.liquidSpringPress(pressed: Boolean): Modifier {
    val reduce = LocalReduceMotion.current
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reduce) FolioLiquid.PRESS_SCALE else 1f,
        animationSpec = if (reduce) snap() else FolioMotion.spring(FolioMotion.Control),
        label = "liquid spring press", // english-only
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

private fun Modifier.longPressOverlayTrigger(
    onLongPress: () -> Unit,
    onHaptic: () -> Unit,
): Modifier = pointerInput(onLongPress) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val timeout = viewConfiguration.longPressTimeoutMillis
        val interrupted = withTimeoutOrNull(timeout) {
            var done = false
            while (!done) {
                val event = awaitPointerEvent(PointerEventPass.Main)
                val change = event.changes.firstOrNull { it.id == down.id }
                if (change == null || !change.pressed ||
                    (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                ) {
                    done = true
                }
            }
            true
        }
        if (interrupted == null) {
            onHaptic()
            onLongPress()
        }
    }
}

@Composable
private fun Modifier.ccLiquidEnter(index: Int, open: Boolean): Modifier {
    if (LocalReduceMotion.current) return this
    val progress = remember { Animatable(if (open) 0f else 1f) }
    LaunchedEffect(open) {
        if (open) {
            progress.snapTo(0f)
            delay(index.coerceAtMost(6) * 14L)
            progress.animateTo(1f, FolioMotion.spring(FolioMotion.Quick))
        } else {
            progress.animateTo(0f, FolioMotion.spring(FolioMotion.Snap))
        }
    }
    return graphicsLayer {
        val p = progress.value.coerceIn(0f, 1f)
        alpha = p
        val s = 0.92f + 0.08f * p
        scaleX = s
        scaleY = s
    }
}

private fun openQuickShare(context: Context, onOpen: (Intent) -> Unit) {
    val pm = context.packageManager
    val candidates = listOf(
        Intent().setClassName("com.google.android.gms", "com.google.android.gms.nearby.sharing.ShareSheetActivity"), // english-only
        Intent().setClassName("com.google.android.gms", "com.google.android.gms.nearby.sharing.main.MainActivity"), // english-only
        Intent().setClassName("com.samsung.android.app.sharelive", "com.samsung.android.app.sharelive.presentation.main.MainActivity"), // english-only
        Intent("com.google.android.gms.SHARE_NEARBY"), // english-only
    )
    val found = candidates.firstOrNull { it.resolveActivity(pm) != null }
    if (found != null) onOpen(found)
    else onOpen(Intent(Settings.ACTION_WIRELESS_SETTINGS))
}

private fun openQrScanner(onOpenFirst: (Int, List<Intent>) -> Unit) {
    onOpenFirst(
        R.string.cc_qr_scanner,
        listOf(
            Intent("com.google.android.gms.mlkit.SCAN_BARCODE"), // english-only
            Intent().setClassName("com.google.ar.lens", "com.google.vr.apps.ornament.app.lens.LensLauncherActivity"), // english-only
            Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
        ),
    )
}

private fun openMusicRecognition(context: Context, onOpenFirst: (Int, List<Intent>) -> Unit) {
    val pm = context.packageManager
    val shazam = pm.getLaunchIntentForPackage("com.shazam.android") // english-only
        ?: pm.getLaunchIntentForPackage("com.shazam.encore.android") // english-only
    val intents = listOfNotNull(
        shazam,
        Intent("com.google.android.googlequicksearchbox.MUSIC_SEARCH"), // english-only
        Intent("com.google.android.as.MUSIC_SEARCH"), // english-only
        Intent("android.intent.action.VOICE_COMMAND"), // english-only
    )
    onOpenFirst(R.string.cc_music_recognition, intents)
}
