package com.bxiidn.ipados6.core.perf

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import android.os.Process
import android.os.StatFs
import android.os.SystemClock
import android.view.Choreographer
import java.io.File

/** One reading. Null means the value cannot be read on this device from an app (never estimated). */
data class PerfSample(
    val t: Long,
    /** System CPU use from /proc/stat, when Android lets the app read it. */
    val cpuSystemPercent: Float?,
    /** This app's own CPU use, always readable. */
    val cpuAppPercent: Float,
    /** Current frequency of each core in MHz (sysfs), null for a core that cannot be read. */
    val coreMhz: List<Int?>,
    val ramUsedMb: Long,
    val ramTotalMb: Long,
    val gpuBusyPercent: Float?,
    val gpuMhz: Int?,
    val fps: Float?,
    val batteryTempC: Float?,
    val zones: List<Pair<String, Float>>,
    val thermalStatus: Int,
    val storageFreeBytes: Long,
    val storageTotalBytes: Long,
)

/** Samples real counters once per call. Sources: /proc, sysfs (KGSL, cpufreq, thermal zones), Android services. */
class PerfSampler(private val context: Context, private val storageDir: File) {
    private var lastStat: LongArray? = null
    private var lastAppCpuMs = Process.getElapsedCpuTime()
    private var lastWall = SystemClock.elapsedRealtime()
    private val cores = Runtime.getRuntime().availableProcessors()
    private val zoneFiles: List<Pair<String, File>> by lazy { findZones() }

    @Volatile private var frames = 0
    @Volatile private var frameWindowStart = 0L
    @Volatile var fps: Float? = null
        private set
    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (frameWindowStart == 0L) frameWindowStart = frameTimeNanos
            frames++
            val dt = frameTimeNanos - frameWindowStart
            if (dt >= 1_000_000_000L) {
                fps = frames * 1e9f / dt
                frames = 0
                frameWindowStart = frameTimeNanos
            }
            if (fpsRunning) Choreographer.getInstance().postFrameCallback(this)
        }
    }
    @Volatile private var fpsRunning = false

    /** Counts the frames this app's window draws (must be called on the main thread). */
    fun startFps() {
        if (fpsRunning) return
        fpsRunning = true
        frameWindowStart = 0
        frames = 0
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    fun stopFps() { fpsRunning = false }

    fun sample(): PerfSample {
        val now = SystemClock.elapsedRealtime()
        val appCpu = Process.getElapsedCpuTime()
        val wall = (now - lastWall).coerceAtLeast(1)
        val appPct = ((appCpu - lastAppCpuMs).toFloat() / wall / cores * 100f).coerceIn(0f, 100f)
        lastAppCpuMs = appCpu
        lastWall = now

        val am = context.getSystemService(ActivityManager::class.java)
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val batt = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val bt = batt?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)?.takeIf { it != Int.MIN_VALUE }?.div(10f)
        val pm = context.getSystemService(PowerManager::class.java)
        val st = runCatching { StatFs(storageDir.absolutePath) }.getOrNull()

        return PerfSample(
            t = System.currentTimeMillis(),
            cpuSystemPercent = systemCpu(),
            cpuAppPercent = appPct,
            coreMhz = (0 until cores).map { readLong("/sys/devices/system/cpu/cpu$it/cpufreq/scaling_cur_freq")?.let { k -> (k / 1000).toInt() } },
            ramUsedMb = (mi.totalMem - mi.availMem) shr 20,
            ramTotalMb = mi.totalMem shr 20,
            gpuBusyPercent = readLong("/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage")?.toFloat(),
            gpuMhz = readLong("/sys/class/kgsl/kgsl-3d0/gpuclk")?.let { (it / 1_000_000).toInt() }
                ?: readLong("/sys/class/kgsl/kgsl-3d0/clock_mhz")?.toInt(),
            fps = fps,
            batteryTempC = bt,
            zones = zoneFiles.mapNotNull { (n, f) -> readLong(f.path)?.let { v -> n to (if (v > 1000) v / 1000f else v.toFloat()) } }
                .filter { it.second in 5f..130f },
            thermalStatus = pm.currentThermalStatus,
            storageFreeBytes = st?.availableBytes ?: 0,
            storageTotalBytes = st?.totalBytes ?: 0,
        )
    }

    private fun systemCpu(): Float? {
        val line = runCatching { File("/proc/stat").bufferedReader().use { it.readLine() } }.getOrNull() ?: return null
        val v = line.trim().split(Regex("\\s+")).drop(1).mapNotNull { it.toLongOrNull() }
        if (v.size < 4) return null
        val arr = v.toLongArray()
        val prev = lastStat
        lastStat = arr
        if (prev == null || prev.size != arr.size) return null
        val idle = (arr[3] + arr.getOrElse(4) { 0 }) - (prev[3] + prev.getOrElse(4) { 0 })
        val total = arr.sum() - prev.sum()
        return if (total > 0) ((total - idle) * 100f / total).coerceIn(0f, 100f) else null
    }

    private fun readLong(path: String): Long? = runCatching {
        File(path).bufferedReader().use { it.readLine() }?.trim()?.split(' ')?.firstOrNull()?.toLongOrNull()
    }.getOrNull()

    /** Thermal zones the app may read, named by their type (cpu, gpu, skin...). */
    private fun findZones(): List<Pair<String, File>> {
        val dir = File("/sys/class/thermal")
        val all = dir.listFiles { f -> f.name.startsWith("thermal_zone") }.orEmpty()
        val wanted = Regex("(cpu|gpu|skin|battery|soc|xo|quiet|conn)", RegexOption.IGNORE_CASE)
        return all.mapNotNull { z ->
            val type = runCatching { File(z, "type").readText().trim() }.getOrNull() ?: return@mapNotNull null
            if (!wanted.containsMatchIn(type)) return@mapNotNull null
            val temp = File(z, "temp")
            if (runCatching { temp.readText() }.isFailure) null else type to temp
        }.distinctBy { it.first }.take(8)
    }
}
