package com.bxiidn.ipados6.core.system

import android.content.ContentResolver
import android.net.Uri
import com.bxiidn.ipados6.core.Paths
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** One member of the firmware as installed, with what its checks gave. */
data class InstalledMember(
    val role: String,
    val path: String,
    val file: String,
    val bytes: Long,
    val crcOk: Boolean,
    /** "match", "mismatch", "aea" (encrypted: Apple's digest is of the decrypted image) or "none". */
    val digest: String,
    /** For an AEA image: the decrypted file, relative to the system folder, once oneios-tool made it. */
    val plainFile: String? = null,
) {
    val isAea: Boolean get() = path.endsWith(".aea")
    /** Still encrypted: an AEA image without its decrypted file. */
    val encrypted: Boolean get() = isAea && plainFile == null
    fun toJson(): JSONObject = JSONObject().put("role", role).put("path", path).put("file", file).put("bytes", bytes)
        .put("crcOk", crcOk).put("digest", digest).put("plainFile", plainFile)
    companion object {
        fun fromJson(o: JSONObject) = InstalledMember(
            o.getString("role"), o.getString("path"), o.getString("file"), o.getLong("bytes"),
            o.getBoolean("crcOk"), o.optString("digest", "none"),
            if (o.isNull("plainFile")) null else o.optString("plainFile").takeIf { it.isNotEmpty() },
        )
    }
}

data class SystemConfig(val ramMb: Int = 0, val dataDiskGb: Int = 32) {
    fun toJson(): JSONObject = JSONObject().put("ramMb", ramMb).put("dataDiskGb", dataDiskGb)
    companion object {
        fun fromJson(o: JSONObject?) = SystemConfig(o?.optInt("ramMb", 0) ?: 0, o?.optInt("dataDiskGb", 32) ?: 32)
    }
}

data class InstalledSystem(
    val id: String,
    val major: Int,
    val version: String,
    val build: String,
    val identifier: String,
    val board: String,
    val source: String,
    val installedAt: Long,
    val members: List<InstalledMember>,
    val config: SystemConfig,
    val runtimeVersion: Int,
) {
    val title: String get() = "iPadOS $version ($build)"
    val allCrcOk: Boolean get() = members.isNotEmpty() && members.all { it.crcOk }
    val anyDigestMismatch: Boolean get() = members.any { it.digest == "mismatch" }
    val encryptedMembers: List<InstalledMember> get() = members.filter { it.encrypted }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("major", major).put("version", version).put("build", build).put("identifier", identifier)
        .put("board", board).put("source", source).put("installedAt", installedAt)
        .put("members", JSONArray().also { a -> members.forEach { a.put(it.toJson()) } })
        .put("config", config.toJson()).put("runtimeVersion", runtimeVersion)

    companion object {
        fun fromJson(o: JSONObject): InstalledSystem {
            val m = o.optJSONArray("members") ?: JSONArray()
            return InstalledSystem(
                id = o.getString("id"), major = o.getInt("major"), version = o.getString("version"),
                build = o.getString("build"), identifier = o.optString("identifier"), board = o.optString("board"),
                source = o.optString("source"), installedAt = o.optLong("installedAt"),
                members = List(m.length()) { InstalledMember.fromJson(m.getJSONObject(it)) },
                config = SystemConfig.fromJson(o.optJSONObject("config")),
                runtimeVersion = o.optInt("runtimeVersion", 0),
            )
        }
    }
}

data class SystemUsage(val firmwareBytes: Long, val diskLogical: Long, val diskAllocated: Long, val snapshotsAllocated: Long, val snapshots: List<String>)

/**
 * Installed systems, one directory each (systems/<id>): system.json, firmware/, data/data.img (the engine's sparse Data store) and
 * snapshots/<name>/disk.img. Every version's data is separate; updating the app (the runtime) never touches them.
 */
class SystemStore(private val paths: Paths) {
    private val flow = MutableStateFlow(scan())
    val systems: StateFlow<List<InstalledSystem>> = flow

    fun refresh() { flow.value = scan() }

    private fun scan(): List<InstalledSystem> =
        (paths.systems.listFiles() ?: emptyArray()).filter { it.isDirectory }.mapNotNull { dir ->
            runCatching { InstalledSystem.fromJson(JSONObject(File(dir, "system.json").readText())) }.getOrNull()
        }.sortedByDescending { it.installedAt }

    fun get(id: String) = flow.value.firstOrNull { it.id == id }

    fun dir(id: String) = paths.system(id)
    /** xnuhost's Data store: created sparse (32 GiB, seeded) by the engine on a system's first start. */
    fun disk(id: String) = File(dir(id), "data/data.img")
    fun firmwareDir(id: String) = File(dir(id), "firmware")
    private fun snapshotsDir(id: String) = File(dir(id), "snapshots")

    fun save(s: InstalledSystem) {
        val d = dir(s.id).apply { mkdirs() }
        val tmp = File(d, "system.json.tmp")
        tmp.writeText(s.toJson().toString(1))
        if (!tmp.renameTo(File(d, "system.json"))) throw IOException("cannot write system.json")
        refresh()
    }

    fun updateConfig(id: String, f: (SystemConfig) -> SystemConfig) {
        val s = get(id) ?: return
        val n = f(s.config)
        // Grow only a store the engine already made (an empty file made here would skip the engine's seeding).
        if (n.dataDiskGb > s.config.dataDiskGb && disk(id).exists()) SparseIo.createOrGrow(disk(id), n.dataDiskGb.toLong() shl 30)
        save(s.copy(config = n.copy(dataDiskGb = maxOf(n.dataDiskGb, s.config.dataDiskGb))))
    }

    /** The data directory; the store itself is made by the engine at the first start, then grown to the setting. */
    fun ensureDisk(id: String) {
        val s = get(id) ?: return
        File(dir(id), "data").mkdirs()
        if (disk(id).exists()) SparseIo.createOrGrow(disk(id), s.config.dataDiskGb.toLong() shl 30)
    }

    fun usage(id: String): SystemUsage {
        val fw = firmwareDir(id).walkTopDown().filter { it.isFile }.sumOf { it.length() }
        val d = disk(id)
        val snaps = (snapshotsDir(id).listFiles() ?: emptyArray()).filter { it.isDirectory }
        val snapAlloc = snaps.sumOf { s -> File(s, "disk.img").let { if (it.exists()) maxOf(0L, SparseIo.allocated(it)) else 0L } }
        return SystemUsage(fw, if (d.exists()) d.length() else 0, if (d.exists()) SparseIo.allocated(d) else 0, snapAlloc, snaps.map { it.name }.sorted())
    }

    fun snapshot(id: String, name: String, progress: (Long, Long) -> Unit = { _, _ -> }) {
        val clean = name.trim().replace(Regex("[^A-Za-z0-9 ._-]"), "_").ifBlank { "snapshot" }
        val src = disk(id)
        if (!src.exists()) throw IOException("Disk data belum ada.")
        val target = File(snapshotsDir(id), clean)
        if (target.exists()) throw IOException("Snapshot \"$clean\" sudah ada.")
        SparseIo.copy(src, File(target, "disk.img"), progress)
        File(target, "meta.json").writeText(JSONObject().put("createdAt", System.currentTimeMillis()).toString())
        refresh()
    }

    fun restoreSnapshot(id: String, name: String, progress: (Long, Long) -> Unit = { _, _ -> }) {
        val src = File(File(snapshotsDir(id), name), "disk.img")
        if (!src.exists()) throw IOException("Snapshot tidak ditemukan.")
        SparseIo.copy(src, disk(id), progress)
    }

    fun deleteSnapshot(id: String, name: String) {
        File(snapshotsDir(id), name).deleteRecursively()
        refresh()
    }

    /** Erases iPadOS's data: the store goes, and the engine makes it again from the seed at the next start. */
    fun reset(id: String) {
        if (get(id) == null) return
        disk(id).delete()
    }

    fun uninstall(id: String) {
        dir(id).deleteRecursively()
        refresh()
    }

    /** Exports system.json and the data disk as one ZIP (zero blocks compress to almost nothing). */
    fun export(id: String, resolver: ContentResolver, uri: Uri, progress: (Long, Long) -> Unit = { _, _ -> }) {
        val s = get(id) ?: throw IOException("Sistem tidak ditemukan.")
        val out = resolver.openOutputStream(uri) ?: throw IOException("Tidak bisa menulis ke tujuan.")
        ZipOutputStream(out.buffered(1 shl 20)).use { z ->
            z.putNextEntry(ZipEntry("system.json"))
            z.write(s.toJson().toString(1).toByteArray())
            z.closeEntry()
            val d = disk(id)
            if (d.exists()) {
                z.putNextEntry(ZipEntry("data/data.img"))
                SparseIo.writeTo(d, z, progress)
                z.closeEntry()
            }
        }
    }

    /** Imports a data export into the installed system it came from (same id). Firmware is never imported this way. */
    fun importData(resolver: ContentResolver, uri: Uri): String {
        val ins = resolver.openInputStream(uri) ?: throw IOException("Tidak bisa membaca file.")
        var targetId: String? = null
        ZipInputStream(ins.buffered(1 shl 20)).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                when (e.name) {
                    "system.json" -> {
                        val meta = InstalledSystem.fromJson(JSONObject(z.readBytes().toString(Charsets.UTF_8)))
                        if (get(meta.id) == null) throw IOException("Pasang ${meta.title} dulu, lalu impor datanya.")
                        targetId = meta.id
                    }
                    "data/data.img", "data/disk.img" -> {
                        val id = targetId ?: throw IOException("Ekspor tidak valid: system.json harus di awal.")
                        val tmp = File(dir(id), "data/data.img.import")
                        SparseIo.readFrom(z, tmp)
                        val d = disk(id)
                        d.delete()
                        if (!tmp.renameTo(d)) throw IOException("Tidak bisa mengganti disk.")
                    }
                }
            }
        }
        return targetId ?: throw IOException("Ekspor tidak berisi system.json.")
    }
}
