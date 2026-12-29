package com.mccal.folio

import android.content.Context
import android.content.pm.PackageManager
import android.os.Parcel
import android.provider.Settings
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuBinderWrapper
import rikka.shizuku.SystemServiceHelper

/*
 * Tellerium: system toggles through Shizuku (shell, UID 2000). With the Shizuku app running and Tellerium allowed in it,
 * Control Center switches Wi-Fi, mobile data, airplane mode and Bluetooth directly: a binder call to the system service
 * where its method is stable, otherwise one short shell command run by Shizuku. Without Shizuku nothing here runs and
 * Control Center falls back to the accessibility path (ModQuickToggle), then to Android's own panels.
 */
internal object ModShizuku {
    enum class Radio { WIFI, MOBILE_DATA, AIRPLANE, BLUETOOTH }
    enum class State { NOT_INSTALLED, NOT_RUNNING, NEEDS_PERMISSION, READY }

    private const val REQUEST = 4127
    private const val SHELL = "com.android.shell"

    fun installed(context: Context) = runCatching { context.packageManager.getPackageInfo("moe.shizuku.privileged.api", 0); true }.getOrDefault(false)

    fun state(context: Context): State = when {
        runCatching { Shizuku.pingBinder() }.getOrDefault(false).not() -> if (installed(context)) State.NOT_RUNNING else State.NOT_INSTALLED
        runCatching { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }.getOrDefault(false) -> State.READY
        else -> State.NEEDS_PERMISSION
    }

    fun ready(context: Context) = state(context) == State.READY

    fun requestPermission() { runCatching { Shizuku.requestPermission(REQUEST) } }

    /** Once Shizuku is ready: give Tellerium WRITE_SECURE_SETTINGS, which Folio's own features (and these toggles) can use. */
    fun selfProvision(context: Context) {
        if (!ready(context)) return
        if (context.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED) return
        Thread { shell("pm grant ${context.packageName} android.permission.WRITE_SECURE_SETTINGS") }.start() // shell commands, not text // english-only
    }

    /** Flips [radio] off the main thread. False when Shizuku isn't ready, so the caller uses its fallback. */
    fun toggle(context: Context, radio: Radio, onDone: (Boolean) -> Unit = {}): Boolean {
        if (!ready(context)) return false
        val app = context.applicationContext
        Thread {
            val ok = runCatching { flip(app, radio) }.getOrDefault(false)
            android.os.Handler(android.os.Looper.getMainLooper()).post { onDone(ok) }
        }.start()
        return true
    }

    private fun global(context: Context, key: String) = Settings.Global.getInt(context.contentResolver, key, 0)

    private fun flip(context: Context, radio: Radio): Boolean = when (radio) {
        Radio.WIFI -> {
            val on = (context.getSystemService(android.net.wifi.WifiManager::class.java)?.isWifiEnabled) ?: (global(context, "wifi_on") != 0)
            binder("wifi", "android.net.wifi.IWifiManager", "setWifiEnabled") { writeString(SHELL); writeInt(if (on) 0 else 1) } // shell commands, not text // english-only
                || shell("cmd wifi set-wifi-enabled ${if (on) "disabled" else "enabled"} || svc wifi ${if (on) "disable" else "enable"}") // shell commands, not text // english-only
        }
        Radio.AIRPLANE -> {
            val on = global(context, Settings.Global.AIRPLANE_MODE_ON) == 1
            binder("connectivity", "android.net.IConnectivityManager", "setAirplaneMode") { writeInt(if (on) 0 else 1) } // shell commands, not text // english-only
                || shell("cmd connectivity airplane-mode ${if (on) "disable" else "enable"}") // shell commands, not text // english-only
        }
        Radio.MOBILE_DATA -> {
            val on = ModRadioState.isMobileDataEnabled(context) ?: (global(context, "mobile_data") == 1)
            shell("svc data ${if (on) "disable" else "enable"} || cmd phone data ${if (on) "disable" else "enable"}") // shell commands, not text // english-only
        }
        Radio.BLUETOOTH -> {
            val on = ModRadioState.isBluetoothEnabled(context) ?: (global(context, "bluetooth_on") != 0)
            shell("cmd bluetooth_manager ${if (on) "disable" else "enable"} || svc bluetooth ${if (on) "disable" else "enable"}") // shell commands, not text // english-only
        }
    }

    /** Toggles Wi-Fi Hotspot silently via Shizuku ITetheringConnector binder or --oneshot shell helper. */
    fun toggleHotspot(context: Context, enable: Boolean? = null, onDone: (Boolean) -> Unit = {}): Boolean {
        if (!ready(context)) return false
        val app = context.applicationContext
        Thread {
            val target = enable ?: !(ModRadioState.isHotspotEnabled(app) ?: false)
            val ok = runCatching {
                toggleHotspotBinder(target) || shell(
                    "CLASSPATH=${app.applicationInfo.sourceDir} app_process /system/bin ${ModShellServer::class.java.name} --oneshot hotspot ${if (target) "on" else "off"}" // english-only
                )
            }.getOrDefault(false)
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                ModRadioState.refreshSoon(app)
                onDone(ok)
            }
        }.start()
        return true
    }

    /** Toggles Battery Saver / Low Power mode silently via Shizuku shell. */
    fun toggleLowPower(context: Context, enable: Boolean? = null, onDone: (Boolean) -> Unit = {}): Boolean {
        if (!ready(context)) return false
        val app = context.applicationContext
        Thread {
            val current = app.getSystemService(android.os.PowerManager::class.java)?.isPowerSaveMode
                ?: (global(app, "low_power") == 1) // english-only
            val target = enable ?: !current
            val flag = if (target) 1 else 0
            val ok = runCatching {
                shell("cmd power set-mode $flag || settings put global low_power $flag") // english-only
            }.getOrDefault(false)
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                ModRadioState.refreshSoon(app)
                onDone(ok)
            }
        }.start()
        return true
    }

    /** Runs an arbitrary shell command through Shizuku off the main thread. */
    fun runShell(context: Context, command: String, onDone: (Boolean) -> Unit = {}): Boolean {
        if (!ready(context)) return false
        val app = context.applicationContext
        Thread {
            val ok = shell(command)
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                ModRadioState.refreshSoon(app)
                onDone(ok)
            }
        }.start()
        return true
    }

    private fun toggleHotspotBinder(enable: Boolean): Boolean = runCatching {
        val raw = SystemServiceHelper.getSystemService("tethering") ?: return false // english-only
        val target = ShizukuBinderWrapper(raw)
        val itcClass = Class.forName("android.net.ITetheringConnector") // english-only
        val listenerBinder = object : android.os.Binder() {
            override fun getInterfaceDescriptor() = "android.net.IIntResultListener" // english-only
        }
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken("android.net.ITetheringConnector") // english-only
            val methodName = if (enable) "startTethering" else "stopTethering" // english-only
            val code = SystemServiceHelper.getTransactionCode("android.net.ITetheringConnector\$Stub", methodName) ?: return false // english-only
            val method = itcClass.methods.firstOrNull { it.name == methodName } ?: return false
            if (enable) {
                val builderCls = Class.forName("android.net.TetheringManager\$TetheringRequest\$Builder") // english-only
                val builder = builderCls.getConstructor(Int::class.javaPrimitiveType).newInstance(0)
                runCatching { builderCls.getDeclaredMethod("setExemptFromEntitlementCheck", Boolean::class.javaPrimitiveType).invoke(builder, true) }
                val req = builderCls.getMethod("build").invoke(builder)!!
                val parcelable = (runCatching { req.javaClass.getMethod("getParcel").invoke(req) }.getOrNull() as? android.os.Parcelable)
                    ?: (req as? android.os.Parcelable)
                    ?: return false
                data.writeInt(1)
                parcelable.writeToParcel(data, 0)
            } else {
                data.writeInt(0)
            }
            if (method.parameterCount >= 4) {
                data.writeString(SHELL)
                data.writeString(null)
            } else if (method.parameterCount == 3) {
                data.writeString(SHELL)
            }
            data.writeStrongBinder(listenerBinder)
            target.transact(code, data, reply, 0)
            if (reply.dataSize() > 0) reply.readException()
            true
        } finally {
            data.recycle()
            reply.recycle()
        }
    }.getOrDefault(false)

    /** One binder transaction on a system service, as the shell user. False if the method isn't there on this Android. */
    private fun binder(service: String, iface: String, method: String, args: Parcel.() -> Unit): Boolean {
        val code = SystemServiceHelper.getTransactionCode("$iface\$Stub", method) ?: return false
        val target = ShizukuBinderWrapper(SystemServiceHelper.getSystemService(service) ?: return false)
        val data = Parcel.obtain(); val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(iface)
            data.args()
            target.transact(code, data, reply, 0)
            if (reply.dataSize() > 0) reply.readException()
            true
        } catch (_: Throwable) { false } finally { data.recycle(); reply.recycle() }
    }

    /** One shell command run by Shizuku's server; true if it exited cleanly. */
    private fun shell(command: String): Boolean = runCatching {
        val newProcess = Shizuku::class.java.getDeclaredMethod("newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java)
            .apply { isAccessible = true }
        val process = newProcess.invoke(null, arrayOf("sh", "-c", command), null, null) as Process
        process.waitFor() == 0
    }.getOrDefault(false)
}

/** Control Center's first choice for a radio: running Wireless ADB helper, Shizuku when ready, or paired Wireless ADB. */
internal fun modToggle(context: Context, radio: ModShizuku.Radio): Boolean = when {
    ModShell.ready.value -> ModShell.toggle(context, radio)
    ModShizuku.ready(context) -> {
        ModShizuku.selfProvision(context)
        ModShizuku.toggle(context, radio) { ModRadioState.refreshSoon(context) }
    }
    ModShell.paired(context) -> ModShell.toggle(context, radio)
    else -> false
}
