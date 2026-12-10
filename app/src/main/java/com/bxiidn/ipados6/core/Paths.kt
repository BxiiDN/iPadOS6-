package com.bxiidn.ipados6.core

import android.content.Context
import java.io.File

/**
 * Where the app keeps things. Large files (IPSWs, firmware, disks) live in the app's external files directory on the
 * internal storage, so Android removes them with the app and no storage permission is needed.
 */
class Paths(context: Context) {
    private val big: File = context.getExternalFilesDir(null) ?: context.filesDir
    val root: File = big
    val downloads: File = File(big, "downloads").apply { mkdirs() }
    val systems: File = File(big, "systems").apply { mkdirs() }
    val imports: File = File(big, "imports").apply { mkdirs() }
    val state: File = File(context.filesDir, "state").apply { mkdirs() }
    val shaderCache: File = File(context.cacheDir, "shader-cache").apply { mkdirs() }
    val reports: File = File(context.filesDir, "reports").apply { mkdirs() }

    fun system(id: String) = File(systems, id)
}
