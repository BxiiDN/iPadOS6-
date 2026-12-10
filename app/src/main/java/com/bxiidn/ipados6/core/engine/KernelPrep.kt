package com.bxiidn.ipados6.core.engine

import com.bxiidn.ipados6.core.Status
import com.bxiidn.ipados6.core.system.InstalledSystem
import com.bxiidn.ipados6.core.zip.toHex
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * The hosted kernel collection (kernel.kc) for an installed iPadOS, made on the tablet:
 *  1. the kernel kit from this project's GitHub release (xnu.macho, APSL; the prelink records, addresses only;
 *     XnuPrelink's fixtures), each file checked against kit.json and the zip against its published SHA-256;
 *  2. the kernelcache already installed from Apple's IPSW, decoded with oneios-tool (image im4p) and checked against
 *     the SHA-256 the kit was made for;
 *  3. oneios-tool prelink build: every step, the audit against the known-good pairs, the stub check;
 *  4. kernel.kc compared with the collection CI made from the same inputs (it must be the same bytes).
 * Apple's kexts end up only in this tablet's kernel.kc, never anywhere else.
 */
class KernelPrep(private val engine: Engine, private val work: File) {
    companion object { const val KIT_TAG = "v0.3.0-native" }

    data class Kit(val dir: File, val json: JSONObject) {
        val build: String get() = json.getString("build")
        val board: String get() = json.getString("board")
        val kernelcacheSha: String get() = json.getJSONObject("kernelcache").getString("decodedSha256")
        val collectionSha: String get() = json.getString("collectionSha256")
    }

    /** Kits exist for these (build, board) pairs. */
    fun supports(s: InstalledSystem) = s.build == "24A446" && s.board.equals("j820ap", true)

    /** The release that carries the kit; kit.json pins the kernel.kc its records give, whatever release the APK is. */
    val kitTag: String = KIT_TAG
    private val kitName = "ipados6-kernel-kit-24A446-j820ap.zip"
    private fun url(name: String) = "https://github.com/BxiiDN/iPadOS6-/releases/download/$kitTag/$name"

    private fun download(url: String, out: File) {
        var c = URL(url).openConnection() as HttpURLConnection
        c.instanceFollowRedirects = true
        c.connectTimeout = 20_000
        c.readTimeout = 60_000
        if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}: $url")
        out.parentFile?.mkdirs()
        c.inputStream.use { ins -> out.outputStream().use { ins.copyTo(it, 1 shl 20) } }
        c.disconnect()
    }

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { ins -> val b = ByteArray(1 shl 20); while (true) { val r = ins.read(b); if (r < 0) break; md.update(b, 0, r) } }
        return md.digest().toHex()
    }

    fun fetchKit(log: (String) -> Unit): Kit {
        val dir = File(work, "kit-24A446-j820ap")
        val zip = File(work, kitName)
        log("Mengunduh kit kernel ${url(kitName)}")
        download(url(kitName), zip)
        val sums = File(work, "kernel-kit.sha256")
        download(url("kernel-kit.sha256"), sums)
        val want = sums.readText().trim().substringBefore(' ')
        val got = sha256(zip)
        if (want != got) throw IOException("SHA-256 kit tidak cocok ($got, rilis mencatat $want)")
        dir.deleteRecursively()
        dir.mkdirs()
        ZipInputStream(zip.inputStream().buffered()).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                if (e.isDirectory) continue
                if (e.name.contains("..")) throw IOException("nama tidak aman di kit: ${e.name}")
                val f = File(dir, e.name)
                f.parentFile?.mkdirs()
                f.outputStream().use { z.copyTo(it) }
            }
        }
        val json = JSONObject(File(dir, "kit.json").readText())
        val files = json.getJSONObject("files")
        for (name in files.keys()) {
            if (name == "kit.json") continue
            val f = File(dir, name)
            if (!f.isFile || sha256(f) != files.getJSONObject(name).getString("sha256")) throw IOException("berkas kit rusak: $name")
        }
        log("Kit terverifikasi: ${files.length()} berkas, OneiOS ${json.optString("oneios").take(10)}")
        return Kit(dir, json)
    }

    /** Runs the whole preparation; returns the result of the prelink run (VERIFIED only when kernel.kc matches CI's). */
    suspend fun prepare(system: InstalledSystem, systemDir: File, log: (String) -> Unit): Pair<Status, String> {
        if (!supports(system)) return Status.FAILED to "Belum ada kit kernel untuk ${system.build} ${system.board}."
        val kit = fetchKit(log)
        val member = system.members.firstOrNull { it.role == "kernelcache" } ?: return Status.FAILED to "Kernelcache tidak terpasang; instal ulang firmware."
        val im4p = File(systemDir, member.file)
        val decoded = File(work, "kernelcache-${system.build}-${system.board}.macho")
        val dec = engine.tool("im4p", listOf("image", "im4p", im4p.absolutePath, decoded.absolutePath), 300)
        if (dec.status != Status.VERIFIED || !decoded.isFile) return Status.FAILED to "Decode kernelcache gagal: ${dec.summary}"
        val ksha = sha256(decoded)
        if (ksha != kit.kernelcacheSha) return Status.FAILED to "Kernelcache ${ksha.take(12)} bukan yang dipakai kit (${kit.kernelcacheSha.take(12)})."
        val out = File(work, "kc-${system.id}").apply { deleteRecursively(); mkdirs() }
        val d = kit.dir
        val args = listOf(
            "prelink", "build", "--kernel", File(d, "xnu.macho").path, "--kernelcache", decoded.path,
            "--profile", File(d, "profile.toml").path, "--reviewed", File(d, "reviewed.json").path,
            "--more-reviewed", File(d, "lead.json").path, "--more-reviewed", File(d, "user.json").path,
            "--pairs", File(d, "pairs.json").path, "--stubs", File(d, "stubs.json").path,
            "--xnuprelink", File(d, "match").path, "--out", out.path, "--no-git",
            "--oneios-commit", kit.json.optString("oneios"), "--xnuprelink-commit", kit.json.optString("xnuprelink"), "--remove-work",
        )
        val r = engine.tool("prelink", args, 0)
        decoded.delete()
        val kc = File(out, "kernel.kc")
        if (r.status != Status.VERIFIED || !kc.isFile) return Status.FAILED to "Prelink gagal: ${r.summary}"
        val kcsha = sha256(kc)
        // systems/<id>/kernel/: the image build takes it from there into the image set (ImageBuilder)
        val image = File(systemDir, "kernel").apply { mkdirs() }
        out.listFiles()?.filter { it.isFile && it.name.startsWith("kernel.kc") }?.forEach { f ->
            val t = File(image, f.name); t.delete(); f.renameTo(t)
        }
        out.deleteRecursively()
        return if (kcsha == kit.collectionSha) Status.VERIFIED to "kernel.kc ${kcsha.take(12)} sama persis dengan hasil CI; audit lulus."
        else Status.PARTIAL to "kernel.kc dibuat (${kcsha.take(12)}) tetapi berbeda dari hasil CI (${kit.collectionSha.take(12)})."
    }
}
