package com.bxiidn.ipados6.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.bxiidn.ipados6.BuildConfig
import com.bxiidn.ipados6.R
import com.bxiidn.ipados6.ui.ActionButton
import com.bxiidn.ipados6.ui.Glyphs
import com.bxiidn.ipados6.ui.Hairline
import com.bxiidn.ipados6.ui.KeyValue
import com.bxiidn.ipados6.ui.Panel
import com.bxiidn.ipados6.ui.SectionLabel
import com.bxiidn.ipados6.ui.theme.LocalPalette
import com.bxiidn.ipados6.ui.theme.Type

private data class Credit(val name: String, val license: String, val use: String, val url: String)

private val credits = listOf(
    Credit("ASoftware iOS for Android", "MIT", "Referensi arsitektur: setup dari server Apple, pemilihan anggota IPSW, temuan KGSL 5.10", "https://github.com/alpersamur3/asoft-ios-android"),
    Credit("OneiOS", "MIT (tiga file loader BSD-2-Clause-Patent)", "Dibundel: engine xnuhost, gpuctl, test kernel; emulasi non-PAC dan renderer KGSL", "https://github.com/akshaynexus/OneiOS"),
    Credit("virglrenderer (Droid-VM, drm2kgsl)", "MIT", "Dibundel di xnuhost: renderer 3D KGSL", "https://github.com/Droid-VM/virglrenderer"),
    Credit("asoft-hosted", "MIT / APSL-2.0", "Referensi engine C dan perbaikan KGSL kernel lama", "https://github.com/alpersamur3/asoft-hosted"),
    Credit("UniXNU", "BSD-2-Clause-Patent", "Profil OS iPadOS 27.0.1 dan seri patch XNU", "https://github.com/UniXNU/UniXNU"),
    Credit("Droid-VM UniXNU", "BSD-2-Clause-Patent", "Board iPadOS 27 di Snapdragon (referensi profil)", "https://github.com/Droid-VM/UniXNU-droidvm"),
    Credit("Mesa (Turnip)", "MIT", "Driver Vulkan Adreno (rencana)", "https://gitlab.freedesktop.org/mesa/mesa"),
    Credit("Khronos Vulkan-Headers", "Apache-2.0 / MIT", "Header untuk probe Vulkan (dari NDK)", "https://github.com/KhronosGroup/Vulkan-Headers"),
    Credit("ipsw.me API", "Layanan publik", "Indeks firmware; file diunduh dari server Apple", "https://ipsw.me"),
)

@Composable
fun AboutScreen() {
    val p = LocalPalette.current
    val uri = LocalUriHandler.current
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 24.dp)) {
        Image(painterResource(R.drawable.logo_mark), null, Modifier.size(72.dp))
        Spacer(Modifier.width(20.dp))
        Column {
            Text("iPadOS6", style = Type.display, color = p.text)
            Text("Versi ${BuildConfig.VERSION_NAME} · alpha eksperimental", style = Type.body, color = p.textMuted)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Panel(Modifier.fillMaxWidth()) {
            SectionLabel("Tentang")
            Text(
                "Pengelola untuk menjalankan iPadOS asli di Xiaomi Pad 6 lewat XNU hosted di atas kernel Linux Android. " +
                    "Build ini membawa engine xnuhost (OneiOS) yang bisa diuji langsung di tablet, serta memasang dan memverifikasi firmware asli dari server Apple. " +
                    "Kernel collection hosted untuk iPad belum ada, jadi iPadOS belum bisa di-boot; tombol Start menampilkan alasannya apa adanya.",
                style = Type.body, color = p.text,
            )
            Hairline(Modifier.padding(vertical = 14.dp))
            KeyValue("Lisensi", "MIT, sumber terbuka")
            KeyValue("Biaya", "Gratis selamanya. Tanpa iklan, langganan, fitur premium, atau pembelian.")
            KeyValue("Akun", "Tidak perlu login atau registrasi.")
            KeyValue("Data", "Tanpa telemetry dan tanpa pengumpulan data pribadi.")
            KeyValue("File Apple", "Tidak ada di APK atau repositori. Firmware diambil dari server Apple di tablet Anda.")
            KeyValue("Sertifikat APK", signingCert(LocalContext.current))
            KeyValue("Afiliasi", "Tidak berafiliasi dengan Apple atau Xiaomi. iPadOS adalah merek Apple Inc.")
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton("Repositori", { uri.openUri("https://github.com/BxiiDN/iPadOS6-") }, Glyphs.ChevronRight)
                ActionButton("Rilis", { uri.openUri("https://github.com/BxiiDN/iPadOS6-/releases") }, Glyphs.Download)
            }
        }
        Panel(Modifier.fillMaxWidth()) {
            SectionLabel("Proyek sumber terbuka")
            credits.forEachIndexed { i, c ->
                if (i > 0) Hairline(Modifier.padding(vertical = 8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${c.name} · ${c.license}", style = Type.body, color = p.text)
                        Text(c.use, style = Type.small, color = p.textMuted)
                    }
                    ActionButton("Buka", { uri.openUri(c.url) })
                }
            }
        }
    }
}

/** SHA-256 of the certificate this APK is signed with: an update installs over the app only with the same one. */
private fun signingCert(ctx: android.content.Context): String = runCatching {
    val info = ctx.packageManager.getPackageInfo(ctx.packageName, android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES)
    val cert = info.signingInfo!!.apkContentsSigners.first().toByteArray()
    val sha = java.security.MessageDigest.getInstance("SHA-256").digest(cert).joinToString("") { "%02x".format(it) }
    val subject = (java.security.cert.CertificateFactory.getInstance("X.509")
        .generateCertificate(cert.inputStream()) as java.security.cert.X509Certificate).subjectX500Principal.name
    "SHA-256 ${sha.take(16)}…${sha.takeLast(8)} ($subject)"
}.getOrDefault("tidak terbaca")
