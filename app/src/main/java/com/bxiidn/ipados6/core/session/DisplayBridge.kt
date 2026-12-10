package com.bxiidn.ipados6.core.session

import android.view.Surface

/** The native client of xnuhost's shm display (cpp/display_bridge.cpp): frames from <session>/display.sock into a Surface. */
object DisplayBridge {
    val loaded: Boolean = runCatching { System.loadLibrary("ipados6native") }.isSuccess

    @JvmStatic external fun nStart(socketPath: String, surface: Surface, panelWidth: Int, panelHeight: Int, hz: Int): Long
    /** {state (0 waiting, 1 connected, 2 showing, -1 unusable frame), width, height, format, frames} */
    @JvmStatic external fun nInfo(handle: Long): LongArray
    @JvmStatic external fun nStop(handle: Long)
}
