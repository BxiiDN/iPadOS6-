package com.bxiidn.ipados6.core.runtime

import android.app.ActivityManager
import android.content.Context
import android.provider.Settings
import java.io.File

enum class SessionState { STOPPED, STARTING, RUNNING, STOPPING }

sealed interface StartResult {
    data class Refused(val checks: List<GateCheck>) : StartResult
    data object Started : StartResult
}

/**
 * The hosted iPadOS session. It starts only when every gate check passes; this build carries no engine, so it
 * refuses with the measured reasons rather than pretending to boot.
 */
class HostedRuntime(private val context: Context) {

    /** The engine would be an executable shipped as a native library (the only place an app may execute from). */
    val engineFile: File get() = File(context.applicationInfo.nativeLibraryDir, "libxnuhost.so")
    val engineBundled: Boolean get() = engineFile.exists()

    var state: SessionState = SessionState.STOPPED
        private set

    fun start(checks: List<GateCheck>): StartResult {
        if (!RuntimeGate.canStart(checks)) return StartResult.Refused(checks)
        // Every check passed: only possible with an engine in the APK, which this build does not have.
        return StartResult.Refused(checks)
    }

    fun totalRamMb(): Long {
        val am = context.getSystemService(ActivityManager::class.java)
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        return mi.totalMem / (1024 * 1024)
    }

    /** The guest RAM the adaptive setting would give now: what Android can spare, kept between 2 and 5 GB. */
    fun adaptiveGuestRamMb(): Int {
        val am = context.getSystemService(ActivityManager::class.java)
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        val totalMb = mi.totalMem / (1024 * 1024)
        val availMb = mi.availMem / (1024 * 1024)
        val byTotal = totalMb - 3584
        val byAvail = availMb - 768
        return minOf(byTotal, byAvail).coerceIn(2048, 5120).toInt()
    }

    /** Android 14+ developer option "Disable child process restrictions"; null when the value cannot be read. */
    fun childProcessLimitLifted(): Boolean? = runCatching {
        val v = Settings.Global.getString(context.contentResolver, "settings_enable_monitor_phantom_procs")
        when (v?.lowercase()) {
            "false", "0" -> true
            "true", "1" -> false
            null -> false
            else -> null
        }
    }.getOrNull()
}
