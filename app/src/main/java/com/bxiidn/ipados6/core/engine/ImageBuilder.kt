package com.bxiidn.ipados6.core.engine

import android.content.Context
import com.bxiidn.ipados6.core.Status
import com.bxiidn.ipados6.core.system.InstalledSystem
import com.bxiidn.ipados6.core.system.SystemStore
import org.json.JSONObject
import java.io.File

/**
 * The image set xnuhost boots (OneiOS image format 1), made on the tablet with oneios-tool from the firmware the app
 * installed from Apple, in the same steps CI runs (kernel/ipad-image-ci.sh):
 *  1. the installed members moved into one input folder under the names oneios-tool uses (no copy);
 *  2. `image fetch PROFILE INDIR`: every member checked against Apple's IPSW (CRC-32, SHA-256/384 pins) and the few the
 *     installer did not take (the volumes' root hashes, Restore.plist) fetched from Apple;
 *  3. `image build --no-fetch --kernel-kc`: the AEA images decrypted (the key from Apple's key service), the volumes
 *     placed, /private/var read with the tool's APFS reader, the root tweaks with the iPad17,3 device profile, the Data
 *     seed, the manifest and a full verify;
 *  4. identity.adt: the IPSW's DeviceTree decoded; xnuhost takes the iPad's model, target-type, board and /product from it.
 * Nothing leaves the tablet. The set replaces systems/<id>/imageset only after oneios-tool verified it.
 */
class ImageBuilder(private val context: Context, private val engine: Engine, private val systems: SystemStore) {
    /** Always internal storage (symbolic links, unlike the external files folder); see [build]. */
    fun workDir(id: String) = File(File(context.filesDir, "imagework"), id)


    val profileName = "ipados-27.0.1-iPad17,3.toml"

    companion object {
        /** role -> (member path, crc32) of the profile's members. */
        internal fun profileMembers(text: String): Map<String, Pair<String, String>> =
            text.split("[[member]]").drop(1).mapNotNull { block ->
                fun v(k: String) = Regex("""(?m)^$k\s*=\s*"([^"]*)"""").find(block)?.groupValues?.get(1)
                val role = v("role") ?: return@mapNotNull null
                role to ((v("path") ?: "") to (v("crc32") ?: ""))
            }.toMap()
    }

    fun supports(s: InstalledSystem) = s.build == "24A446" && s.board.equals("j820ap", true)

    fun inputs(id: String) = File(systems.dir(id), "inputs")
    fun imageSet(id: String) = File(systems.dir(id), "imageset")
    fun kernelKc(id: String) = File(systems.dir(id), "kernel/kernel.kc")
    fun hasImageSet(id: String) = File(imageSet(id), "manifest.json").isFile && File(imageSet(id), "kernel.kc").isFile

    /** The profile from the APK's assets, as a file oneios-tool can read. */
    private fun profileFile(): File {
        val f = File(context.filesDir, "profiles/$profileName")
        f.parentFile?.mkdirs()
        context.assets.open("engine/profiles/$profileName").use { ins -> f.outputStream().use { ins.copyTo(it) } }
        return f
    }

    /** Moves the installed members into INDIR under their IPSW names; the system's record follows. */
    private fun gather(system: InstalledSystem, log: (String) -> Unit): InstalledSystem {
        val dir = systems.dir(system.id)
        val indir = inputs(system.id).apply { mkdirs() }
        var cur = system
        for (m in system.members) {
            val name = m.path.substringAfterLast('/')
            for ((rel, set) in listOf(m.file to { r: String -> cur = cur.copy(members = cur.members.map { if (it.role == m.role) it.copy(file = r) else it }) },
                m.plainFile to { r: String -> cur = cur.copy(members = cur.members.map { if (it.role == m.role) it.copy(plainFile = r) else it }) })) {
                if (rel == null) continue
                val f = File(dir, rel)
                val target = File(indir, if (rel == m.plainFile) name.removeSuffix(".aea") else name)
                if (f.absoluteFile == target.absoluteFile || !f.isFile) continue
                target.delete()
                if (!f.renameTo(target)) throw java.io.IOException("tidak bisa memindahkan ${f.name} ke folder input")
                set(target.relativeTo(dir).path)
            }
        }
        for (n in listOf("BuildManifest.plist", "Restore.plist")) {
            val f = File(dir, "firmware/$n")
            if (f.isFile) File(indir, n).let { t -> t.delete(); f.renameTo(t) }
        }
        if (cur != system) { systems.save(cur); log("Komponen firmware dipindahkan ke ${indir.name}/ (tanpa salinan).") }
        return cur
    }

    /** inputs.json entries for AEA images this app already decrypted (the .aea is gone, the plain image is there). */
    private fun recordPlain(system: InstalledSystem, members: Map<String, Pair<String, String>>) {
        val indir = inputs(system.id)
        val file = File(indir, "inputs.json")
        val rec = runCatching { JSONObject(file.readText()) }.getOrNull()?.takeIf { it.optString("build") == system.build }
            ?: JSONObject().put("build", system.build).put("members", JSONObject())
        val ms = rec.optJSONObject("members") ?: JSONObject().also { rec.put("members", it) }
        var changed = false
        for (m in system.members.filter { it.isAea && it.plainFile != null }) {
            val plain = File(systems.dir(system.id), m.plainFile!!)
            val (path, crc) = members[m.role] ?: continue
            if (!plain.isFile || File(indir, path.substringAfterLast('/')).isFile) continue
            if (ms.optJSONObject(m.role)?.optLong("plain_size") == plain.length()) continue
            ms.put(m.role, JSONObject().put("member", path).put("size", m.bytes).put("crc32", crc).put("plain_size", plain.length()))
            changed = true
        }
        if (changed) file.writeText(rec.toString(2))
    }

    private fun networkUp(): Boolean {
        val cm = context.getSystemService(android.net.ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private fun openSource(src: String): com.bxiidn.ipados6.core.zip.RandomSource = when {
        src.startsWith("https://") -> com.bxiidn.ipados6.core.zip.HttpRangeSource(src, com.bxiidn.ipados6.core.catalog.CatalogRepository.USER_AGENT)
        src.startsWith("content://") -> com.bxiidn.ipados6.core.zip.UriSource(context.contentResolver, android.net.Uri.parse(src))
        else -> com.bxiidn.ipados6.core.zip.FileSource(File(src))
    }

    /**
     * The profile's members that are not in INDIR, taken from the system's source (Apple's IPSW over HTTPS with the
     * app's resolver and TLS, or the imported IPSW, offline) and checked by CRC-32; a partial member resumes. Members
     * already there, and AEA images whose plain image is there, are not read again. Returns an error text or null.
     */
    private fun fillMissing(sys: InstalledSystem, members: Map<String, Pair<String, String>>, indir: File, log: (String) -> Unit): String? {
        val missing = members.filter { (_, pm) ->
            val name = pm.first.substringAfterLast('/')
            !File(indir, name).isFile && !(name.endsWith(".aea") && File(indir, name.removeSuffix(".aea")).isFile)
        }
        if (missing.isEmpty()) { log("Semua komponen profil sudah ada di tablet."); return null }
        if (sys.source.isBlank()) return "Sumber IPSW sistem ini tidak tercatat; impor IPSW lagi."
        return runCatching {
            openSource(sys.source).use { source ->
                val dir = com.bxiidn.ipados6.core.zip.ZipDirectory.read(source)
                for ((role, pm) in missing) {
                    val m = dir[pm.first] ?: return@use "IPSW tidak punya ${pm.first} ($role)."
                    val out = File(indir, pm.first.substringAfterLast('/'))
                    log("Mengambil $role: ${m.name} (${m.size} byte)")
                    val r = com.bxiidn.ipados6.core.zip.MemberExtractor.extract(dir, m, out)
                    if (!r.crcOk) { out.delete(); return@use "${m.name}: CRC-32 tidak cocok." }
                }
                log("${missing.size} komponen diambil dan cocok CRC-32.")
                null
            }
        }.getOrElse { "Mengambil komponen yang kurang gagal: ${it.message}" }
    }

    suspend fun build(system: InstalledSystem, log: (String) -> Unit): Pair<Status, String> {
        if (!supports(system)) return Status.FAILED to "Belum ada profil image untuk ${system.build} ${system.board}."
        val kc = kernelKc(system.id).takeIf { it.isFile } ?: File(imageSet(system.id), "kernel.kc").takeIf { it.isFile }
            ?: return Status.FAILED to "kernel.kc belum ada: jalankan \"Siapkan kernel\" dulu."
        val profile = profileFile()
        val members = profileMembers(profile.readText())
        val sys = gather(system, log)
        recordPlain(sys, members)
        val indir = inputs(sys.id)

        // The members: oneios-tool checks them against Apple's IPSW and fetches what is missing; where it cannot (no
        // network for it, a source that is a file the user imported), the app takes the missing members from the
        // system's own source with its Kotlin reader (the installer's), and the build then runs from the folder alone.
        val online = sys.source.startsWith("https://") && networkUp()
        if (online) {
            log("Memeriksa komponen terhadap IPSW Apple dan mengambil yang kurang (root hash)")
            val fetch = engine.tool("image-fetch", listOf("image", "fetch", profile.path, indir.path, "-j", "4"), 3600)
            if (fetch.status != Status.VERIFIED) {
                log("oneios-tool image fetch: ${fetch.summary}. Komponen yang kurang diambil oleh aplikasi.")
                fillMissing(sys, members, indir, log)?.let { return Status.FAILED to it }
            }
        } else {
            log("Mode offline: komponen yang kurang diambil dari sumber sistem (${sys.source.substringAfterLast('/').take(60)})")
            fillMissing(sys, members, indir, log)?.let { return Status.FAILED to it }
        }

        // kernel.kc must not be inside the folder the build writes to
        val kcIn = File(systems.dir(sys.id), "kernel").apply { mkdirs() }
        val kcFile = File(kcIn, "kernel.kc")
        if (kc.absoluteFile != kcFile.absoluteFile) { kcFile.delete(); kc.renameTo(kcFile) }
        val out = File(systems.dir(sys.id), "imageset.new").apply { deleteRecursively() }
        // The work folder holds the copied /private/var, which has symbolic links (db/timezone/localtime and
        // others): the external files folder (FUSE) refuses them with EACCES, so the work is always in internal
        // storage, whatever holds the system. A work folder an older version left beside the system goes too.
        File(systems.dir(sys.id), "imagework").deleteRecursively()
        val work = workDir(sys.id).apply { deleteRecursively(); mkdirs() }
        log("oneios-tool image build: dekripsi AEA, volume APFS, /private/var, tweak iPad17,3, seed Data, manifest, verifikasi")
        val r = engine.tool(
            "image-build",
            listOf("image", "build", profile.path, "--indir", indir.path, "--out", out.path, "--work", work.path,
                "--no-fetch", "--kernel-kc", kcFile.path, "-j", "4"),
            0, mapOf("ONEIOS_GUEST_DEVICE" to "iPad17,3"),
        )
        work.deleteRecursively()
        if (r.status != Status.VERIFIED || !File(out, "manifest.json").isFile) {
            out.deleteRecursively()
            return Status.FAILED to "Image build gagal: ${r.summary}"
        }
        val dt = File(indir, (members["devicetree"]?.first ?: "").substringAfterLast('/'))
        if (dt.isFile) {
            val id = engine.tool("im4p", listOf("image", "im4p", dt.path, File(out, "identity.adt").path), 120)
            if (id.status != Status.VERIFIED) log("identity.adt tidak dibuat (${id.summary}); xnuhost memakai identitas bawaannya.")
        } else log("DeviceTree tidak ada di input; xnuhost memakai identitas bawaannya.")
        val old = imageSet(sys.id)
        old.deleteRecursively()
        if (!out.renameTo(old)) return Status.FAILED to "Tidak bisa memasang image set baru."
        // the AEA images that image build decrypted: the record follows the plain images
        val decrypted = sys.copy(members = sys.members.map { m ->
            val plain = File(indir, m.path.substringAfterLast('/').removeSuffix(".aea"))
            if (m.isAea && m.plainFile == null && plain.isFile) m.copy(plainFile = plain.relativeTo(systems.dir(sys.id)).path) else m
        })
        if (decrypted != sys) systems.save(decrypted)
        val manifest = JSONObject(File(old, "manifest.json").readText())
        val n = manifest.optJSONArray("files")?.length() ?: 0
        return Status.VERIFIED to "Image set ${manifest.optString("id")} siap: $n berkas, terverifikasi oneios-tool."
    }
}
