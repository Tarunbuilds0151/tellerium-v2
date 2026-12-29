package com.mccal.folio

import android.accessibilityservice.AccessibilityService
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Unified toggle kinds for iOS 27 Control Center:
 * - Tier 1 (instant standard APIs): [FLASHLIGHT], [AUTO_ROTATE], [DND_FOCUS] (plus brightness/volume sliders)
 * - Tier 2 (silent one-tap via Shizuku or Wireless ADB): [WIFI], [MOBILE_DATA], [BLUETOOTH], [AIRPLANE], [HOTSPOT], [LOW_POWER]
 */
internal enum class NativeToggleKind {
    FLASHLIGHT,
    AUTO_ROTATE,
    DND_FOCUS,
    WIFI,
    MOBILE_DATA,
    BLUETOOTH,
    AIRPLANE,
    HOTSPOT,
    LOW_POWER,
}

/*
 * Native one-tap toggle engine + legacy accessibility QS fallback.
 *
 * Tier 1 uses standard Android APIs (CameraManager torch, Settings.System rotation/brightness, AudioManager streams,
 * NotificationManager DND). Tier 2 executes silently through Shizuku or the Wireless ADB shell helper (ModShell)
 * whenever authorized/paired, without popping Settings.Panel sheets on tile tap. Tier 3 hands off to an iOS 27
 * Liquid Glass setup prompt wired to ModShellSetup (plus optional system settings fallback); long-press on any
 * connectivity tile opens full Android Settings.
 */
internal object ModQuickToggle {
    enum class Tile(val names: List<String>) {
        WIFI(listOf("wi-fi", "wi‑fi", "wifi", "wlan", "internet")), // english-only
        MOBILE_DATA(listOf("mobile data", "cellular data", "cellular", "mobile network", "data")), // english-only
        AIRPLANE(listOf("airplane mode", "aeroplane mode", "flight mode", "airplane", "aeroplane")), // english-only
    }

    private val main = Handler(Looper.getMainLooper())

    /** True when either Shizuku is ready or Wireless ADB is paired/running for silent Tier 2 execution. */
    fun isPrivilegedReady(context: Context): Boolean =
        ModShell.ready.value || ModShizuku.ready(context) || ModShell.paired(context)

    /**
     * Executes a native Control Center tap:
     * - Tier 1 runs immediately via standard Android APIs.
     * - Tier 2 executes silently via running ModShell, authorized Shizuku, or paired ModShell.
     * - Tier 3 calls [onNeedsSetup] when neither Shizuku nor Wireless ADB is configured.
     */
    fun performNativeToggle(
        context: Context,
        kind: NativeToggleKind,
        onNeedsSetup: (NativeToggleKind) -> Unit,
        onFeedback: (String) -> Unit = {},
    ) {
        ModRadioState.ensureObserving(context)
        when (kind) {
            NativeToggleKind.FLASHLIGHT -> toggleFlashlight(context, onFeedback)
            NativeToggleKind.AUTO_ROTATE -> toggleAutoRotate(context, onFeedback)
            NativeToggleKind.DND_FOCUS -> toggleDndFocus(context, onFeedback)
            NativeToggleKind.WIFI -> runTier2Radio(context, ModShizuku.Radio.WIFI, kind, onNeedsSetup)
            NativeToggleKind.MOBILE_DATA -> runTier2Radio(context, ModShizuku.Radio.MOBILE_DATA, kind, onNeedsSetup)
            NativeToggleKind.BLUETOOTH -> runTier2Radio(context, ModShizuku.Radio.BLUETOOTH, kind, onNeedsSetup)
            NativeToggleKind.AIRPLANE -> runTier2Radio(context, ModShizuku.Radio.AIRPLANE, kind, onNeedsSetup)
            NativeToggleKind.HOTSPOT -> runTier2Hotspot(context, onNeedsSetup)
            NativeToggleKind.LOW_POWER -> runTier2LowPower(context, onNeedsSetup)
        }
    }

    private fun toggleFlashlight(context: Context, onFeedback: (String) -> Unit) {
        val cm = context.getSystemService(CameraManager::class.java)
        val cameraId = cm?.let { ModRadioState.findFlashCameraId(it) }
        if (cm == null || cameraId == null) {
            onFeedback(context.getString(R.string.native_toggle_flashlight_unavailable))
            return
        }
        val target = !ModRadioState.flashlightOn
        ModRadioState.setOptimisticFlashlight(target)
        val ok = runCatching { cm.setTorchMode(cameraId, target); true }.getOrDefault(false)
        if (!ok) {
            ModRadioState.setOptimisticFlashlight(!target)
            onFeedback(context.getString(R.string.native_toggle_flashlight_unavailable))
        }
    }

    private fun toggleAutoRotate(context: Context, onFeedback: (String) -> Unit) {
        val target = !ModRadioState.autoRotateOn
        if (Settings.System.canWrite(context)) {
            ModRadioState.setOptimisticAutoRotate(target)
            runCatching {
                Settings.System.putInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, if (target) 1 else 0)
            }
            ModRadioState.refreshSoon(context)
            return
        }
        if (ModShell.ready.value || ModShell.paired(context)) {
            ModRadioState.setOptimisticAutoRotate(target)
            ModShell.toggleCommand(context, if (target) "autorotate on" else "autorotate off") // english-only
            return
        }
        if (ModShizuku.ready(context)) {
            ModRadioState.setOptimisticAutoRotate(target)
            ModShizuku.runShell(context, "settings put system accelerometer_rotation ${if (target) 1 else 0}") // english-only
            return
        }
        onFeedback(context.getString(R.string.native_toggle_permission_needed))
        openWriteSettingsPermission(context)
    }

    private fun toggleDndFocus(context: Context, onFeedback: (String) -> Unit) {
        val nm = context.getSystemService(NotificationManager::class.java)
        val target = !ModRadioState.dndOn
        if (nm != null && nm.isNotificationPolicyAccessGranted) {
            ModRadioState.setOptimisticDnd(target)
            runCatching {
                nm.setInterruptionFilter(
                    if (target) NotificationManager.INTERRUPTION_FILTER_PRIORITY
                    else NotificationManager.INTERRUPTION_FILTER_ALL
                )
            }
            ModRadioState.refreshSoon(context)
            return
        }
        if (ModShell.ready.value || ModShell.paired(context)) {
            ModRadioState.setOptimisticDnd(target)
            ModShell.toggleCommand(context, if (target) "dnd on" else "dnd off") // english-only
            return
        }
        if (ModShizuku.ready(context)) {
            ModRadioState.setOptimisticDnd(target)
            ModShizuku.runShell(context, "cmd notification set_dnd ${if (target) "priority" else "off"}") // english-only
            return
        }
        onFeedback(context.getString(R.string.native_toggle_dnd_permission_needed))
        startSafe(context, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
    }

    private fun runTier2Radio(
        context: Context,
        radio: ModShizuku.Radio,
        kind: NativeToggleKind,
        onNeedsSetup: (NativeToggleKind) -> Unit,
    ) {
        if (!modToggle(context, radio)) {
            onNeedsSetup(kind)
        }
    }

    private fun runTier2Hotspot(context: Context, onNeedsSetup: (NativeToggleKind) -> Unit) {
        val target = !(ModRadioState.hotspotOn ?: false)
        val cmd = if (target) "hotspot on" else "hotspot off" // english-only
        val executed = when {
            ModShell.ready.value -> ModShell.toggleCommand(context, cmd)
            ModShizuku.ready(context) -> {
                ModShizuku.selfProvision(context)
                ModShizuku.toggleHotspot(context, target)
            }
            ModShell.paired(context) -> ModShell.toggleCommand(context, cmd)
            else -> false
        }
        if (!executed) onNeedsSetup(NativeToggleKind.HOTSPOT)
    }

    private fun runTier2LowPower(context: Context, onNeedsSetup: (NativeToggleKind) -> Unit) {
        val target = !(ModRadioState.lowPowerOn ?: false)
        val cmd = if (target) "lowpower on" else "lowpower off" // english-only
        val executed = when {
            ModShell.ready.value -> ModShell.toggleCommand(context, cmd)
            ModShizuku.ready(context) -> {
                ModShizuku.selfProvision(context)
                ModShizuku.toggleLowPower(context, target)
            }
            ModShell.paired(context) -> ModShell.toggleCommand(context, cmd)
            else -> false
        }
        if (!executed) onNeedsSetup(NativeToggleKind.LOW_POWER)
    }

    // ---- Tier 1 Slider APIs (Brightness & Volume) ------------------------------------------------------------------

    fun canWriteSystemSettings(context: Context): Boolean = Settings.System.canWrite(context)

    fun openWriteSettingsPermission(context: Context) {
        val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}")) // english-only
        startSafe(context, intent)
    }

    fun setBrightness(context: Context, fraction: Float): Boolean {
        val clamped = fraction.coerceIn(0f, 1f)
        if (!Settings.System.canWrite(context)) return false
        ModRadioState.setOptimisticBrightness(clamped, auto = false)
        val raw = (clamped * 255f).toInt().coerceIn(1, 255)
        return runCatching {
            val cr = context.contentResolver
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, raw)
            true
        }.getOrDefault(false)
    }

    fun setAutoBrightness(context: Context, enabled: Boolean): Boolean {
        if (!Settings.System.canWrite(context)) {
            openWriteSettingsPermission(context)
            return false
        }
        ModRadioState.setOptimisticBrightness(ModRadioState.brightness, auto = enabled)
        return runCatching {
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                if (enabled) Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC else Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            ModRadioState.refreshSoon(context)
            true
        }.getOrDefault(false)
    }

    fun setStreamVolume(context: Context, streamType: Int, fraction: Float) {
        val clamped = fraction.coerceIn(0f, 1f)
        val am = context.getSystemService(AudioManager::class.java) ?: return
        val max = am.getStreamMaxVolume(streamType).coerceAtLeast(1)
        val min = if (android.os.Build.VERSION.SDK_INT >= 28) runCatching { am.getStreamMinVolume(streamType) }.getOrDefault(0) else 0
        val index = (min + kotlin.math.round(clamped * (max - min))).toInt().coerceIn(min, max)
        ModRadioState.setOptimisticVolume(streamType, clamped)
        runCatching { am.setStreamVolume(streamType, index, 0) }
    }

    /** Long-press / fallback destination: full Android Settings screen for [kind] (never Settings.Panel bottom sheets). */
    fun openSystemSettings(context: Context, kind: NativeToggleKind) {
        val primary = when (kind) {
            NativeToggleKind.WIFI -> Intent(Settings.ACTION_WIFI_SETTINGS)
            NativeToggleKind.MOBILE_DATA -> Intent(Settings.ACTION_DATA_USAGE_SETTINGS)
            NativeToggleKind.BLUETOOTH -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
            NativeToggleKind.AIRPLANE -> Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)
            NativeToggleKind.HOTSPOT -> Intent().setClassName("com.android.settings", "com.android.settings.TetherSettings") // english-only
            NativeToggleKind.LOW_POWER -> Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)
            NativeToggleKind.DND_FOCUS -> Intent("android.settings.ZEN_MODE_SETTINGS") // english-only
            NativeToggleKind.AUTO_ROTATE -> Intent(Settings.ACTION_DISPLAY_SETTINGS)
            NativeToggleKind.FLASHLIGHT -> Intent(Settings.ACTION_DISPLAY_SETTINGS)
        }
        val fallback = when (kind) {
            NativeToggleKind.HOTSPOT, NativeToggleKind.MOBILE_DATA -> Intent(Settings.ACTION_WIRELESS_SETTINGS)
            NativeToggleKind.DND_FOCUS -> Intent(Settings.ACTION_SOUND_SETTINGS)
            else -> Intent(Settings.ACTION_SETTINGS)
        }
        startSafe(context, primary, fallback)
    }

    private fun startSafe(context: Context, primary: Intent, fallback: Intent = Intent(Settings.ACTION_SETTINGS)) {
        runCatching { context.startActivity(primary.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure {
                runCatching { context.startActivity(fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    .onFailure { runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
            }
    }

    // ---- Legacy accessibility QS tile clicker (kept intact for existing callers) -----------------------------------

    /** Starts the toggle; false when there is no service to do it, so the caller opens its fallback at once. */
    fun toggle(tile: Tile, onFailed: () -> Unit): Boolean {
        val service = SystemShadeAccessibilityService.instanceOrNull() ?: return false
        // Off unless Toggle in Control Center is on (Settings › General).
        if (!ModShell.inPlace(service)) return false
        if (!service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)) return false
        attempt(service, tile, tries = 0, onFailed)
        return true
    }

    private fun attempt(service: AccessibilityService, tile: Tile, tries: Int, onFailed: () -> Unit) {
        main.postDelayed({
            val node = find(service, tile)
            if (node != null) {
                node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                main.postDelayed({ close(service) }, 260)
            } else if (tries < 4) attempt(service, tile, tries + 1, onFailed)
            else { close(service); onFailed() }
        }, if (tries == 0) 320L else 140L)
    }

    private fun close(service: AccessibilityService) {
        if (!service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE))
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
    }

    private fun find(service: AccessibilityService, tile: Tile): AccessibilityNodeInfo? {
        val roots = runCatching { service.windows.mapNotNull { it.root } }.getOrDefault(emptyList()) +
            listOfNotNull(runCatching { service.rootInActiveWindow }.getOrNull())
        for (root in roots) {
            if (root.packageName?.toString()?.contains("systemui", ignoreCase = true) != true) continue // english-only
            // Most specific name first: "internet" or "data" only when nothing better is there.
            for (name in tile.names) {
                val hit = walk(root) { n -> labelOf(n).let { it == name || it.startsWith("$name,") || it.startsWith("$name ") } }
                if (hit != null) return clickable(hit)
            }
        }
        return null
    }

    private fun labelOf(n: AccessibilityNodeInfo) =
        (n.contentDescription ?: n.text)?.toString()?.trim()?.lowercase().orEmpty()

    private fun clickable(n: AccessibilityNodeInfo): AccessibilityNodeInfo {
        var cur: AccessibilityNodeInfo? = n
        var depth = 0
        while (cur != null && depth < 5) { if (cur.isClickable) return cur; cur = cur.parent; depth++ }
        return n
    }

    private fun walk(n: AccessibilityNodeInfo, depth: Int = 0, match: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        if (depth > 30) return null
        if (match(n)) return n
        for (i in 0 until n.childCount) {
            val c = n.getChild(i) ?: continue
            walk(c, depth + 1, match)?.let { return it }
        }
        return null
    }
}
