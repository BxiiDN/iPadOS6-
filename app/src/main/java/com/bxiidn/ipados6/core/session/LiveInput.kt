package com.bxiidn.ipados6.core.session

import android.system.Os
import android.system.OsConstants
import android.view.KeyEvent
import android.view.MotionEvent
import java.io.File
import java.io.FileDescriptor

/**
 * Touch, multitouch, the Xiaomi Smart Pen, a mouse and the volume keys, from the session's view to the guest: lines of
 * xnuhost's input script (OneiOS input_script.rs) written into <session>/input.txt.live, which xnuhost follows (the
 * `follow` step iPadOS6 adds: engine/oneios-ipad/apply.py). No root and no /dev/input: the app's own MotionEvents.
 * Coordinates are the guest frame's (portrait, [FRAME_W] x [FRAME_H]); the axes are declared in input.txt.
 */
class LiveInput(private val fifo: File) {
    private var fd: FileDescriptor? = null
    private var nextTracking = 1
    private val down = HashSet<Int>()
    @Volatile var sent = 0L
        private set

    fun open(): Boolean {
        if (fd != null) return true
        // O_RDWR on a FIFO never blocks and needs no reader yet; O_NONBLOCK drops what does not fit while nobody reads.
        fd = runCatching { Os.open(fifo.path, OsConstants.O_RDWR or OsConstants.O_NONBLOCK or OsConstants.O_CLOEXEC, 0) }.getOrNull()
        return fd != null
    }

    fun close() {
        fd?.let { runCatching { Os.close(it) } }
        fd = null
    }

    private fun write(s: String) {
        val f = fd ?: return
        val b = s.toByteArray()
        if (runCatching { Os.write(f, b, 0, b.size) }.isSuccess) sent++
    }

    private fun fx(x: Float, vw: Int) = (x * FRAME_W / vw).toInt().coerceIn(0, FRAME_W - 1)
    private fun fy(y: Float, vh: Int) = (y * FRAME_H / vh).toInt().coerceIn(0, FRAME_H - 1)

    fun motion(e: MotionEvent, vw: Int, vh: Int): Boolean {
        if (vw <= 0 || vh <= 0) return false
        if (e.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS || e.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER) return pen(e, vw, vh)
        val sb = StringBuilder()
        fun pos(i: Int) {
            sb.append("ev 3 53 ").append(fx(e.getX(i), vw)).append('\n')
            sb.append("ev 3 54 ").append(fy(e.getY(i), vh)).append('\n')
            sb.append("ev 3 58 ").append((e.getPressure(i) * 255).toInt().coerceIn(1, 255)).append('\n')
        }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex
                val slot = e.getPointerId(i) % SLOTS
                sb.append("ev 3 47 ").append(slot).append('\n')
                sb.append("ev 3 57 ").append(nextTracking++ and 0xffff).append('\n')
                pos(i)
                if (down.isEmpty()) sb.append("ev 1 330 1\n")
                down += slot
                sb.append("syn\n")
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until e.pointerCount) {
                    val slot = e.getPointerId(i) % SLOTS
                    if (slot !in down) continue
                    sb.append("ev 3 47 ").append(slot).append('\n')
                    pos(i)
                }
                sb.append("syn\n")
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val slot = e.getPointerId(e.actionIndex) % SLOTS
                sb.append("ev 3 47 ").append(slot).append('\n')
                sb.append("ev 3 57 4294967295\n") // -1 as the 32-bit value: the contact ends
                down -= slot
                if (down.isEmpty()) sb.append("ev 1 330 0\n")
                sb.append("syn\n")
            }
            MotionEvent.ACTION_CANCEL -> {
                for (slot in down) sb.append("ev 3 47 ").append(slot).append("\nev 3 57 4294967295\n")
                down.clear()
                sb.append("ev 1 330 0\nsyn\n")
            }
            else -> return false
        }
        write(sb.toString())
        return true
    }

    /** The pen (its own device in the guest: iOS's pencil digitizer): tip, pressure, hover, the side button. */
    fun pen(e: MotionEvent, vw: Int, vh: Int): Boolean {
        val sb = StringBuilder()
        fun at() {
            sb.append("pen-ev 3 0 ").append(fx(e.x, vw)).append('\n')
            sb.append("pen-ev 3 1 ").append(fy(e.y, vh)).append('\n')
        }
        val button = if (e.buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY != 0) 1 else 0
        when (e.actionMasked) {
            MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE -> {
                sb.append("pen-ev 1 320 1\n"); at()
                sb.append("pen-ev 3 25 16\npen-ev 3 24 0\npen-ev 1 331 ").append(button).append("\npen-syn\n")
            }
            MotionEvent.ACTION_HOVER_EXIT -> sb.append("pen-ev 1 330 0\npen-ev 1 320 0\npen-syn\n")
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                sb.append("pen-ev 1 320 1\n"); at()
                sb.append("pen-ev 3 25 0\npen-ev 3 24 ").append((e.pressure * 4095).toInt().coerceIn(1, 4095)).append('\n')
                sb.append("pen-ev 1 331 ").append(button).append("\npen-ev 1 330 1\npen-syn\n")
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> sb.append("pen-ev 3 24 0\npen-ev 1 330 0\npen-syn\n")
            else -> return false
        }
        write(sb.toString())
        return true
    }

    /** Volume up/down to the guest (the panel device carries the side keys' codes: 115, 114). */
    fun key(e: KeyEvent): Boolean {
        val code = when (e.keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> 115
            KeyEvent.KEYCODE_VOLUME_DOWN -> 114
            else -> return false
        }
        if (e.repeatCount > 0) return true
        write("ev 1 $code ${if (e.action == KeyEvent.ACTION_DOWN) 1 else 0}\nsyn\n")
        return true
    }

    companion object {
        const val FRAME_W = 1800
        const val FRAME_H = 2880
        const val SLOTS = 10

        /** The script xnuhost reads at its start: the touch screen's and the pen's axes, then the live lines. */
        fun script(): String = buildString {
            // touch: slots, tracking ids, position (about 12 units per mm on the Pad 6's 11-inch panel), size, pressure
            append("abs 47 0 ${SLOTS - 1}\n")
            append("abs 57 0 65535\n")
            append("abs 53 0 ${FRAME_W - 1} 12\n")
            append("abs 54 0 ${FRAME_H - 1} 12\n")
            append("abs 48 0 255\n")
            append("abs 58 0 255\n")
            // the pen: position, pressure (4096 levels, as the Xiaomi Smart Pen's), distance
            append("pen-abs 0 0 ${FRAME_W - 1} 12\n")
            append("pen-abs 1 0 ${FRAME_H - 1} 12\n")
            append("pen-abs 24 0 4095\n")
            append("pen-abs 25 0 255\n")
            append("ready\n")
            append("follow\n")
        }
    }
}
