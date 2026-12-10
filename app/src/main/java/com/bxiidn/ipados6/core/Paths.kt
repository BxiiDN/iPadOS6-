package com.bxiidn.ipados6.core

import android.content.Context
import java.io.File

/**
 * Where the app keeps things. Large files (IPSWs, firmware, image sets, disks) live in the app's private internal
 * storage (files/data, the same /data partition as before), so Android removes them with the app, no storage
 * permission is needed, and what the engine needs works there: hard links (the image set links the volumes instead of
 * copying 17 GB), unix sockets (the session's display.sock) and FIFOs (the live input). The external files directory
 * (FUSE) has none of these; a tablet that already has systems there keeps using it.
 */
class Paths(context: Context) {
    private val legacy: File? = context.getExternalFilesDir(null)?.takeIf { File(it, "systems").list()?.isNotEmpty() == true }
    private val big: File = legacy ?: File(context.filesDir, "data").apply { mkdirs() }
    /** The session folders (display.sock, input FIFO): always internal, whatever [big] is. */
    val sessions: File = File(context.filesDir, "sessions").apply { mkdirs() }
    val legacyExternal: Boolean get() = legacy != null
    val root: File = big
    val downloads: File = File(big, "downloads").apply { mkdirs() }
    val systems: File = File(big, "systems").apply { mkdirs() }
    val imports: File = File(big, "imports").apply { mkdirs() }
    val state: File = File(context.filesDir, "state").apply { mkdirs() }
    val shaderCache: File = File(context.cacheDir, "shader-cache").apply { mkdirs() }
    val reports: File = File(context.filesDir, "reports").apply { mkdirs() }

    fun system(id: String) = File(systems, id)
}
