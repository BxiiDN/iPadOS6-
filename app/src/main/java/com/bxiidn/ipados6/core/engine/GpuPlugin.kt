package com.bxiidn.ipados6.core.engine

import com.bxiidn.ipados6.core.Status
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * The guest's GPU plug-in (OneiOS's NativeAdrenoMetal: Turnip for the Adreno 650 under metal2vulkan-rt, the Metal
 * driver iPadOS's CoreAnimation and apps draw with), built for iPad17,3 24A446 on GitHub's xcode-27 runner
 * (.github/workflows/ipad-metal.yml) and attached to the release [TAG] with its corresponding source. The tablet takes
 * its boot addon (NativeAdrenoMetal.gpuaddon: the bundle and its CDHashes) as the image set's kernel.kc.gpuaddon,
 * which the kernel writes into the Data store at boot (OneiOS docs/booter.md). The SHA-256 is checked against the
 * release's metal.sha256; HTTPS as everywhere in the app.
 */
class GpuPlugin(private val work: File) {
    companion object {
        const val TAG = "v0.5.0-native"
        const val ASSET = "ipados6-metal-iPad17-3-24A446.zip"
        private const val BASE = "https://github.com/BxiiDN/iPadOS6-/releases/download/$TAG"
    }

    fun installed(imageSet: File) = File(imageSet, "kernel.kc.gpuaddon").isFile

    private fun get(url: String, out: File) {
        val c = URL(url).openConnection() as HttpURLConnection
        c.instanceFollowRedirects = true
        c.connectTimeout = 20_000
        c.readTimeout = 60_000
        c.setRequestProperty("User-Agent", com.bxiidn.ipados6.core.catalog.CatalogRepository.USER_AGENT)
        if (c.responseCode != 200) throw java.io.IOException("$url: HTTP ${c.responseCode}")
        c.inputStream.use { ins -> out.outputStream().use { ins.copyTo(it, 1 shl 20) } }
    }

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { ins -> val b = ByteArray(1 shl 20); while (true) { val n = ins.read(b); if (n < 0) break; md.update(b, 0, n) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /** Downloads, checks and places the addon into [imageSet]. */
    fun install(imageSet: File, log: (String) -> Unit): Pair<Status, String> = runCatching {
        if (!File(imageSet, "manifest.json").isFile) return Status.FAILED to "Buat image set dulu."
        val dir = File(work, "gpu").apply { mkdirs() }
        val zip = File(dir, ASSET)
        val sums = File(dir, "metal.sha256")
        log("Mengunduh plug-in GPU iPad17,3 dari rilis $TAG")
        get("$BASE/metal.sha256", sums)
        val want = sums.readLines().firstOrNull { it.trim().endsWith(ASSET) }?.substringBefore(' ')?.trim()
            ?: return Status.FAILED to "metal.sha256 rilis tidak menyebut $ASSET."
        if (!zip.isFile || sha256(zip) != want) get("$BASE/$ASSET", zip)
        val got = sha256(zip)
        if (got != want) { zip.delete(); return Status.FAILED to "SHA-256 plug-in GPU tidak cocok ($got)." }
        val addon = File(imageSet, "kernel.kc.gpuaddon.new")
        var found = false
        ZipInputStream(zip.inputStream()).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                if (e.name.trimStart('.', '/') == "NativeAdrenoMetal.gpuaddon") {
                    addon.outputStream().use { z.copyTo(it) }
                    found = true
                }
            }
        }
        if (!found) { addon.delete(); return Status.FAILED to "Paket plug-in tidak berisi NativeAdrenoMetal.gpuaddon." }
        val dst = File(imageSet, "kernel.kc.gpuaddon")
        dst.delete()
        if (!addon.renameTo(dst)) return Status.FAILED to "Tidak bisa menaruh kernel.kc.gpuaddon."
        Status.VERIFIED to "Plug-in GPU (Metal → Vulkan → Turnip a650) terpasang di image set (SHA-256 paket ${got.take(16)}…)."
    }.getOrElse { Status.FAILED to "Plug-in GPU: ${it.message}" }
}
