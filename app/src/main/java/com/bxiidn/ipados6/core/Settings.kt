package com.bxiidn.ipados6.core

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class ThemeMode { SYSTEM, DARK, LIGHT }
enum class WindowMode { FULLSCREEN, FLOATING }

data class AppSettings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val wifiOnly: Boolean = true,
    val pauseWhenHot: Boolean = true,
    /** 0 = adaptive (from the device's free memory at start). */
    val guestRamMb: Int = 0,
    val windowMode: WindowMode = WindowMode.FULLSCREEN,
    val refreshHz: Int = 120,
    val renderScalePercent: Int = 100,
    val dynamicResolution: Boolean = true,
    /** Crash recovery: start a session again after a kernel panic or an engine fault. */
    val autoRestart: Boolean = true,
    val maxRestarts: Int = 2,
)

/** App settings in SharedPreferences. Nothing leaves the device. */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val flow = MutableStateFlow(load())
    val state: StateFlow<AppSettings> = flow

    private fun load() = AppSettings(
        theme = runCatching { ThemeMode.valueOf(prefs.getString("theme", "SYSTEM")!!) }.getOrDefault(ThemeMode.SYSTEM),
        wifiOnly = prefs.getBoolean("wifiOnly", true),
        pauseWhenHot = prefs.getBoolean("pauseWhenHot", true),
        guestRamMb = prefs.getInt("guestRamMb", 0),
        windowMode = runCatching { WindowMode.valueOf(prefs.getString("windowMode", "FULLSCREEN")!!) }.getOrDefault(WindowMode.FULLSCREEN),
        refreshHz = prefs.getInt("refreshHz", 120),
        renderScalePercent = prefs.getInt("renderScalePercent", 100),
        dynamicResolution = prefs.getBoolean("dynamicResolution", true),
        autoRestart = prefs.getBoolean("autoRestart", true),
        maxRestarts = prefs.getInt("maxRestarts", 2),
    )

    fun update(f: (AppSettings) -> AppSettings) {
        val n = f(flow.value)
        prefs.edit()
            .putString("theme", n.theme.name)
            .putBoolean("wifiOnly", n.wifiOnly)
            .putBoolean("pauseWhenHot", n.pauseWhenHot)
            .putInt("guestRamMb", n.guestRamMb)
            .putString("windowMode", n.windowMode.name)
            .putInt("refreshHz", n.refreshHz)
            .putInt("renderScalePercent", n.renderScalePercent)
            .putBoolean("dynamicResolution", n.dynamicResolution)
            .putBoolean("autoRestart", n.autoRestart)
            .putInt("maxRestarts", n.maxRestarts)
            .apply()
        flow.value = n
    }
}
