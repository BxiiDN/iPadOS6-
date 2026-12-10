package com.bxiidn.ipados6.core.system

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import com.bxiidn.ipados6.BuildConfig
import com.bxiidn.ipados6.core.Paths
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * A full backup of the app's own data, for a move between APKs signed with different certificates (Android removes
 * an app's data when it is uninstalled, and an APK with another certificate can only be installed after that).
 *
 * In the archive: the settings, the catalog and job lists, the engine results and crash records, and for every
 * installed system its system.json and, when asked, its Data store and snapshots. Firmware is never in it: it is
 * Apple's, and "Instal langsung" fetches it again from Apple into the same system, keeping the restored data.
 */
class BackupManager(private val context: Context, private val paths: Paths, private val systems: SystemStore) {

    data class Summary(val files: Int, val bytes: Long, val systems: Int)

    private val prefsFile get() = File(context.applicationInfo.dataDir, "shared_prefs/settings.xml")

    fun export(resolver: ContentResolver, uri: Uri, withDisks: Boolean, progress: (String) -> Unit): Summary {
        var files = 0
        var bytes = 0L
        val out = resolver.openOutputStream(uri) ?: throw IOException("Tidak bisa menulis ke tujuan.")
        ZipOutputStream(out.buffered(1 shl 20)).use { z ->
            fun put(name: String, f: File) {
                if (!f.isFile) return
                progress(name)
                z.putNextEntry(ZipEntry(name))
                f.inputStream().use { it.copyTo(z, 1 shl 20) }
                z.closeEntry()
                files++
                bytes += f.length()
            }
            z.putNextEntry(ZipEntry("backup.json"))
            z.write(
                JSONObject().put("format", 1).put("app", BuildConfig.APPLICATION_ID).put("version", BuildConfig.VERSION_NAME)
                    .put("createdAt", System.currentTimeMillis()).put("withDisks", withDisks).toString(1).toByteArray()
            )
            z.closeEntry()
            put("prefs/settings.xml", prefsFile)
            paths.state.listFiles()?.forEach { put("state/${it.name}", it) }
            File(context.filesDir, "engine/results.json").let { put("engine/results.json", it) }
            File(context.filesDir, "crashes").listFiles()?.forEach { put("crashes/${it.name}", it) }
            for (s in systems.systems.value) {
                put("systems/${s.id}/system.json", File(systems.dir(s.id), "system.json"))
                if (withDisks) {
                    put("systems/${s.id}/data/data.img", systems.disk(s.id))
                    File(systems.dir(s.id), "snapshots").listFiles()?.forEach { snap ->
                        snap.listFiles()?.forEach { put("systems/${s.id}/snapshots/${snap.name}/${it.name}", it) }
                    }
                }
            }
        }
        return Summary(files, bytes, systems.systems.value.size)
    }

    /** Restores a backup into this install. Existing files of the same names are replaced; firmware stays as it is. */
    fun restore(resolver: ContentResolver, uri: Uri, progress: (String) -> Unit): Summary {
        var files = 0
        var bytes = 0L
        val ids = HashSet<String>()
        val ins = resolver.openInputStream(uri) ?: throw IOException("Tidak bisa membaca file.")
        ZipInputStream(ins.buffered(1 shl 20)).use { z ->
            var sawHeader = false
            while (true) {
                val e = z.nextEntry ?: break
                val name = e.name
                if (name.contains("..") || name.startsWith("/")) throw IOException("Nama berkas tidak aman di cadangan: $name")
                progress(name)
                val target: File = when {
                    name == "backup.json" -> {
                        val o = JSONObject(z.readBytes().toString(Charsets.UTF_8))
                        if (o.optString("app") != BuildConfig.APPLICATION_ID) throw IOException("Ini bukan cadangan iPadOS6.")
                        sawHeader = true
                        continue
                    }
                    !sawHeader -> throw IOException("Cadangan tidak valid: backup.json harus di awal.")
                    name == "prefs/settings.xml" -> prefsFile
                    name.startsWith("state/") -> File(paths.state, name.removePrefix("state/"))
                    name == "engine/results.json" -> File(context.filesDir, name)
                    name.startsWith("crashes/") -> File(context.filesDir, name)
                    name.startsWith("systems/") -> {
                        ids += name.removePrefix("systems/").substringBefore('/')
                        File(paths.systems, name.removePrefix("systems/"))
                    }
                    else -> continue
                }
                target.parentFile?.mkdirs()
                val tmp = File(target.path + ".restore")
                if (name.endsWith(".img")) SparseIo.readFrom(z, tmp) else tmp.outputStream().use { z.copyTo(it, 1 shl 20) }
                if (!tmp.renameTo(target)) { target.delete(); if (!tmp.renameTo(target)) throw IOException("Tidak bisa menulis ${target.name}") }
                files++
                bytes += target.length()
            }
        }
        systems.refresh()
        return Summary(files, bytes, ids.size)
    }
}
