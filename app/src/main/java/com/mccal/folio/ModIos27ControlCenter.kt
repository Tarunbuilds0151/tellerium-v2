package com.mccal.folio

import android.content.Context
import android.content.Intent
import android.provider.MediaStore
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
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

/*
 * Tellerium iOS 27 Control Center layout (Liquid Glass look):
 * - Left column: stacked Wi-Fi, Mobile Data, Bluetooth, and Quick Share pills.
 * - Right column: Not Playing media card + vertical Brightness & Volume sliders.
 * - Middle row: circular QR/Scanner, Flashlight, Rotation Lock, and Shazam/Music Recognition actions.
 * - Bottom 2-column grid: Focus, Low Power Mode, Personal Hotspot, Airplane Mode, Screen Recording, Screen Mirroring.
 */

private val LiquidPillFillOff = FolioColors.LiquidPillOff.copy(alpha = .58f)
private val LiquidPillBorder = Brush.linearGradient(
    listOf(Color.White.copy(alpha = .70f), Color.White.copy(alpha = .24f), Color.White.copy(alpha = .48f))
)

@Composable
internal fun Ios27LiquidControlCenter(
    status: DeviceStatus,
    controls: DeviceControls,
    media: IslandActivity.Media?,
    focusModes: List<FocusMode>,
    activeFocus: String?,
    onFocus: (String?) -> Unit,
    gridWidth: Dp,
    cell: Dp,
    gap: Dp,
    onOpenMedia: () -> Unit,
    onOpenIntent: (Intent) -> Unit,
    onOpenFirst: (Int, List<Intent>) -> Unit,
    onToggleRadio: (ModShizuku.Radio, ModQuickToggle.Tile?, Intent) -> Unit,
    brightnessSlider: @Composable (Dp) -> Unit,
    volumeSlider: @Composable (Dp) -> Unit,
) {
    val context = LocalContext.current
    var focusOpen by remember { mutableStateOf(false) }

    val wifiOn = ModRadioState.wifiOn ?: (status.wifiConnected && !status.airplane)
    val dataOn = !status.airplane && (ModRadioState.dataOn ?: ((status.cellularLevel ?: 0) > 0))
    val bluetoothOn = controls.bluetoothOn
    val currentFocus = focusModes.firstOrNull { it.id == activeFocus }

    val pillHeight = (cell * .72f).coerceIn(50.dp, 62.dp)
    val leftStackHeight = pillHeight * 4 + gap * 3
    val mediaHeight = (cell * 1.48f).coerceAtLeast(110.dp)
    val slidersHeight = (leftStackHeight - mediaHeight - gap).coerceAtLeast(cell * 1.4f)
    val columnWidth = (gridWidth - gap) / 2

    val wifiIntent = Intent(Settings.Panel.ACTION_WIFI)
    val dataIntent = Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
    val btIntent = Intent("android.settings.panel.action.BLUETOOTH").takeIf {
        it.resolveActivity(context.packageManager) != null
    } ?: Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
    val airplaneIntent = Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)
    val hotspotIntent = Intent("android.settings.TETHER_SETTINGS").takeIf {
        it.resolveActivity(context.packageManager) != null
    } ?: Intent(Settings.ACTION_WIRELESS_SETTINGS)

    Column(
        modifier = Modifier.width(gridWidth).testTag("ios27-cc"),
        verticalArrangement = Arrangement.spacedBy(gap + 2.dp),
    ) {
        // Row 1: Left stacked connectivity pills + Right media card and vertical sliders.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalAlignment = Alignment.Top,
        ) {
            Column(
                modifier = Modifier.width(columnWidth),
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                LiquidCcPill(
                    icon = Icons.Rounded.Wifi,
                    label = stringResource(R.string.wi_fi),
                    detail = if (wifiOn) status.wifiName ?: stringResource(R.string.state_on) else stringResource(R.string.state_off),
                    on = wifiOn,
                    accent = FolioColors.IosBlue,
                    height = pillHeight,
                    onLongClick = { onOpenIntent(wifiIntent) },
                ) { onToggleRadio(ModShizuku.Radio.WIFI, ModQuickToggle.Tile.WIFI, wifiIntent) }

                LiquidCcPill(
                    icon = Icons.Rounded.SignalCellularAlt,
                    label = stringResource(R.string.cc_mobile_data),
                    detail = if (dataOn) status.carrierName ?: stringResource(R.string.state_on) else stringResource(R.string.state_off),
                    on = dataOn,
                    accent = FolioColors.IosGreen,
                    height = pillHeight,
                    onLongClick = { onOpenIntent(dataIntent) },
                ) { onToggleRadio(ModShizuku.Radio.MOBILE_DATA, ModQuickToggle.Tile.MOBILE_DATA, dataIntent) }

                LiquidCcPill(
                    icon = Icons.Rounded.Bluetooth,
                    label = stringResource(R.string.bluetooth),
                    detail = stringResource(if (bluetoothOn) R.string.state_on else R.string.state_off),
                    on = bluetoothOn,
                    accent = FolioColors.IosBlue,
                    height = pillHeight,
                    onLongClick = { onOpenIntent(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) },
                ) {
                    if (!modToggle(context, ModShizuku.Radio.BLUETOOTH)) onOpenIntent(btIntent)
                }

                // Quick Share / Nearby Share in place of AirDrop.
                LiquidCcPill(
                    icon = Icons.Rounded.Sensors,
                    label = stringResource(R.string.cc_quick_share),
                    detail = stringResource(R.string.cc_quick_share),
                    on = false,
                    accent = FolioColors.IosBlue,
                    height = pillHeight,
                    onLongClick = { onOpenIntent(Intent(Settings.ACTION_WIRELESS_SETTINGS)) },
                ) { openQuickShare(context, onOpenIntent) }
            }

            Column(
                modifier = Modifier.width(columnWidth),
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                MediaTile(
                    media = media,
                    modifier = Modifier.fillMaxWidth().height(mediaHeight),
                    cell = cell,
                    onOpen = onOpenMedia,
                    slim = false,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(gap),
                ) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { brightnessSlider(slidersHeight) }
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { volumeSlider(slidersHeight) }
                }
            }
        }

        // Row 2: Circular quick-action buttons (QR/Scanner, Flashlight, Rotation Lock, Shazam/Music Recognition).
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            val circleSize = ((gridWidth - gap * 3) / 4).coerceIn(52.dp, 72.dp)
            LiquidCcCircleButton(
                icon = Icons.Rounded.QrCodeScanner,
                label = stringResource(R.string.cc_qr_scanner),
                on = false,
                accent = Color.White,
                size = circleSize,
                modifier = Modifier.weight(1f),
            ) { openQrScanner(context, onOpenFirst) }

            LiquidCcCircleButton(
                icon = Icons.Rounded.FlashlightOn,
                label = stringResource(R.string.flashlight),
                on = controls.torchOn,
                accent = FolioColors.IosBlue,
                size = circleSize,
                modifier = Modifier.weight(1f),
            ) { controls.toggleTorch() }

            LiquidCcCircleButton(
                icon = Icons.Rounded.ScreenLockRotation,
                label = stringResource(R.string.rotation_lock),
                on = controls.rotationLocked,
                accent = FolioColors.IosRed,
                size = circleSize,
                modifier = Modifier.weight(1f),
            ) { if (!controls.toggleRotationLock()) onOpenIntent(controls.writeSettingsIntent()) }

            LiquidCcCircleButton(
                icon = Icons.Rounded.GraphicEq,
                label = stringResource(R.string.cc_music_recognition),
                on = false,
                accent = FolioColors.IosBlue,
                size = circleSize,
                modifier = Modifier.weight(1f),
            ) { openMusicRecognition(context, onOpenFirst) }
        }

        // Optional Focus picker sheet expanded inline when Focus pill is tapped.
        if (focusOpen && focusModes.isNotEmpty()) {
            val focusCardShape = RoundedCornerShape(FolioRadius.LIQUID_CARD.dp)
            Column(
                modifier = Modifier.fillMaxWidth().clip(focusCardShape)
                    .background(LiquidPillFillOff)
                    .border(1.dp, LiquidPillBorder, focusCardShape)
                    .glossyGlass(focusCardShape, .85f)
                    .padding(vertical = FolioSpace.SMALL.dp),
            ) {
                focusModes.forEach { mode ->
                    val on = mode.id == activeFocus
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onFocus(if (on) null else mode.id); focusOpen = false }
                            .padding(horizontal = FolioSpace.COMFY.dp, vertical = FolioSpace.SMALL.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RoundToggle(mode.icon(), mode.name, on, Color(mode.color), 36.dp) {
                            onFocus(if (on) null else mode.id); focusOpen = false
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(mode.name, color = Color.White, fontSize = FolioType.SUBHEAD.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        if (on) Text(stringResource(R.string.on), color = FolioGlass.secondary, fontSize = FolioType.FOOTNOTE.sp)
                    }
                }
            }
        }

        // Row 3–5: Bottom 2-column pill grid (Focus, Low Power Mode, Personal Hotspot, Airplane Mode, Screen Recording, Screen Mirroring).
        val bottomPillH = (cell * .72f).coerceIn(50.dp, 60.dp)
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                LiquidCcPill(
                    icon = currentFocus?.icon() ?: Icons.Rounded.DarkMode,
                    label = currentFocus?.name ?: stringResource(R.string.focus),
                    detail = if (currentFocus != null) stringResource(R.string.state_on) else null,
                    on = currentFocus != null,
                    accent = currentFocus?.let { Color(it.color) } ?: FolioColors.IosPurple,
                    height = bottomPillH,
                    modifier = Modifier.weight(1f),
                    onLongClick = { if (focusModes.isNotEmpty()) focusOpen = !focusOpen },
                ) {
                    if (focusModes.isNotEmpty()) {
                        if (currentFocus != null) onFocus(null) else focusOpen = !focusOpen
                    } else if (!controls.toggleDnd()) {
                        onOpenIntent(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                    }
                }

                LiquidCcPill(
                    icon = Icons.Rounded.BatterySaver,
                    label = stringResource(R.string.cc_low_power_mode),
                    detail = stringResource(if (controls.powerSaveOn) R.string.state_on else R.string.state_off),
                    on = controls.powerSaveOn,
                    accent = FolioColors.IosYellow,
                    height = bottomPillH,
                    modifier = Modifier.weight(1f),
                    onLongClick = { onOpenIntent(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)) },
                ) { onOpenIntent(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)) }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                LiquidCcPill(
                    icon = Icons.Rounded.WifiTethering,
                    label = stringResource(R.string.cc_personal_hotspot),
                    detail = null,
                    on = false,
                    accent = FolioColors.IosGreen,
                    height = bottomPillH,
                    modifier = Modifier.weight(1f),
                ) { onOpenIntent(hotspotIntent) }

                LiquidCcPill(
                    icon = Icons.Rounded.AirplanemodeActive,
                    label = stringResource(R.string.airplane_mode_2),
                    detail = stringResource(if (status.airplane) R.string.state_on else R.string.state_off),
                    on = status.airplane,
                    accent = FolioColors.IosOrange,
                    height = bottomPillH,
                    modifier = Modifier.weight(1f),
                    onLongClick = { onOpenIntent(airplaneIntent) },
                ) { onToggleRadio(ModShizuku.Radio.AIRPLANE, ModQuickToggle.Tile.AIRPLANE, airplaneIntent) }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                LiquidCcPill(
                    icon = Icons.Rounded.Videocam,
                    label = stringResource(R.string.cc_screen_recording),
                    detail = null,
                    on = false,
                    accent = FolioColors.IosRed,
                    height = bottomPillH,
                    modifier = Modifier.weight(1f),
                ) {
                    onOpenFirst(
                        R.string.cc_screen_recording,
                        listOf(
                            Intent("com.android.systemui.screenrecord.ScreenRecordDialog"),
                            Intent(MediaStore.Audio.Media.RECORD_SOUND_ACTION),
                            Intent(Settings.ACTION_DISPLAY_SETTINGS),
                        ),
                    )
                }

                LiquidCcPill(
                    icon = Icons.Rounded.Cast,
                    label = stringResource(R.string.screen_mirroring),
                    detail = null,
                    on = false,
                    accent = FolioColors.IosBlue,
                    height = bottomPillH,
                    modifier = Modifier.weight(1f),
                ) { onOpenFirst(R.string.screen_mirroring, listOf(Intent(Settings.ACTION_CAST_SETTINGS))) }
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
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val reduce = LocalReduceMotion.current
    val shape: Shape = CircleShape

    val scale by animateFloatAsState(
        if (pressed && !reduce) .94f else 1f,
        if (reduce) snap() else FolioMotion.spring(if (pressed) PressFeedback.LIQUID_PRESS else PressFeedback.LIQUID_RELEASE),
        label = "liquid cc pill scale",
    )
    val bg by animateColorAsState(
        if (on) Color.White.copy(alpha = .94f) else LiquidPillFillOff,
        if (reduce) snap() else FolioMotion.spring(FolioMotion.Quick),
        label = "liquid cc pill bg",
    )
    val badgeBg by animateColorAsState(
        if (on) accent else Color.White.copy(alpha = .14f),
        if (reduce) snap() else FolioMotion.spring(FolioMotion.Quick),
        label = "liquid cc badge bg",
    )
    val titleColor = if (on) FolioColors.LiquidOnInk else Color.White
    val subtitleColor = if (on) FolioColors.LiquidOnInk.copy(alpha = .66f) else Color.White.copy(alpha = .62f)
    val stateText = detail ?: stringResource(if (on) R.string.state_on else R.string.state_off)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(shape)
            .background(bg)
            .border(1.dp, LiquidPillBorder, shape)
            .glossyGlass(shape, if (on) .52f else .92f)
            .combinedClickable(
                interactionSource = source,
                indication = null,
                role = Role.Button,
                onLongClick = onLongClick,
                onClick = {
                    haptic.performHapticFeedback(
                        if (!on) androidx.compose.ui.hapticfeedback.HapticFeedbackType.ToggleOn
                        else androidx.compose.ui.hapticfeedback.HapticFeedbackType.ToggleOff
                    )
                    onClick()
                },
            )
            .padding(horizontal = 9.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = label
                stateDescription = stateText
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size((height * .66f).coerceIn(32.dp, 40.dp)).clip(CircleShape).background(badgeBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text(
                label,
                color = titleColor,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 14.sp,
            )
            if (!detail.isNullOrBlank()) {
                Text(
                    detail,
                    color = subtitleColor,
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 12.sp,
                )
            }
        }
    }
}

@Composable
private fun LiquidCcCircleButton(
    icon: ImageVector,
    label: String,
    on: Boolean,
    accent: Color,
    size: Dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val reduce = LocalReduceMotion.current
    val scale by animateFloatAsState(
        if (pressed && !reduce) .90f else 1f,
        if (reduce) snap() else FolioMotion.spring(if (pressed) PressFeedback.LIQUID_PRESS else PressFeedback.LIQUID_RELEASE),
        label = "liquid cc circle scale",
    )
    val bg by animateColorAsState(
        if (on) Color.White.copy(alpha = .94f) else LiquidPillFillOff,
        if (reduce) snap() else FolioMotion.spring(FolioMotion.Quick),
        label = "liquid cc circle bg",
    )
    val ink = if (on) (if (accent == Color.White) FolioColors.LiquidOnInk else accent) else Color.White
    val stateText = stringResource(if (on) R.string.state_on else R.string.state_off)
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(size)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .clip(CircleShape)
                .background(bg)
                .border(1.dp, LiquidPillBorder, CircleShape)
                .glossyGlass(CircleShape, if (on) .52f else .95f)
                .clickable(interactionSource = source, indication = null, role = Role.Button) {
                    haptic.performHapticFeedback(
                        if (!on) androidx.compose.ui.hapticfeedback.HapticFeedbackType.ToggleOn
                        else androidx.compose.ui.hapticfeedback.HapticFeedbackType.ToggleOff
                    )
                    onClick()
                }
                .semantics {
                    contentDescription = label
                    stateDescription = stateText
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = ink, modifier = Modifier.size(size * .42f))
        }
    }
}

private fun openQuickShare(context: Context, onOpen: (Intent) -> Unit) {
    val pm = context.packageManager
    val candidates = listOf(
        Intent().setClassName("com.google.android.gms", "com.google.android.gms.nearby.sharing.ShareSheetActivity"),
        Intent().setClassName("com.google.android.gms", "com.google.android.gms.nearby.sharing.main.MainActivity"),
        Intent().setClassName("com.samsung.android.app.sharelive", "com.samsung.android.app.sharelive.presentation.main.MainActivity"),
        Intent("com.google.android.gms.SHARE_NEARBY"),
    )
    val found = candidates.firstOrNull { it.resolveActivity(pm) != null }
    if (found != null) onOpen(found)
    else onOpen(Intent(Settings.ACTION_WIRELESS_SETTINGS))
}

private fun openQrScanner(context: Context, onOpenFirst: (Int, List<Intent>) -> Unit) {
    onOpenFirst(
        R.string.cc_qr_scanner,
        listOf(
            Intent("com.google.android.gms.mlkit.SCAN_BARCODE"),
            Intent().setClassName("com.google.ar.lens", "com.google.vr.apps.ornament.app.lens.LensLauncherActivity"),
            Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
        ),
    )
}

private fun openMusicRecognition(context: Context, onOpenFirst: (Int, List<Intent>) -> Unit) {
    val pm = context.packageManager
    val shazam = pm.getLaunchIntentForPackage("com.shazam.android")
    val intents = listOfNotNull(
        shazam,
        Intent("com.google.android.googlequicksearchbox.MUSIC_SEARCH"),
        Intent("android.intent.action.VOICE_COMMAND"),
    )
    onOpenFirst(R.string.cc_music_recognition, intents)
}
