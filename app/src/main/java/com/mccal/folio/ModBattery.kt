package com.mccal.folio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

/*
 * Tellerium: battery.
 *
 * An infinite Compose transition asks for a new frame on every vsync, so a little looping decoration (music bars, a wave, a
 * "searching" sweep) keeps the whole window, and on LTPO screens the panel itself, at 90 or 120 Hz for as long as it is
 * on screen, over other apps too when it is drawn in an overlay. These loops only need to look alive, so they advance a
 * handful of times a second instead: the window draws ~12 frames a second, the display can drop to its low refresh rate,
 * and the CPU and GPU sleep between frames.
 */
internal object ModBattery {
    /** Frames a second for decorative loops. Enough to read as motion, a tenth of a 120 Hz screen's work. */
    const val DECOR_FPS = 12
}

/**
 * Live battery readout updated purely from system broadcasts (never tight polling).
 */
@Immutable
internal data class ModBatteryReading(
    val level: Int,
    val charging: Boolean,
    val powerSave: Boolean,
)

internal fun readBatterySnapshot(context: Context, batteryIntent: Intent? = null): ModBatteryReading {
    val intent = batteryIntent ?: runCatching {
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }.getOrNull()
    val rawLevel = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100)?.takeIf { it > 0 } ?: 100
    val pct = if (rawLevel >= 0) ((rawLevel * 100f) / scale).toInt().coerceIn(0, 100) else 100
    val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
    val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
    val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
        status == BatteryManager.BATTERY_STATUS_FULL ||
        plugged != 0
    val powerSave = runCatching {
        context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true
    }.getOrDefault(false)
    return ModBatteryReading(level = pct, charging = charging, powerSave = powerSave)
}

@Composable
internal fun rememberBatteryState(): ModBatteryReading {
    val context = LocalContext.current
    var reading by remember(context) { mutableStateOf(readBatterySnapshot(context)) }
    DisposableEffect(context) {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                val next = if (intent.action == Intent.ACTION_BATTERY_CHANGED) {
                    readBatterySnapshot(ctx, intent)
                } else {
                    readBatterySnapshot(ctx)
                }
                if (next != reading) reading = next
            }
        }
        runCatching {
            androidx.core.content.ContextCompat.registerReceiver(
                context,
                receiver,
                filter,
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    return reading
}

/**
 * iOS-style status bar battery capsule displaying live percentage (0-100%) in tabular numerals
 * with adaptive high-contrast text over green/yellow/red/white fills and a charging bolt.
 */
@Composable
internal fun IosBatteryCapsule(
    reading: ModBatteryReading,
    ink: Color,
    modifier: Modifier = Modifier,
) {
    val pct = reading.level.coerceIn(0, 100)
    val fillFraction = pct / 100f
    val fillColor = when {
        reading.charging -> FolioColors.IosGreen
        reading.powerSave -> FolioColors.IosYellow
        pct <= 20 -> FolioColors.IosRed
        else -> ink
    }
    val onFillInk = if (fillColor.luminance() > 0.45f) FolioColors.LiquidIconOnWhite else Color.White
    val onTrackInk = if (ink.luminance() > 0.45f) Color.White else FolioColors.LiquidIconOnWhite
    val trackColor = ink.copy(alpha = 0.24f)
    val borderColor = ink.copy(alpha = 0.45f)
    val capsuleShape = RoundedCornerShape(FolioSpace.TINY.dp)
    val nubShape = RoundedCornerShape(topEnd = FolioSpace.HAIR.dp, bottomEnd = FolioSpace.HAIR.dp)
    val a11yText = stringResource(
        if (reading.charging) R.string.battery_1_d_percent_charging else R.string.battery_1_d_percent,
        pct,
    )
    val label = stringResource(R.string.cc_percent, pct)

    Row(
        modifier = modifier.semantics(mergeDescendants = true) { contentDescription = a11yText },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FolioSpace.HAIR.dp),
    ) {
        Box(
            modifier = Modifier
                .width(FolioSpace.HUGE.dp + FolioSpace.TINY.dp)
                .height(FolioSpace.LARGE.dp)
                .clip(capsuleShape)
                .background(trackColor)
                .border(FolioLiquid.RIM_WIDTH.dp, borderColor, capsuleShape),
            contentAlignment = Alignment.CenterStart,
        ) {
            // Unfilled track text layer
            BatteryCapsuleContent(label, reading.charging, onTrackInk)
            // Filled progress clipped layer for crisp two-tone contrast at any % width
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(fillFraction)
                    .clip(capsuleShape)
                    .background(fillColor),
            ) {
                Box(
                    modifier = Modifier.width(FolioSpace.HUGE.dp + FolioSpace.TINY.dp).fillMaxHeight(),
                    contentAlignment = Alignment.Center,
                ) {
                    BatteryCapsuleContent(label, reading.charging, onFillInk)
                }
            }
        }
        Box(
            modifier = Modifier
                .width(FolioSpace.HAIR.dp)
                .height(FolioSpace.SMALL.dp)
                .background(borderColor, nubShape),
        )
    }
}

@Composable
private fun BatteryCapsuleContent(label: String, charging: Boolean, tint: Color) {
    Row(
        modifier = Modifier.fillMaxSize().padding(horizontal = FolioSpace.HAIR.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = tint,
            fontSize = FolioType.CAPTION.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = FolioType.CAPTION.sp,
            maxLines = 1,
            softWrap = false,
            style = TextStyle(fontFeatureSettings = "tnum"), // english-only
        )
        if (charging) {
            Icon(
                imageVector = Icons.Rounded.Bolt,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(FolioSpace.COMPACT.dp),
            )
        }
    }
}

/**
 * A 0..1 phase that loops every [periodMs], stepped [fps] times a second. It waits for a real frame before each step,
 * so it stops by itself while the window isn't drawing (screen off, app in the background) and only runs while the
 * lifecycle is at least STARTED. With [reverse], it goes 0..1..0 like RepeatMode.Reverse (one way per [periodMs]).
 */
@Composable
internal fun rememberLowRateLoop(periodMs: Int, fps: Int = ModBattery.DECOR_FPS, reverse: Boolean = false): State<Float> {
    val phase = remember { mutableFloatStateOf(0f) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(periodMs, fps, reverse, lifecycle) {
        val step = (1000L / fps.coerceIn(1, 60)).coerceAtLeast(16L)
        val period = periodMs.coerceAtLeast(1).toLong()
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val now = withFrameMillis { it }
                if (reverse) {
                    val t = (now % (period * 2)).toFloat() / period
                    phase.floatValue = if (t <= 1f) t else 2f - t
                } else phase.floatValue = (now % period).toFloat() / period
                delay(step)
            }
        }
    }
    return phase
}

@Immutable
internal data class AudioBatteryReading(
    val connected: Boolean = false,
    val name: String? = null,
    val percent: Int? = null,
)

@Composable
internal fun rememberAudioBatteryState(): AudioBatteryReading {
    val context = LocalContext.current
    var btName by remember { mutableStateOf<String?>(null) }
    var btLevel by remember { mutableStateOf<Int?>(null) }
    var connected by remember { mutableStateOf(false) }

    DisposableEffect(context) {
        val app = context.applicationContext
        fun refreshHeadset() {
            val found = AirPodsRoot.connectedHeadset(app)
            connected = found != null
            if (found != null) btName = found else if (btLevel == null) btName = null
        }
        refreshHeadset()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                when (intent.action) {
                    "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED" -> { // english-only
                        val lvl = intent.getIntExtra("android.bluetooth.device.extra.BATTERY_LEVEL", -1) // english-only
                        if (lvl in 0..100) btLevel = lvl
                    }
                    android.bluetooth.BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                        btLevel = null
                        refreshHeadset()
                    }
                    android.bluetooth.BluetoothDevice.ACTION_ACL_CONNECTED,
                    android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY -> refreshHeadset()
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction("android.bluetooth.device.action.BATTERY_LEVEL_CHANGED") // english-only
            addAction(android.bluetooth.BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(android.bluetooth.BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        }
        runCatching { app.registerReceiver(receiver, filter) }
        onDispose { runCatching { app.unregisterReceiver(receiver) } }
    }

    val airPodsState = AirPodsRoot.state.collectAsStateWithLifecycle().value.last
    val done = airPodsState as? AirPodsRead.Done
    val foundBattery = (done?.reading as? AirPodsReading.Found)?.battery
    val airPodsPercent = foundBattery?.let { it.overall ?: it.left ?: it.right }
    return AudioBatteryReading(
        connected = connected || done != null,
        name = done?.forName ?: btName,
        percent = airPodsPercent ?: btLevel,
    )
}
