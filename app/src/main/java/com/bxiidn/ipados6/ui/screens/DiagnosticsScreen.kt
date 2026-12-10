package com.bxiidn.ipados6.ui.screens

import android.Manifest
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bxiidn.ipados6.AppGraph
import com.bxiidn.ipados6.core.Status
import com.bxiidn.ipados6.core.diag.DiagReport
import com.bxiidn.ipados6.core.diag.KeyTest
import com.bxiidn.ipados6.ui.ActionButton
import com.bxiidn.ipados6.ui.ButtonKind
import com.bxiidn.ipados6.ui.CheckRow
import com.bxiidn.ipados6.ui.Glyphs
import com.bxiidn.ipados6.ui.Hairline
import com.bxiidn.ipados6.ui.PageHeader
import com.bxiidn.ipados6.ui.Panel
import com.bxiidn.ipados6.ui.SectionLabel
import com.bxiidn.ipados6.ui.StatusChip
import com.bxiidn.ipados6.ui.theme.LocalPalette
import com.bxiidn.ipados6.ui.theme.Type
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiagnosticsScreen(graph: AppGraph) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    val report by graph.diag.collectAsStateWithLifecycle()
    val busy by graph.diagBusy.collectAsStateWithLifecycle()
    var keyArmed by remember { mutableStateOf(KeyTest.armed) }
    var presses by remember { mutableIntStateOf(0) }

    LaunchedEffect(keyArmed) {
        while (keyArmed) {
            presses = KeyTest.up + KeyTest.down
            delay(200)
        }
    }

    val stamp = remember(report) { SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(report?.takenAt ?: 0)) }
    val saveJson = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val r = report ?: return@rememberLauncherForActivityResult
        if (uri != null) runCatching {
            ctx.contentResolver.openOutputStream(uri)!!.use { it.write(r.toJson().toString(2).toByteArray()) }
        }.onSuccess { toast(ctx, "JSON disimpan.") }.onFailure { toast(ctx, "Gagal menyimpan: ${it.message}") }
    }
    val saveTxt = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val r = report ?: return@rememberLauncherForActivityResult
        if (uri != null) runCatching {
            ctx.contentResolver.openOutputStream(uri)!!.use { it.write(r.toText().toByteArray()) }
        }.onSuccess { toast(ctx, "TXT disimpan.") }.onFailure { toast(ctx, "Gagal menyimpan: ${it.message}") }
    }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        toast(ctx, if (granted) "Mikrofon diizinkan. Jalankan diagnostik lagi." else "Mikrofon tidak diizinkan; uji mikrofon tetap UNTESTED.")
    }

    PageHeader("Diagnostics", "Semua uji berjalan di tablet tanpa ADB atau komputer. Tidak ada yang dikirim ke mana pun.") {
        ActionButton(if (busy) "Menguji…" else "Run All Diagnostics", { graph.runDiagnostics() }, Glyphs.Play, ButtonKind.Primary, enabled = !busy)
    }

    Panel(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
        SectionLabel("Uji interaktif dan ekspor")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionButton(
                if (keyArmed) "Tombol volume: $presses ditekan · selesai" else "Uji tombol volume",
                {
                    if (keyArmed) { KeyTest.armed = false; keyArmed = false } else { KeyTest.arm(); keyArmed = true }
                },
                Glyphs.Check,
            )
            ActionButton("Izinkan mikrofon", { micPermission.launch(Manifest.permission.RECORD_AUDIO) }, Glyphs.Check)
            ActionButton("Export JSON", { saveJson.launch("ipados6-diagnostics-$stamp.json") }, Glyphs.Export, enabled = report != null)
            ActionButton("Export TXT", { saveTxt.launch("ipados6-diagnostics-$stamp.txt") }, Glyphs.Export, enabled = report != null)
            ActionButton("Bagikan", { report?.let { share(ctx, it, stamp) } }, Glyphs.Export, enabled = report != null)
        }
        Text("Status: VERIFIED diukur berfungsi · PARTIAL berfungsi dengan batasan · UNTESTED belum diukur · FAILED diukur dan gagal.",
            style = Type.small, color = p.textMuted, modifier = Modifier.padding(top = 10.dp))
    }

    val r = report
    if (r == null) {
        Text(if (busy) "Menjalankan uji…" else "Tekan Run All Diagnostics.", style = Type.body, color = p.textMuted)
        return
    }

    Panel(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Kesiapan runtime", style = Type.heading, color = p.text, modifier = Modifier.weight(1f))
            StatusChip(Status.worst(r.gate.map { it.status }))
        }
        r.gate.forEach { CheckRow(it.title, it.status, it.detail) }
    }

    Panel(Modifier.fillMaxWidth()) {
        Text("Hasil ${dateText(r.takenAt)}", style = Type.heading, color = p.text)
        val counts = r.items.groupingBy { it.host }.eachCount()
        Text(Status.entries.joinToString("  ·  ") { "${it.name} ${counts[it] ?: 0}" } + "  (kolom host)", style = Type.small, color = p.textMuted)
        r.items.groupBy { it.group }.forEach { (g, items) ->
            Hairline(Modifier.padding(vertical = 10.dp))
            SectionLabel(g)
            items.forEach { item ->
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.Top) {
                    StatusChip(item.host, Modifier.width(98.dp))
                    Text(item.name, style = Type.body, color = p.text, modifier = Modifier.width(220.dp).padding(start = 12.dp))
                    Text(item.detail, style = Type.small, color = p.textMuted, modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
                    StatusChip(item.bridge, label = "iPadOS ${item.bridge.name}")
                }
            }
        }
    }
}

private fun share(ctx: android.content.Context, r: DiagReport, stamp: String) {
    val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
    val json = File(dir, "ipados6-diagnostics-$stamp.json").apply { writeText(r.toJson().toString(2)) }
    val txt = File(dir, "ipados6-diagnostics-$stamp.txt").apply { writeText(r.toText()) }
    val auth = "${ctx.packageName}.files"
    val uris = arrayListOf(FileProvider.getUriForFile(ctx, auth, json), FileProvider.getUriForFile(ctx, auth, txt))
    val send = Intent(Intent.ACTION_SEND_MULTIPLE)
        .setType("text/plain")
        .putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(send, "Bagikan laporan diagnostik"))
}
