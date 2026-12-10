package com.bxiidn.ipados6.core.session

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.system.Os
import android.system.OsConstants
import java.io.File
import java.io.FileDescriptor

/**
 * Rotation for iPadOS without root: the Pad 6's accelerometer and gyroscope (bmi3x0) through Android's SensorManager,
 * written as "m AX AY AZ GX GY GZ" lines (Android's frame and units) into the session's motion FIFO, from which
 * xnuhost feeds the guest's motion device (engine/oneios-ipad/apply.py 7). iOS's CoreMotion does the sensor fusion
 * (its device-motion and orientation from both sensors), as on an iPad. The tablet has no rotation-vector sensor,
 * so nothing is fused here. Android's device frame is the panel's natural (portrait) one, the frame the guest's
 * framebuffer has.
 */
class MotionFeed(context: Context, private val fifo: File) : SensorEventListener {
    private val sm = context.getSystemService(SensorManager::class.java)
    private val accel = sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val gyro = sm?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private val a = FloatArray(3)
    private val g = FloatArray(3)
    private var haveA = false
    private var fd: FileDescriptor? = null
    private var lastNs = 0L
    @Volatile var sent = 0L
        private set
    val available: Boolean get() = accel != null

    fun start() {
        if (sm == null || accel == null) return
        fd = runCatching { Os.open(fifo.path, OsConstants.O_RDWR or OsConstants.O_NONBLOCK or OsConstants.O_CLOEXEC, 0) }.getOrNull()
        if (fd == null) return
        sm.registerListener(this, accel, SensorManager.SENSOR_DELAY_GAME)
        gyro?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }

    fun stop() {
        sm?.unregisterListener(this)
        fd?.let { runCatching { Os.close(it) } }
        fd = null
    }

    override fun onSensorChanged(e: SensorEvent) {
        when (e.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> { System.arraycopy(e.values, 0, a, 0, 3); haveA = true }
            Sensor.TYPE_GYROSCOPE -> System.arraycopy(e.values, 0, g, 0, 3)
            else -> return
        }
        // 50 Hz at most (xnuhost's sensors-hz paces the guest again)
        if (!haveA || e.timestamp - lastNs < 20_000_000L) return
        lastNs = e.timestamp
        val line = "m %.4f %.4f %.4f %.5f %.5f %.5f\n".format(java.util.Locale.ROOT, a[0], a[1], a[2], g[0], g[1], g[2]).toByteArray()
        val f = fd ?: return
        if (runCatching { Os.write(f, line, 0, line.size) }.isSuccess) sent++
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
