package com.bxiidn.ipados6.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bxiidn.ipados6.AppGraph
import com.bxiidn.ipados6.core.Status
import com.bxiidn.ipados6.core.catalog.Firmware
import com.bxiidn.ipados6.core.catalog.VersionProfile
import com.bxiidn.ipados6.ui.ActionButton
import com.bxiidn.ipados6.ui.ButtonKind
import com.bxiidn.ipados6.ui.CheckRow
import com.bxiidn.ipados6.ui.EmptyState
import com.bxiidn.ipados6.ui.Glyphs
import com.bxiidn.ipados6.ui.Hairline
import com.bxiidn.ipados6.ui.KeyValue
import com.bxiidn.ipados6.ui.PageHeader
import com.bxiidn.ipados6.ui.Panel
import com.bxiidn.ipados6.ui.Screen
import com.bxiidn.ipados6.ui.SectionLabel
import com.bxiidn.ipados6.ui.Segmented
import com.bxiidn.ipados6.ui.StatusChip
import com.bxiidn.ipados6.ui.bytes
import com.bxiidn.ipados6.ui.theme.LocalPalette
import com.bxiidn.ipados6.ui.theme.Type
import kotlinx.coroutines.launch

@Composable
fun CatalogScreen(graph: AppGraph, wide: Boolean, go: (Screen) -> Unit) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by graph.catalog.state.collectAsStateWithLifecycle()
    val majors = state.byMajor.keys.toList()
    var selected by remember { mutableStateOf<Int?>(null) }
    val major = selected?.takeIf { it in majors } ?: majors.firstOrNull()

    LaunchedEffect(Unit) {
        if (state.byMajor.isEmpty() || System.currentTimeMillis() - state.fetchedAt > 6 * 3600_000L) graph.catalog.refresh()
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            graph.jobs.enqueueInstallLocal(uri.toString(), null, uri.lastPathSegment ?: "IPSW")
            toast(ctx, "IPSW diperiksa dan dipasang dari penyimpanan. Lihat Download Manager.")
            go(Screen.DOWNLOADS)
        }
    }

    PageHeader(
        "iPadOS Catalog",
        if (state.fetchedAt > 0) "Daftar dari ipsw.me, diperbarui ${dateText(state.fetchedAt)}. File diunduh langsung dari server Apple."
        else "Mengambil daftar firmware iPad…",
    ) {
        ActionButton("Impor IPSW", { picker.launch(arrayOf("*/*")) }, Glyphs.Import)
        ActionButton(if (state.loading) "Memuat…" else "Muat ulang", { scope.launch { graph.catalog.refresh() } }, Glyphs.Refresh, enabled = !state.loading)
    }

    state.error?.let {
        Text(it, style = Type.body, color = p.failed, modifier = Modifier.padding(bottom = 12.dp))
    }
    if (state.failedModels.isNotEmpty() && state.byMajor.isNotEmpty()) {
        Text("Tidak terambil: ${state.failedModels.joinToString()}", style = Type.small, color = p.textMuted, modifier = Modifier.padding(bottom = 12.dp))
    }
    if (major == null) {
        if (!state.loading) EmptyState("Katalog kosong", "Sambungkan ke internet lalu tekan Muat ulang.")
        return
    }

    Segmented(majors.map { it to "iPadOS $it" }, major, { selected = it }, Modifier.padding(bottom = 18.dp))

    val profile = remember(major) { graph.catalog.profile(major) }
    val list = state.byMajor[major].orEmpty()

    Columns(
        wide,
        left = { ProfilePanel(profile) },
        right = {
            Panel(Modifier.fillMaxWidth()) {
                SectionLabel("Build tersedia")
                val builds = list.groupBy { it.build }.values
                    .sortedByDescending { com.bxiidn.ipados6.core.catalog.CatalogFilter.versionKey(it.first().version) }
                if (builds.isEmpty()) Text("Tidak ada build.", style = Type.body, color = p.textMuted)
                builds.forEachIndexed { i, variants ->
                    if (i > 0) Hairline(Modifier.padding(vertical = 10.dp))
                    BuildRow(graph, profile, variants) { go(Screen.DOWNLOADS) }
                }
            }
        },
    )
}

@Composable
private fun ProfilePanel(profile: VersionProfile) {
    val p = LocalPalette.current
    Panel(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(profile.title, style = Type.title, color = p.text, modifier = Modifier.weight(1f))
            StatusChip(profile.status)
        }
        Text(profile.notes, style = Type.body, color = p.textMuted, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp))
        SectionLabel("Profil per lapisan")
        CheckRow("Kernel · ${profile.kernel.name}", profile.kernel.status, profile.kernel.detail)
        CheckRow("Runtime · ${profile.runtime.name}", profile.runtime.status, profile.runtime.detail)
        CheckRow("GPU · ${profile.gpu.name}", profile.gpu.status, profile.gpu.detail)
        Spacer(Modifier.height(8.dp))
        SectionLabel("Kebutuhan")
        KeyValue("Akselerasi GPU", if (profile.gpu.status == Status.VERIFIED) "Ya" else "Belum tersedia")
        KeyValue("RAM minimum guest", "${profile.minRamMb} MB")
        KeyValue("Penyimpanan instalasi", "± ${profile.installGb} GB + disk data ${profile.dataDiskGb} GB (sparse)")
        KeyValue("Model iPad yang dipilih", profile.preferredModels.joinToString().ifEmpty { "model terbaru di katalog" })
        KeyValue("Image OS", if (profile.encryptedOs) "Terenkripsi AEA" else "Tidak terenkripsi")
        if (profile.blockers.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            SectionLabel("Penghalang")
            profile.blockers.forEach { Text("· $it", style = Type.small, color = p.textMuted, modifier = Modifier.padding(bottom = 4.dp)) }
        }
    }
}

@Composable
private fun BuildRow(graph: AppGraph, profile: VersionProfile, variants: List<Firmware>, onQueued: () -> Unit) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    val ordered = variants.sortedBy { v -> profile.preferredModels.indexOf(v.identifier).let { if (it < 0) 99 else it } }
    var pick by remember(variants) { mutableStateOf(ordered.first()) }
    var menu by remember { mutableStateOf(false) }
    val installedIds = graph.systems.systems.value.map { it.id }.toSet()
    val sysId = graph.jobs.systemId(pick.version, pick.build)

    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("iPadOS ${pick.version}", style = Type.heading, color = p.text)
                    Spacer(Modifier.width(8.dp))
                    Text(pick.build, style = Type.code, color = p.textMuted)
                    Spacer(Modifier.width(8.dp))
                    if (pick.signed) StatusChip(Status.VERIFIED, label = "SIGNED")
                    if (sysId in installedIds) {
                        Spacer(Modifier.width(6.dp))
                        StatusChip(Status.VERIFIED, label = "TERPASANG")
                    }
                }
                Text(
                    "${bytes(pick.bytes)} · ${pick.releaseDate?.take(10) ?: "tanggal tidak diketahui"} · ${if (pick.sha256 != null) "SHA-256" else if (pick.sha1 != null) "SHA-1" else "tanpa hash"}",
                    style = Type.small, color = p.textMuted,
                )
            }
        }
        Box(Modifier.padding(top = 8.dp)) {
            Row(
                Modifier.clickable(enabled = variants.size > 1) { menu = true }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Firmware: ${pick.modelName} (${pick.identifier})", style = Type.small, color = p.text)
                if (variants.size > 1) Text("  · ganti (${variants.size})", style = Type.small, color = p.accent)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                ordered.forEach { v ->
                    DropdownMenuItem(text = { Text("${v.modelName} (${v.identifier})") }, onClick = { pick = v; menu = false })
                }
            }
        }
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionButton("Instal langsung", {
                graph.jobs.enqueueInstallRemote(pick)
                toast(ctx, "Hanya komponen yang diperlukan diambil dari server Apple.")
                onQueued()
            }, Glyphs.Installed, ButtonKind.Primary)
            ActionButton("Unduh IPSW", {
                graph.jobs.enqueueDownload(pick)
                onQueued()
            }, Glyphs.Download)
        }
    }
}
