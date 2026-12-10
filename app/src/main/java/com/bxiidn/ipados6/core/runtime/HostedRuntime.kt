package com.bxiidn.ipados6.core.runtime

import android.app.ActivityManager
import android.content.Context
import android.provider.Settings
import com.bxiidn.ipados6.core.engine.Engine
import com.bxiidn.ipados6.core.engine.EngineRun
import com.bxiidn.ipados6.core.system.InstalledSystem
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
class HostedRuntime(private val context: Context, private val engine: Engine) {

    /** The engine is an executable shipped as a native library (the only place an app may execute from). */
    val engineFile: File get() = engine.xnuhost
    val engineBundled: Boolean get() = engineFile.exists()

    @Volatile var state: SessionState = SessionState.STOPPED
        private set

    /** The image set xnuhost boots: systems/<id>/imageset (kernel.kc, the disks and manifest.json). */
    fun imageSet(systemDir: File) = File(systemDir, "imageset")

    /** The session folder: internal storage (unix sockets and FIFOs work there; not in the external files dir). */
    fun sessionDir(system: InstalledSystem) = File(context.filesDir, "sessions/${system.id}")
    fun displaySocket(system: InstalledSystem) = File(sessionDir(system), "display.sock")
    fun inputFifo(system: InstalledSystem) = File(sessionDir(system), "input.txt.live")
    /** The motion FIFO (Android's accelerometer and gyroscope for the guest's motion device: MotionFeed). */
    fun motionFifo(system: InstalledSystem) = File(sessionDir(system), "motion.live")

    /** The session's environment: the motion FIFO, made fresh (xnuhost's app_motion, engine/oneios-ipad/apply.py 7). */
    fun sessionEnv(system: InstalledSystem): Map<String, String> {
        val fifo = motionFifo(system)
        sessionDir(system).mkdirs()
        fifo.delete()
        return if (runCatching { android.system.Os.mkfifo(fifo.path, 0x180) }.isSuccess) mapOf("ONEIOS_APP_MOTION" to fifo.path) else emptyMap()
    }

    /** input.txt (the axes, then `follow`) and its FIFO, made fresh for each session. */
    private fun prepareInput(system: InstalledSystem): File {
        val dir = sessionDir(system).apply { mkdirs() }
        val script = File(dir, "input.txt")
        script.writeText(com.bxiidn.ipados6.core.session.LiveInput.script())
        val fifo = inputFifo(system)
        fifo.delete()
        runCatching { android.system.Os.mkfifo(fifo.path, 0x180) } // 0600
        return script
    }
    fun hasKernelCollection(systemDir: File) = File(imageSet(systemDir), "kernel.kc").isFile || File(systemDir, "kernel/kernel.kc").isFile
    fun hasImageSet(systemDir: File) = File(imageSet(systemDir), "manifest.json").isFile && File(imageSet(systemDir), "kernel.kc").isFile

    /**
     * xnuhost's command line for a session of [system]: no root (hosted mode), the guest's RAM adaptive (xnuhost's
     * ram=auto reads MemAvailable at start and sizes for the tasks) or fixed, the screen of this tablet.
     */
    fun sessionArgs(system: InstalledSystem, systemDir: File, ramMb: Int, cpus: Int, refreshHz: Int, scalePercent: Int, hostHasPac: Boolean): List<String> {
        // The Xiaomi Pad 6's panel, portrait as the iPad's framebuffer is (2880x1800 when turned, 16:10); iPadOS rotates.
        val w = 1800 * scalePercent / 100 / 2 * 2
        val h = 2880 * scalePercent / 100 / 2 * 2
        return listOf(
            "--image", imageSet(systemDir).absolutePath,
            "--data", File(systemDir, "data").absolutePath,
            "--session", sessionDir(system).apply { mkdirs() }.absolutePath,
            "--session-abi", "1",
            "--cpus", cpus.toString(),
            "--ram", if (ramMb <= 0) "auto" else "${ramMb}M",
            "--display", "shm", "--width", w.toString(), "--height", h.toString(), "--hz", refreshHz.toString(), "--scale", "2",
            "--host-device", "auto", "--hw-backend", "treble",
            // touch, pen and keys come from the app's view (LiveInput), not /dev/input, which an app cannot open
            "--no-input", "--input-script", prepareInput(system).absolutePath, "--set", "pen=auto",
            "--set", "session-mode=hosted",
            // An arm64e kernel on a CPU without PAC: xnuhost refuses it under non-pac-emu=auto and runs it under 1
            // (software SIGILL emulation and the 1:1 ARMv8.0 rewrite: OneiOS session/board.rs).
            "--set", if (hostHasPac) "non-pac-emu=auto" else "non-pac-emu=1",
            "--set", "ram-giveback=1",
        )
    }

    /** Starts a session when every check passes; runs it to the end on the caller's coroutine. */
    suspend fun start(checks: List<GateCheck>, args: List<String>, maxRestarts: Int, env: Map<String, String> = emptyMap()): StartResult {
        if (!RuntimeGate.canStart(checks)) return StartResult.Refused(checks)
        state = SessionState.RUNNING
        try {
            engine.session(args, maxRestarts, env) { _, _ -> }
        } finally {
            state = SessionState.STOPPED
        }
        return StartResult.Started
    }

    fun stop() {
        if (state == SessionState.RUNNING) {
            state = SessionState.STOPPING
            engine.stop()
        }
    }

    fun lastSession(): EngineRun? = engine.results.value["session"]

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
