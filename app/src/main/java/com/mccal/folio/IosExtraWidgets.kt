package com.mccal.folio

import android.Manifest
import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Process
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.json.JSONArray
import org.json.JSONObject
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Calendar
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

internal const val IOS_ANALOG_CLOCK_WIDGET = -13
internal const val IOS_WORLD_CLOCK_WIDGET = -14
internal const val IOS_BATTERIES_WIDGET = -15
internal const val IOS_NOTES_WIDGET = -16
internal const val IOS_REMINDERS_WIDGET = -17
internal const val IOS_NOW_PLAYING_WIDGET = -18
internal const val IOS_ACTIVITY_WIDGET = -19

private const val PREFS_WIDGETS = "ios_widgets_prefs"
private const val KEY_NOTE_TEXT = "quick_note"
private const val KEY_REMINDERS_JSON = "reminders_json"
private const val KEY_STEP_DAY = "steps_day"
private const val KEY_STEP_BASELINE = "steps_baseline"
private const val KEY_STEP_TODAY = "steps_today"

internal fun isIosExtraWidget(id: Int): Boolean = id in IOS_ACTIVITY_WIDGET..IOS_ANALOG_CLOCK_WIDGET

internal fun iosExtraWidgetConstraints(id: Int): WidgetSpanConstraints? {
    if (!isIosExtraWidget(id)) return null
    val wideDefault = id == IOS_WORLD_CLOCK_WIDGET || id == IOS_NOW_PLAYING_WIDGET
    return WidgetSpanConstraints(
        preferred = WidgetSpan(if (wideDefault) GRID_COLUMNS else 2, 2),
        minimum = WidgetSpan(2, 2),
        maximum = WidgetSpan(GRID_COLUMNS, 2),
        canResizeHorizontally = true,
        canResizeVertically = false,
    )
}

internal fun iosExtraWidgetLabel(context: Context, id: Int): String = when (id) {
    IOS_ANALOG_CLOCK_WIDGET -> context.getString(R.string.widget_clock_analog)
    IOS_WORLD_CLOCK_WIDGET -> context.getString(R.string.widget_world_clock)
    IOS_BATTERIES_WIDGET -> context.getString(R.string.widget_batteries)
    IOS_NOTES_WIDGET -> context.getString(R.string.widget_notes)
    IOS_REMINDERS_WIDGET -> context.getString(R.string.widget_reminders)
    IOS_NOW_PLAYING_WIDGET -> context.getString(R.string.widget_now_playing)
    IOS_ACTIVITY_WIDGET -> context.getString(R.string.widget_activity)
    else -> context.getString(R.string.widget)
}

internal fun iosExtraWidgetCatalogEntries(context: Context): List<Triple<Int, String, ImageVector>> = listOf(
    Triple(IOS_ANALOG_CLOCK_WIDGET, context.getString(R.string.widget_clock_analog), Icons.Rounded.Schedule),
    Triple(IOS_WORLD_CLOCK_WIDGET, context.getString(R.string.widget_world_clock), Icons.Rounded.Public),
    Triple(IOS_BATTERIES_WIDGET, context.getString(R.string.widget_batteries), Icons.Rounded.Bolt),
    Triple(IOS_NOTES_WIDGET, context.getString(R.string.widget_notes), Icons.Rounded.Edit),
    Triple(IOS_REMINDERS_WIDGET, context.getString(R.string.widget_reminders), Icons.Rounded.CheckCircle),
    Triple(IOS_NOW_PLAYING_WIDGET, context.getString(R.string.widget_now_playing), Icons.Rounded.MusicNote),
    Triple(IOS_ACTIVITY_WIDGET, context.getString(R.string.widget_activity), Icons.AutoMirrored.Rounded.DirectionsWalk),
)

@Composable
internal fun IosExtraWidgetCard(id: Int, opensApp: Boolean, onTap: () -> Unit, onAdd: () -> Unit) {
    when (id) {
        IOS_ANALOG_CLOCK_WIDGET -> IosAnalogClockWidget(onTap)
        IOS_WORLD_CLOCK_WIDGET -> IosWorldClockWidget(onTap)
        IOS_BATTERIES_WIDGET -> IosBatteriesWidget(onAdd)
        IOS_NOTES_WIDGET -> IosNotesWidget(interactive = opensApp, onEdit = onAdd)
        IOS_REMINDERS_WIDGET -> IosRemindersWidget(interactive = opensApp, onEdit = onAdd)
        IOS_NOW_PLAYING_WIDGET -> IosNowPlayingWidget(interactive = opensApp, onTap = onTap)
        IOS_ACTIVITY_WIDGET -> IosActivityWidget(interactive = opensApp, onFallbackEdit = onAdd)
    }
}

@Composable
private fun IosWidgetGlassShell(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    paddingDp: Int = FolioLiquid.WIDGET_CONCENTRIC_PAD_DP,
    content: @Composable BoxWithConstraintsScope.(wide: Boolean) -> Unit,
) {
    val shape = RoundedCornerShape(FolioRadius.LIQUID_CARD.dp)
    Box(
        modifier
            .fillMaxSize()
            .clip(shape)
            .liquidContainerGlass(shape, cornerDp = FolioRadius.LIQUID_CARD.dp)
            .widgetTap(onClick),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val scale = (minOf(maxWidth, maxHeight) / 150.dp).coerceIn(.65f, 1f)
            val density = LocalDensity.current
            val wide = maxWidth >= FolioLiquid.WIDGET_WIDE_BREAKPOINT_DP.dp
            CompositionLocalProvider(
                LocalDensity provides Density(density.density * scale, minOf(density.fontScale, GLANCE_MAX_FONT_SCALE)),
            ) {
                BoxWithConstraints(Modifier.fillMaxSize().padding(paddingDp.dp)) {
                    content(wide)
                }
            }
        }
    }
}

@Composable
internal fun IosAnalogClockWidget(onClick: () -> Unit) {
    val context = LocalContext.current
    val time = currentTime()
    val is24 = android.text.format.DateFormat.is24HourFormat(context)
    val city = remember { ZoneId.systemDefault().id.substringAfterLast('/').replace('_', ' ') }
    val alarm = remember(time.hour, time.minute) {
        UpNext.nextAlarm(context)?.takeIf { it - System.currentTimeMillis() in 0..(24 * 3_600_000L) }
    }
    val timePattern = if (is24) "HH:mm" else "h:mm" // english-only
    val datePattern = stringResource(R.string.eeee_mmmm_d)

    IosWidgetGlassShell(onClick = onClick, modifier = Modifier.testTag("widget-ios-analog-clock")) { wide ->
        val clockDial: @Composable (Modifier) -> Unit = { dialModifier ->
            Canvas(dialModifier) {
                val r = min(size.width, size.height) * 0.48f
                val cx = size.width * 0.5f
                val cy = size.height * 0.5f
                drawCircle(color = FolioColors.IosClockFaceDark, radius = r, center = Offset(cx, cy))
                drawCircle(
                    color = FolioColors.LiquidGlassRimTopLeft,
                    radius = r,
                    center = Offset(cx, cy),
                    style = Stroke(width = 1.2.dp.toPx()),
                )
                for (i in 0 until 12) {
                    val angleRad = Math.toRadians((i * 30.0) - 90.0)
                    val major = i % 3 == 0
                    val inner = r * (if (major) 0.72f else 0.80f)
                    val outer = r * 0.90f
                    drawLine(
                        color = Color.White.copy(alpha = if (major) 0.92f else 0.45f),
                        start = Offset(cx + (cos(angleRad) * inner).toFloat(), cy + (sin(angleRad) * inner).toFloat()),
                        end = Offset(cx + (cos(angleRad) * outer).toFloat(), cy + (sin(angleRad) * outer).toFloat()),
                        strokeWidth = (if (major) 2.2f else 1.2f).dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
                val hourAngle = ((time.hour % 12) + time.minute / 60f) * 30f
                val minuteAngle = time.minute * 6f
                rotate(degrees = hourAngle, pivot = Offset(cx, cy)) {
                    drawLine(
                        color = FolioColors.LiquidActiveWhite,
                        start = Offset(cx, cy + r * 0.08f),
                        end = Offset(cx, cy - r * 0.50f),
                        strokeWidth = 3.2.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
                rotate(degrees = minuteAngle, pivot = Offset(cx, cy)) {
                    drawLine(
                        color = FolioColors.LiquidActiveWhite,
                        start = Offset(cx, cy + r * 0.12f),
                        end = Offset(cx, cy - r * 0.74f),
                        strokeWidth = 2.2.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
                drawCircle(color = FolioColors.IosOrange, radius = 3.4.dp.toPx(), center = Offset(cx, cy))
            }
        }

        if (wide) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                clockDial(Modifier.fillMaxHeight().aspectRatio(1f))
                Spacer(Modifier.width(FolioSpace.LARGE.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                    Text(
                        city.uppercase(),
                        color = FolioColors.SecondaryLabel,
                        fontSize = FolioType.CAPTION.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        time.format(DateTimeFormatter.ofPattern(timePattern)),
                        color = FolioColors.LiquidActiveWhite,
                        fontSize = FolioType.TITLE.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TextStyle(fontFeatureSettings = "tnum"), // english-only
                        maxLines = 1,
                    )
                    Text(
                        time.format(DateTimeFormatter.ofPattern(datePattern)),
                        color = FolioColors.SecondaryLabel,
                        fontSize = FolioType.FOOTNOTE.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    alarm?.let {
                        val alarmText = Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern(timePattern))
                        Text(alarmText, color = FolioColors.IosOrange, fontSize = FolioType.CAPTION.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                clockDial(Modifier.weight(1f).fillMaxWidth().aspectRatio(1f, matchHeightConstraintsFirst = true))
                Spacer(Modifier.height(FolioSpace.TINY.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        city,
                        color = FolioColors.SecondaryLabel,
                        fontSize = FolioType.CAPTION.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        time.format(DateTimeFormatter.ofPattern(timePattern)),
                        color = FolioColors.LiquidActiveWhite,
                        fontSize = FolioType.CAPTION.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TextStyle(fontFeatureSettings = "tnum"), // english-only
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
internal fun IosWorldClockWidget(onClick: () -> Unit) {
    val context = LocalContext.current
    val now = currentTime()
    val is24 = android.text.format.DateFormat.is24HourFormat(context)
    val pattern = if (is24) "HH:mm" else "h:mm" // english-only
    val sameOffset = stringResource(R.string.widget_world_offset_same)

    val cities = listOf(
        stringResource(R.string.widget_world_city_local) to ZoneId.systemDefault(),
        stringResource(R.string.widget_world_city_london) to ZoneId.of("Europe/London"), // english-only
        stringResource(R.string.widget_world_city_tokyo) to ZoneId.of("Asia/Tokyo"), // english-only
        stringResource(R.string.widget_world_city_ny) to ZoneId.of("America/New_York"), // english-only
    )
    val localOffsetSec = remember(now.hour, now.minute) { ZonedDateTime.now().offset.totalSeconds }

    IosWidgetGlassShell(onClick = onClick, modifier = Modifier.testTag("widget-ios-world-clock")) { wide ->
        val shown = if (wide) cities else cities.take(2)
        if (wide) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(FolioSpace.SMALL.dp)) {
                shown.forEach { (label, zone) ->
                    val zoned = ZonedDateTime.now(zone)
                    val deltaHours = (zoned.offset.totalSeconds - localOffsetSec) / 3600
                    val isDay = zoned.hour in 6..18
                    val offsetText = if (deltaHours == 0) sameOffset else if (deltaHours > 0) "+${deltaHours}h" else "${deltaHours}h" // english-only
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(FolioRadius.CARD.dp))
                            .background(FolioColors.LiquidGlassSurface)
                            .padding(FolioSpace.SMALL.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                if (isDay) Icons.Rounded.WbSunny else Icons.Rounded.NightsStay,
                                null,
                                tint = if (isDay) FolioColors.WeatherSunGold else FolioColors.Cyan,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(FolioSpace.TINY.dp))
                            Text(offsetText, color = FolioColors.SecondaryLabel, fontSize = FolioType.CAPTION.sp, maxLines = 1)
                        }
                        Column {
                            Text(
                                label,
                                color = FolioColors.LiquidActiveWhite,
                                fontSize = FolioType.FOOTNOTE.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                zoned.format(DateTimeFormatter.ofPattern(pattern)),
                                color = FolioColors.LiquidActiveWhite,
                                fontSize = FolioType.TITLE3.sp,
                                fontWeight = FontWeight.Bold,
                                style = TextStyle(fontFeatureSettings = "tnum"), // english-only
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                Text(
                    stringResource(R.string.widget_world_clock).uppercase(),
                    color = FolioColors.SecondaryLabel,
                    fontSize = FolioType.CAPTION.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
                shown.forEach { (label, zone) ->
                    val zoned = ZonedDateTime.now(zone)
                    val isDay = zoned.hour in 6..18
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                if (isDay) Icons.Rounded.WbSunny else Icons.Rounded.NightsStay,
                                null,
                                tint = if (isDay) FolioColors.WeatherSunGold else FolioColors.Cyan,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(FolioSpace.TINY.dp))
                            Text(label, color = FolioColors.LiquidActiveWhite, fontSize = FolioType.SUBHEAD.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(
                            zoned.format(DateTimeFormatter.ofPattern(pattern)),
                            color = FolioColors.LiquidActiveWhite,
                            fontSize = FolioType.BODY.sp,
                            fontWeight = FontWeight.Bold,
                            style = TextStyle(fontFeatureSettings = "tnum"), // english-only
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun IosBatteriesWidget(onClick: () -> Unit) {
    val phone = rememberBatteryState()
    val audio = rememberAudioBatteryState()
    val phoneColor = when {
        phone.charging -> FolioColors.IosGreen
        phone.powerSave -> FolioColors.IosYellow
        phone.level <= 20 -> FolioColors.IosRed
        else -> FolioColors.IosGreen
    }
    val audioPercent = audio.percent
    val audioColor = when {
        audioPercent != null && audioPercent <= 20 -> FolioColors.IosRed
        audioPercent != null -> FolioColors.IosBlue
        audio.connected -> FolioColors.IosBlue
        else -> FolioColors.SecondaryLabel
    }

    IosWidgetGlassShell(onClick = onClick, modifier = Modifier.testTag("widget-ios-batteries")) { wide ->
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
            Text(
                stringResource(R.string.widget_batteries).uppercase(),
                color = FolioColors.SecondaryLabel,
                fontSize = FolioType.CAPTION.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
            Row(
                Modifier.fillMaxWidth().weight(1f),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BatteryProgressRing(
                    fraction = (phone.level / 100f).coerceIn(0f, 1f),
                    color = phoneColor,
                    icon = if (phone.charging) Icons.Rounded.Bolt else Icons.Rounded.PhoneAndroid,
                    valueText = "${phone.level}%", // english-only
                    label = stringResource(R.string.widget_battery_phone),
                    modifier = Modifier.weight(1f),
                )
                BatteryProgressRing(
                    fraction = ((audioPercent ?: if (audio.connected) 100 else 0) / 100f).coerceIn(0f, 1f),
                    color = audioColor,
                    icon = Icons.Rounded.Headphones,
                    valueText = audioPercent?.let { "$it%" } ?: if (audio.connected) "•" else "—", // english-only
                    label = audio.name ?: if (audio.connected) stringResource(R.string.widget_battery_audio) else stringResource(R.string.widget_battery_no_audio),
                    modifier = Modifier.weight(1f),
                )
                if (wide) {
                    BatteryProgressRing(
                        fraction = if (phone.powerSave) 1f else (phone.level / 100f).coerceIn(0f, 1f),
                        color = if (phone.powerSave) FolioColors.IosYellow else FolioColors.Cyan,
                        icon = Icons.Rounded.BatterySaver,
                        valueText = if (phone.powerSave) stringResource(R.string.on) else stringResource(R.string.off),
                        label = stringResource(R.string.widget_battery_saver_short),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun BatteryProgressRing(
    fraction: Float,
    color: Color,
    icon: ImageVector,
    valueText: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier.padding(horizontal = FolioSpace.TINY.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = FolioLiquid.WIDGET_RING_STROKE_DP.dp.toPx()
                val pad = stroke / 2f
                val arcSize = Size(size.width - stroke, size.height - stroke)
                drawArc(
                    color = FolioColors.IosRingTrack,
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = Offset(pad, pad),
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
                if (fraction > 0f) {
                    drawArc(
                        color = color,
                        startAngle = -90f,
                        sweepAngle = 360f * fraction.coerceIn(0f, 1f),
                        useCenter = false,
                        topLeft = Offset(pad, pad),
                        size = arcSize,
                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                    )
                }
            }
            Icon(icon, null, tint = FolioColors.LiquidActiveWhite, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.height(FolioSpace.TINY.dp))
        Text(
            valueText,
            color = FolioColors.LiquidActiveWhite,
            fontSize = FolioType.FOOTNOTE.sp,
            fontWeight = FontWeight.Bold,
            style = TextStyle(fontFeatureSettings = "tnum"), // english-only
            maxLines = 1,
        )
        Text(
            label,
            color = FolioColors.SecondaryLabel,
            fontSize = FolioType.CAPTION.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun IosNotesWidget(interactive: Boolean, onEdit: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.applicationContext.getSharedPreferences(PREFS_WIDGETS, Context.MODE_PRIVATE) }
    var noteText by remember { mutableStateOf(prefs.getString(KEY_NOTE_TEXT, "") ?: "") }
    var editingNote by remember { mutableStateOf(false) }
    val homeEdit = LocalHomeEdit.current

    val shape = RoundedCornerShape(FolioRadius.LIQUID_CARD.dp)
    val headerBrush = Brush.verticalGradient(listOf(FolioColors.IosNotesHeaderTop, FolioColors.IosNotesHeaderBottom))

    Column(
        Modifier
            .fillMaxSize()
            .clip(shape)
            .liquidContainerGlass(shape, cornerDp = FolioRadius.LIQUID_CARD.dp)
            .widgetTap {
                if (!interactive || homeEdit.active) onEdit() else editingNote = true
            }
            .testTag("widget-ios-notes"),
    ) {
        Row(
            Modifier.fillMaxWidth().background(headerBrush).padding(horizontal = FolioSpace.MEDIUM.dp, vertical = FolioSpace.SMALL.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                stringResource(R.string.widget_notes),
                color = FolioColors.LiquidOnInk,
                fontSize = FolioType.SUBHEAD.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
            Icon(Icons.Rounded.Edit, null, tint = FolioColors.LiquidOnInk.copy(alpha = .75f), modifier = Modifier.size(16.dp))
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(FolioLiquid.WIDGET_CONCENTRIC_PAD_DP.dp)) {
            val wide = maxWidth >= FolioLiquid.WIDGET_WIDE_BREAKPOINT_DP.dp
            Text(
                text = noteText.ifBlank { stringResource(R.string.widget_notes_placeholder) },
                color = if (noteText.isBlank()) FolioColors.SecondaryLabel else FolioColors.LiquidActiveWhite,
                fontSize = FolioType.SUBHEAD.sp,
                lineHeight = 19.sp,
                maxLines = if (wide) 5 else 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }

    if (editingNote) {
        var draft by remember(noteText) { mutableStateOf(noteText) }
        val dialogShape = RoundedCornerShape(FolioRadius.LIQUID_OVERLAY.dp)
        Dialog(onDismissRequest = { editingNote = false }) {
            Surface(
                Modifier.fillMaxWidth().clip(dialogShape)
                    .liquidContainerGlass(dialogShape, cornerDp = FolioRadius.LIQUID_OVERLAY.dp),
                shape = dialogShape,
                color = FolioColors.SecondaryBackground.copy(alpha = .94f),
            ) {
                Column(Modifier.padding(FolioSpace.LARGE.dp), verticalArrangement = Arrangement.spacedBy(FolioSpace.MEDIUM.dp)) {
                    Text(
                        stringResource(R.string.widget_notes_edit_title),
                        color = FolioColors.IosYellow,
                        fontSize = FolioType.TITLE3.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 112.dp, max = 200.dp)
                            .clip(RoundedCornerShape(FolioRadius.CARD.dp))
                            .background(Color.White.copy(alpha = .08f))
                            .padding(FolioSpace.MEDIUM.dp),
                    ) {
                        if (draft.isEmpty()) {
                            Text(stringResource(R.string.widget_notes_hint), color = FolioColors.SecondaryLabel, fontSize = FolioType.BODY.sp)
                        }
                        BasicTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            modifier = Modifier.fillMaxWidth(),
                            textStyle = TextStyle(color = Color.White, fontSize = FolioType.BODY.sp),
                            cursorBrush = SolidColor(FolioColors.IosYellow),
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        if (draft.isNotEmpty()) {
                            TextButton(onClick = { draft = "" }) {
                                Text(stringResource(R.string.clear), color = FolioColors.SecondaryLabel)
                            }
                        }
                        TextButton(onClick = { editingNote = false }) {
                            Text(stringResource(R.string.cancel), color = FolioColors.SecondaryLabel)
                        }
                        TextButton(onClick = {
                            noteText = draft.trimEnd()
                            prefs.edit().putString(KEY_NOTE_TEXT, noteText).apply()
                            editingNote = false
                        }) {
                            Text(stringResource(R.string.save), color = LocalAccent.current.ink, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

private data class ReminderEntry(val id: Long, val title: String, val done: Boolean)

private fun loadReminders(context: Context): List<ReminderEntry> {
    val raw = context.applicationContext.getSharedPreferences(PREFS_WIDGETS, Context.MODE_PRIVATE)
        .getString(KEY_REMINDERS_JSON, null) ?: return emptyList()
    return runCatching {
        val arr = JSONArray(raw)
        List(arr.length()) { i ->
            val obj = arr.getJSONObject(i)
            ReminderEntry(
                id = obj.optLong("i", i.toLong()),
                title = obj.optString("t", ""),
                done = obj.optBoolean("d", false),
            )
        }.filter { it.title.isNotBlank() }
    }.getOrDefault(emptyList())
}

private fun saveReminders(context: Context, items: List<ReminderEntry>) {
    val arr = JSONArray()
    items.forEach { entry ->
        arr.put(JSONObject().put("i", entry.id).put("t", entry.title).put("d", entry.done))
    }
    context.applicationContext.getSharedPreferences(PREFS_WIDGETS, Context.MODE_PRIVATE)
        .edit().putString(KEY_REMINDERS_JSON, arr.toString()).apply()
}

@Composable
internal fun IosRemindersWidget(interactive: Boolean, onEdit: () -> Unit) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val homeEdit = LocalHomeEdit.current
    var items by remember { mutableStateOf(loadReminders(context)) }
    var addingReminder by remember { mutableStateOf(false) }

    val activeCount = items.count { !it.done }

    IosWidgetGlassShell(
        onClick = {
            if (!interactive || homeEdit.active) onEdit() else addingReminder = true
        },
        modifier = Modifier.testTag("widget-ios-reminders"),
    ) { wide ->
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(FolioSpace.TINY.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.widget_reminders),
                    color = FolioColors.IosOrange,
                    fontSize = FolioType.SUBHEAD.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    activeCount.toString(),
                    color = FolioColors.LiquidActiveWhite,
                    fontSize = FolioType.CAPTION.sp,
                    fontWeight = FontWeight.Bold,
                    style = TextStyle(fontFeatureSettings = "tnum"), // english-only
                )
                if (interactive && !homeEdit.active) {
                    Spacer(Modifier.width(FolioSpace.TINY.dp))
                    Icon(
                        Icons.Rounded.AddCircle,
                        stringResource(R.string.widget_reminders_add),
                        tint = FolioColors.IosBlue,
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button) { addingReminder = true },
                    )
                }
            }

            if (items.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                    Text(
                        stringResource(R.string.widget_reminders_empty),
                        color = FolioColors.SecondaryLabel,
                        fontSize = FolioType.FOOTNOTE.sp,
                    )
                }
            } else {
                val maxRows = if (wide) 4 else 3
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(FolioSpace.TINY.dp)) {
                    items.take(maxRows).forEach { entry ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(FolioRadius.CONTROL.dp))
                                .then(
                                    if (interactive && !homeEdit.active) Modifier.clickable(role = Role.Checkbox) {
                                        haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                        val next = items.map { if (it.id == entry.id) it.copy(done = !it.done) else it }
                                        items = next
                                        saveReminders(context, next)
                                    } else Modifier,
                                )
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                if (entry.done) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                null,
                                tint = if (entry.done) FolioColors.IosBlue else FolioColors.SecondaryLabel,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(FolioSpace.SMALL.dp))
                            Text(
                                entry.title,
                                color = if (entry.done) FolioColors.SecondaryLabel else FolioColors.LiquidActiveWhite,
                                fontSize = FolioType.FOOTNOTE.sp,
                                textDecoration = if (entry.done) TextDecoration.LineThrough else TextDecoration.None,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }

    if (addingReminder) {
        var newTitle by remember { mutableStateOf("") }
        val hasCompleted = items.any { it.done }
        val dialogShape = RoundedCornerShape(FolioRadius.LIQUID_OVERLAY.dp)
        Dialog(onDismissRequest = { addingReminder = false }) {
            Surface(
                Modifier.fillMaxWidth().clip(dialogShape)
                    .liquidContainerGlass(dialogShape, cornerDp = FolioRadius.LIQUID_OVERLAY.dp),
                shape = dialogShape,
                color = FolioColors.SecondaryBackground.copy(alpha = .94f),
            ) {
                Column(Modifier.padding(FolioSpace.LARGE.dp), verticalArrangement = Arrangement.spacedBy(FolioSpace.MEDIUM.dp)) {
                    Text(
                        stringResource(R.string.widget_reminders_add),
                        color = FolioColors.IosOrange,
                        fontSize = FolioType.TITLE3.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(FolioRadius.CARD.dp))
                            .background(Color.White.copy(alpha = .08f))
                            .padding(FolioSpace.MEDIUM.dp),
                    ) {
                        if (newTitle.isEmpty()) {
                            Text(stringResource(R.string.widget_reminders_hint), color = FolioColors.SecondaryLabel, fontSize = FolioType.BODY.sp)
                        }
                        BasicTextField(
                            value = newTitle,
                            onValueChange = { newTitle = it },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            textStyle = TextStyle(color = Color.White, fontSize = FolioType.BODY.sp),
                            cursorBrush = SolidColor(FolioColors.IosBlue),
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        if (hasCompleted) {
                            TextButton(onClick = {
                                val kept = items.filterNot { it.done }
                                items = kept
                                saveReminders(context, kept)
                            }) {
                                Text(stringResource(R.string.widget_reminders_clear_done), color = FolioColors.RedOnDark)
                            }
                        }
                        TextButton(onClick = { addingReminder = false }) {
                            Text(stringResource(R.string.cancel), color = FolioColors.SecondaryLabel)
                        }
                        TextButton(
                            enabled = newTitle.isNotBlank(),
                            onClick = {
                                val entry = ReminderEntry(System.currentTimeMillis(), newTitle.trim(), false)
                                val next = listOf(entry) + items
                                items = next
                                saveReminders(context, next)
                                addingReminder = false
                            },
                        ) {
                            Text(stringResource(R.string.widget_reminders_add_btn), color = LocalAccent.current.ink, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun IosNowPlayingWidget(interactive: Boolean, onTap: () -> Unit) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val (media, playing) = rememberNowPlayingMedia()

    IosWidgetGlassShell(onClick = onTap, modifier = Modifier.testTag("widget-ios-now-playing")) { wide ->
        val artBmp = media?.let { it.art ?: it.icon }?.let { bmp ->
            remember(media.packageName, bmp) {
                AppIconPictures.cachedAppIcon("widget-media:${media.packageName}") ?: bmp.asImageBitmap().also {
                    AppIconPictures.cacheAppIcon("widget-media:${media.packageName}", it)
                }
            }
        }
        val title = media?.title ?: stringResource(R.string.widget_now_playing_idle)
        val subtitle = media?.subtitle ?: stringResource(R.string.widget_now_playing_idle_sub)

        val transportRow: @Composable () -> Unit = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (wide) FolioSpace.SMALL.dp else FolioSpace.TINY.dp)) {
                val sideSize = if (wide) 34.dp else 30.dp
                val mainSize = if (wide) 38.dp else 34.dp
                Box(
                    Modifier.size(sideSize).clip(CircleShape).background(Color.White.copy(alpha = .12f))
                        .then(
                            if (interactive) Modifier.clickable(role = Role.Button, onClickLabel = stringResource(R.string.media_previous)) {
                                haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                ModMedia.send(context, media, ModMedia.Action.PREVIOUS)
                            } else Modifier,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.FastRewind, stringResource(R.string.media_previous), tint = Color.White, modifier = Modifier.size(16.dp))
                }
                Box(
                    Modifier.size(mainSize).clip(CircleShape).background(FolioColors.LiquidActiveWhite)
                        .then(
                            if (interactive) Modifier.clickable(role = Role.Button, onClickLabel = stringResource(if (playing) R.string.pause else R.string.play)) {
                                haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                ModMedia.send(context, media, ModMedia.Action.PLAY_PAUSE)
                            } else Modifier,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        stringResource(if (playing) R.string.pause else R.string.play),
                        tint = FolioColors.LiquidIconOnWhite,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Box(
                    Modifier.size(sideSize).clip(CircleShape).background(Color.White.copy(alpha = .12f))
                        .then(
                            if (interactive) Modifier.clickable(role = Role.Button, onClickLabel = stringResource(R.string.media_next)) {
                                haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                ModMedia.send(context, media, ModMedia.Action.NEXT)
                            } else Modifier,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.FastForward, stringResource(R.string.media_next), tint = Color.White, modifier = Modifier.size(16.dp))
                }
            }
        }

        if (wide) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(FolioRadius.CARD.dp))
                        .background(FolioColors.LiquidMediaSurface),
                    contentAlignment = Alignment.Center,
                ) {
                    if (artBmp != null) {
                        Image(artBmp, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    } else {
                        Icon(Icons.Rounded.MusicNote, null, tint = FolioColors.SecondaryLabel, modifier = Modifier.size(36.dp))
                    }
                }
                Spacer(Modifier.width(FolioSpace.LARGE.dp))
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text(title, color = FolioColors.LiquidActiveWhite, fontSize = FolioType.BODY.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(subtitle, color = FolioColors.SecondaryLabel, fontSize = FolioType.FOOTNOTE.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    transportRow()
                }
            }
        } else {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(44.dp).clip(RoundedCornerShape(FolioRadius.CONTROL.dp)).background(FolioColors.LiquidMediaSurface),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (artBmp != null) Image(artBmp, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        else Icon(Icons.Rounded.MusicNote, null, tint = FolioColors.SecondaryLabel, modifier = Modifier.size(22.dp))
                    }
                    Spacer(Modifier.width(FolioSpace.SMALL.dp))
                    Column(Modifier.weight(1f)) {
                        Text(title, color = FolioColors.LiquidActiveWhite, fontSize = FolioType.FOOTNOTE.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(subtitle, color = FolioColors.SecondaryLabel, fontSize = FolioType.CAPTION.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                transportRow()
            }
        }
    }
}

private fun hasStepPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED

private fun hasManifestPermission(context: Context, permission: String): Boolean =
    runCatching {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()),
            )
        } else {
            @Suppress("DEPRECATION") // english-only
            context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        }
        info.requestedPermissions?.contains(permission) == true
    }.getOrDefault(false)

private fun readScreenTimeMinutesToday(context: Context): Int? {
    val ops = context.getSystemService(AppOpsManager::class.java) ?: return null
    val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
    } else {
        @Suppress("DEPRECATION") // english-only
        ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
    }
    if (mode != AppOpsManager.MODE_ALLOWED) return null
    val usm = context.getSystemService(UsageStatsManager::class.java) ?: return null
    val cal = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val stats = runCatching { usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, cal.timeInMillis, System.currentTimeMillis()) }.getOrNull() ?: return null
    val totalMs = stats.sumOf { it.totalTimeInForeground }
    return (totalMs / 60_000L).toInt().coerceAtLeast(0)
}

@Composable
internal fun IosActivityWidget(interactive: Boolean, onFallbackEdit: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val prefs = remember { context.applicationContext.getSharedPreferences(PREFS_WIDGETS, Context.MODE_PRIVATE) }
    val todayKey = remember { LocalDate.now().toString() }

    var permGranted by remember { mutableStateOf(hasStepPermission(context)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permGranted = granted
    }

    var stepsToday by remember {
        mutableIntStateOf(
            if (prefs.getString(KEY_STEP_DAY, "") == todayKey) prefs.getInt(KEY_STEP_TODAY, 0) else 0,
        )
    }
    var screenMinutes by remember { mutableStateOf<Int?>(null) }

    DisposableEffect(context, lifecycleOwner, permGranted) {
        val sensorManager = context.getSystemService(SensorManager::class.java)
        val stepSensor = if (permGranted) sensorManager?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) else null
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val total = event.values.firstOrNull()?.toInt() ?: return
                val storedDay = prefs.getString(KEY_STEP_DAY, "")
                val baseline = if (storedDay == todayKey && prefs.contains(KEY_STEP_BASELINE)) {
                    prefs.getInt(KEY_STEP_BASELINE, total).coerceAtMost(total)
                } else {
                    total
                }
                val today = (total - baseline).coerceAtLeast(0)
                stepsToday = today
                prefs.edit()
                    .putString(KEY_STEP_DAY, todayKey)
                    .putInt(KEY_STEP_BASELINE, baseline)
                    .putInt(KEY_STEP_TODAY, today)
                    .apply()
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    permGranted = hasStepPermission(context)
                    screenMinutes = runCatching { readScreenTimeMinutesToday(context) }.getOrNull()
                    if (stepSensor != null) {
                        runCatching { sensorManager?.registerListener(listener, stepSensor, SensorManager.SENSOR_DELAY_NORMAL) }
                    }
                }
                Lifecycle.Event.ON_PAUSE -> runCatching { sensorManager?.unregisterListener(listener) }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            screenMinutes = runCatching { readScreenTimeMinutesToday(context) }.getOrNull()
            if (stepSensor != null) {
                runCatching { sensorManager?.registerListener(listener, stepSensor, SensorManager.SENSOR_DELAY_NORMAL) }
            }
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            runCatching { sensorManager?.unregisterListener(listener) }
        }
    }

    val canRequestSteps = remember(context) {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            hasManifestPermission(context, Manifest.permission.ACTIVITY_RECOGNITION)
    }
    val goal = FolioLiquid.WIDGET_STEP_GOAL_DEFAULT
    val showSteps = permGranted
    val showScreenTimeOnly = !permGranted && screenMinutes != null
    val needsAccessPrompt = !permGranted && screenMinutes == null
    val progress = when {
        showSteps -> (stepsToday.toFloat() / goal).coerceIn(0f, 1f)
        showScreenTimeOnly -> ((screenMinutes ?: 0).toFloat() / 240f).coerceIn(0f, 1f)
        else -> 0f
    }
    val formattedSteps = remember(stepsToday) { NumberFormat.getIntegerInstance().format(stepsToday) }
    val activeMinutes = screenMinutes ?: (stepsToday / 100).coerceAtLeast(0)

    IosWidgetGlassShell(
        onClick = {
            when {
                !interactive -> onFallbackEdit()
                !permGranted && canRequestSteps ->
                    runCatching { launcher.launch(Manifest.permission.ACTIVITY_RECOGNITION) }
                needsAccessPrompt -> {
                    val opened = runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                        true
                    }.getOrDefault(false)
                    if (!opened) onFallbackEdit()
                }
                else -> onFallbackEdit()
            }
        },
        modifier = Modifier.testTag("widget-ios-activity"),
    ) { wide ->
        val ring: @Composable (Modifier) -> Unit = { m ->
            Box(m, contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val stroke = FolioLiquid.WIDGET_RING_STROKE_DP.dp.toPx()
                    val pad = stroke / 2f
                    val arcSize = Size(size.width - stroke, size.height - stroke)
                    drawArc(
                        color = FolioColors.IosRingTrack,
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = Offset(pad, pad),
                        size = arcSize,
                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                    )
                    if (progress > 0f) {
                        drawArc(
                            color = FolioColors.IosActivityPink,
                            startAngle = -90f,
                            sweepAngle = 360f * progress,
                            useCenter = false,
                            topLeft = Offset(pad, pad),
                            size = arcSize,
                            style = Stroke(width = stroke, cap = StrokeCap.Round),
                        )
                    }
                }
                Icon(
                    if (showScreenTimeOnly) Icons.Rounded.Schedule else Icons.AutoMirrored.Rounded.DirectionsWalk,
                    null,
                    tint = FolioColors.IosActivityPink,
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        if (wide) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                ring(Modifier.fillMaxHeight().aspectRatio(1f))
                Spacer(Modifier.width(FolioSpace.LARGE.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(FolioSpace.TINY.dp)) {
                    Text(
                        (if (showScreenTimeOnly) {
                            stringResource(R.string.widget_activity_screen_time)
                        } else {
                            stringResource(R.string.widget_activity_steps_label)
                        }).uppercase(),
                        color = FolioColors.SecondaryLabel,
                        fontSize = FolioType.CAPTION.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    when {
                        needsAccessPrompt -> {
                            Text(
                                stringResource(R.string.widget_activity_grant_prompt),
                                color = FolioColors.LiquidActiveWhite,
                                fontSize = FolioType.SUBHEAD.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        showScreenTimeOnly -> {
                            Text(
                                stringResource(R.string.widget_activity_screen_summary, screenMinutes ?: 0),
                                color = FolioColors.LiquidActiveWhite,
                                fontSize = FolioType.TITLE3.sp,
                                fontWeight = FontWeight.Bold,
                                style = TextStyle(fontFeatureSettings = "tnum"), // english-only
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                stringResource(R.string.widget_activity),
                                color = FolioColors.SecondaryLabel,
                                fontSize = FolioType.FOOTNOTE.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        else -> {
                            Text(
                                formattedSteps,
                                color = FolioColors.LiquidActiveWhite,
                                fontSize = FolioType.TITLE.sp,
                                fontWeight = FontWeight.Bold,
                                style = TextStyle(fontFeatureSettings = "tnum"), // english-only
                                maxLines = 1,
                            )
                            Text(
                                stringResource(R.string.widget_activity_goal, goal),
                                color = FolioColors.SecondaryLabel,
                                fontSize = FolioType.FOOTNOTE.sp,
                                maxLines = 1,
                            )
                            Text(
                                "${stringResource(R.string.widget_activity_screen_time)}: ${stringResource(R.string.widget_activity_screen_summary, activeMinutes)}",
                                color = FolioColors.IosGreen,
                                fontSize = FolioType.CAPTION.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        (if (showScreenTimeOnly) {
                            stringResource(R.string.widget_activity_screen_time)
                        } else {
                            stringResource(R.string.widget_activity_permission_title)
                        }).uppercase(),
                        color = FolioColors.IosActivityPink,
                        fontSize = FolioType.CAPTION.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(FolioSpace.TINY.dp))
                    ring(Modifier.size(34.dp))
                }
                when {
                    needsAccessPrompt -> {
                        Text(
                            stringResource(R.string.widget_activity_grant_prompt),
                            color = FolioColors.LiquidActiveWhite,
                            fontSize = FolioType.FOOTNOTE.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    showScreenTimeOnly -> {
                        Column {
                            Text(
                                stringResource(R.string.widget_activity_screen_summary, screenMinutes ?: 0),
                                color = FolioColors.LiquidActiveWhite,
                                fontSize = FolioType.BODY.sp,
                                fontWeight = FontWeight.Bold,
                                style = TextStyle(fontFeatureSettings = "tnum"), // english-only
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                stringResource(R.string.widget_activity),
                                color = FolioColors.SecondaryLabel,
                                fontSize = FolioType.CAPTION.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    else -> {
                        Column {
                            Text(
                                formattedSteps,
                                color = FolioColors.LiquidActiveWhite,
                                fontSize = FolioType.TITLE.sp,
                                fontWeight = FontWeight.Bold,
                                style = TextStyle(fontFeatureSettings = "tnum"), // english-only
                                maxLines = 1,
                            )
                            Text(
                                stringResource(R.string.widget_activity_goal, goal),
                                color = FolioColors.SecondaryLabel,
                                fontSize = FolioType.CAPTION.sp,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}
