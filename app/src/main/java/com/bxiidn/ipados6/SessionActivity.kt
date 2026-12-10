package com.bxiidn.ipados6

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import com.bxiidn.ipados6.core.session.DisplayBridge
import com.bxiidn.ipados6.core.session.LiveInput

/**
 * The running iPadOS, full screen: the guest's frame (xnuhost's shm display, DisplayBridge) in a SurfaceView at the
 * panel's own portrait size, and the view's touches, pen and volume keys back to the guest (LiveInput). Leaving it
 * keeps the session running (stop it from Installed Systems or Engine & Boot Log).
 */
class SessionActivity : Activity() {
    private var handle = 0L
    private lateinit var input: LiveInput
    private var motion: com.bxiidn.ipados6.core.session.MotionFeed? = null
    private lateinit var surface: SurfaceView
    private lateinit var status: TextView
    private val ui = Handler(Looper.getMainLooper())
    private var shown = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val graph = (application as App).graph
        val id = intent.getStringExtra(EXTRA_SYSTEM) ?: return finish()
        val system = graph.systems.get(id) ?: return finish()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
        val socket = graph.runtime.displaySocket(system)
        input = LiveInput(graph.runtime.inputFifo(system))
        motion = com.bxiidn.ipados6.core.session.MotionFeed(this, graph.runtime.motionFifo(system))
        surface = SurfaceView(this)
        status = TextView(this).apply {
            setTextColor(Color.WHITE)
            setBackgroundColor(0x99000000.toInt())
            textSize = 13f
            setPadding(24, 12, 24, 12)
            text = "Menunggu layar iPadOS dari engine..."
        }
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(surface, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            addView(status, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START))
        }
        setContentView(root)
        surface.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(h: SurfaceHolder) {
                if (DisplayBridge.loaded && handle == 0L) {
                    handle = DisplayBridge.nStart(socket.path, h.surface, LiveInput.FRAME_W, LiveInput.FRAME_H, graph.settings.state.value.refreshHz)
                }
            }
            override fun surfaceChanged(h: SurfaceHolder, format: Int, width: Int, height: Int) = Unit
            override fun surfaceDestroyed(h: SurfaceHolder) {
                if (handle != 0L) { DisplayBridge.nStop(handle); handle = 0L }
            }
        })
        surface.setOnTouchListener { v, e -> input.open(); input.motion(e, v.width, v.height) }
        surface.setOnGenericMotionListener { v, e -> input.open(); input.pen(e, v.width, v.height) }
        hideBars()
        poll()
    }

    private fun poll() {
        val h = handle
        if (h != 0L) {
            val i = DisplayBridge.nInfo(h)
            val state = i.getOrNull(0) ?: 0L
            status.text = when (state) {
                2L -> "iPadOS ${i[1]}×${i[2]} · ${i[4]} frame · input ${input.sent} · motion ${motion?.sent ?: 0}"
                1L -> "Tersambung ke engine, menunggu frame pertama..."
                -1L -> "Format frame tidak didukung (${i[3]})"
                else -> "Menunggu layar iPadOS dari engine (boot berjalan; log di Engine & Boot Log)..."
            }
            if (state == 2L && !shown) {
                shown = true
                ui.postDelayed({ status.visibility = View.GONE }, 4000)
            }
        }
        ui.postDelayed(::poll, 500)
    }

    private fun hideBars() {
        window.insetsController?.let {
            it.hide(WindowInsets.Type.systemBars())
            it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideBars()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        input.open()
        if (input.key(event)) return true
        return super.dispatchKeyEvent(event)
    }

    override fun onResume() {
        super.onResume()
        motion?.start()
    }

    override fun onPause() {
        motion?.stop()
        super.onPause()
    }

    override fun onDestroy() {
        ui.removeCallbacksAndMessages(null)
        if (handle != 0L) { DisplayBridge.nStop(handle); handle = 0L }
        input.close()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_SYSTEM = "system"
    }
}
