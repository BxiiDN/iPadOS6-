package com.bxiidn.ipados6.ui.screens

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bxiidn.ipados6.AppGraph
import com.bxiidn.ipados6.core.Status
import com.bxiidn.ipados6.core.engine.CrashRecord
import com.bxiidn.ipados6.core.engine.CrashStore
import com.bxiidn.ipados6.ui.ActionButton
import com.bxiidn.ipados6.ui.ButtonKind
import com.bxiidn.ipados6.ui.CheckRow
import com.bxiidn.ipados6.ui.Glyphs
import com.bxiidn.ipados6.ui.Hairline
import com.bxiidn.ipados6.ui.KeyValue
import com.bxiidn.ipados6.ui.PageHeader
import com.bxiidn.ipados6.ui.Panel
import com.bxiidn.ipados6.ui.SectionLabel
import com.bxiidn.ipados6.ui.Segmented
import com.bxiidn.ipados6.ui.StatusChip
import com.bxiidn.ipados6.ui.ToggleRow
import com.bxiidn.ipados6.ui.bytes
import com.bxiidn.ipados6.ui.theme.LocalPalette
import com.bxiidn.ipados6.ui.theme.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val RUN_TITLES = linkedMapOf(
    "selftest" to "Uji mandiri host (xnuhost --selftest)",
    "boot-test" to "Boot test kernel XNU hosted",
    "gpu" to "Cek GPU (gpuctl: KGSL SVM / drm2kgsl)",
    "host-info" to "Info host (tabel perangkat engine)",
    "tool" to "oneios-tool di tablet",
    "aea" to "Dekripsi AEA terakhir",
    "prelink" to "Prelink kernel.kc terakhir",
    "image-fetch" to "Pemeriksaan komponen firmware (image fetch)",
    "image-build" to "Pembuatan image set (image build)",
    "session" to "Sesi iPadOS terakhir",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EngineScreen(graph: AppGraph, wide: Boolean) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val engine = graph.engine
    val running by engine.running.collectAsStateWithLifecycle()
    val results by engine.results.collectAsStateWithLifecycle()
    val lines by engine.live.state.collectAsStateWithLifecycle()
    val crashes by graph.crashes.records.collectAsStateWithLifecycle()
    val settings by graph.settings.state.collectAsStateWithLifecycle()
    var verify by remember { mutableStateOf<Boolean?>(null) }
    var viewing by remember { mutableStateOf<CrashRecord?>(null) }
    val info = engine.info
    val idle = running == null && info.bundled

    PageHeader("Engine & Boot Log", "XNU hosted (OneiOS xnuhost) berjalan sebagai proses aplikasi di kernel Android, tanpa root. Semua uji di sini berjalan di tablet ini.") {
        if (running != null) ActionButton("Hentikan", { engine.stop() }, Glyphs.Stop, ButtonKind.Danger)
    }

    Columns(
        wide,
        left = {
            Panel(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Engine", style = Type.heading, color = p.text, modifier = Modifier.weight(1f))
                    StatusChip(if (info.bundled) Status.VERIFIED else Status.FAILED, label = if (info.bundled) "DIBUNDEL" else "TIDAK ADA")
                }
                Spacer(Modifier.height(6.dp))
                KeyValue("Sumber", "OneiOS ${info.oneios?.take(12) ?: "?"} (MIT)", mono = true)
                KeyValue("Renderer 3D", if (info.drm2kgsl) "drm2kgsl (virglrenderer ${info.virgl?.take(10)})" else "tidak ada (2D saja)")
                KeyValue("Ukuran", bytes(info.xnuhostBytes))
                KeyValue("Dibangun", "${info.builtAt ?: "?"} · ${info.ndk ?: ""}")
                KeyValue("SHA-256", when (verify) { null -> "belum dicek"; true -> "cocok dengan catatan CI"; false -> "TIDAK cocok: pasang ulang APK" })
                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionButton("Uji mandiri", { graph.engineRun { selfTest() } }, Glyphs.Check, ButtonKind.Primary, enabled = idle)
                    ActionButton("Boot test kernel", { graph.engineRun { bootTest() } }, Glyphs.Play, enabled = idle)
                    ActionButton("Cek GPU", { graph.engineRun { gpuCheck() } }, Glyphs.Gpu, enabled = idle)
                    ActionButton("Info host", { graph.engineRun { hostInfo() } }, Glyphs.Chip, enabled = idle)
                    ActionButton("Cek oneios-tool", { graph.engineRun { toolCheck() } }, Glyphs.Console, enabled = idle && engine.oneiosTool.exists())
                    ActionButton("Verifikasi file", { scope.launch { verify = withContext(Dispatchers.IO) { engine.verifyEngine() } } }, Glyphs.Check, enabled = info.bundled)
                }
            }
        },
        right = {
            Panel(Modifier.fillMaxWidth()) {
                SectionLabel("Hasil terakhir di tablet ini")
                RUN_TITLES.forEach { (kind, title) ->
                    val r = results[kind]
                    CheckRow(
                        title,
                        if (running == kind) Status.UNTESTED else r?.status ?: Status.UNTESTED,
                        when {
                            running == kind -> "sedang berjalan…"
                            r == null -> "belum dijalankan"
                            else -> {
                                // image build decrypts the AEA images itself: a standalone decryption older than the
                                // last image build says nothing about them any more
                                val later = results["image-build"]?.takeIf { kind == "aea" && it.startedAt > r.startedAt }
                                (if (later != null) "Hasil lama, sebelum image build ${dateText(later.startedAt)} (yang mendekripsi sendiri). " else "") +
                                    "${r.summary} · ${r.millis / 1000.0} s · ${dateText(r.startedAt)}"
                            }
                        },
                    )
                }
            }
        },
    )

    Spacer(Modifier.height(16.dp))
    Panel(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Log langsung", style = Type.heading, color = p.text, modifier = Modifier.weight(1f))
            Text(running?.let { "berjalan: $it" } ?: "${lines.size} baris", style = Type.small, color = p.textMuted)
            Spacer(Modifier.width(10.dp))
            ActionButton("Bagikan log", {
                val last = results.values.maxByOrNull { it.startedAt }?.logFile
                if (last != null && last.exists()) shareFile(ctx, last, "Log engine") else toast(ctx, "Belum ada log.")
            }, Glyphs.Export)
        }
        Spacer(Modifier.height(10.dp))
        Console(lines)
    }

    Spacer(Modifier.height(16.dp))
    Columns(
        wide,
        left = {
            Panel(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Kernel panic dan crash", style = Type.heading, color = p.text, modifier = Modifier.weight(1f))
                    if (crashes.isNotEmpty()) ActionButton("Hapus semua", { graph.crashes.clear() }, Glyphs.Trash, ButtonKind.Danger)
                }
                Text("Setiap panic XNU, fatal signal xnuhost, atau keluar tidak normal disimpan dengan baris log sebelumnya.",
                    style = Type.small, color = p.textMuted, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
                if (crashes.isEmpty()) Text("Tidak ada catatan.", style = Type.body, color = p.textMuted)
                crashes.take(20).forEachIndexed { i, c ->
                    if (i > 0) Hairline(Modifier.padding(vertical = 6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(c.title, style = Type.body, color = if (c.kind == "panic") p.failed else p.text, maxLines = 2)
                            Text("${c.kind} · ${dateText(c.time)}", style = Type.small, color = p.textMuted)
                        }
                        ActionButton("Lihat", { viewing = c })
                        Spacer(Modifier.width(6.dp))
                        ActionButton("Bagikan", { shareFile(ctx, c.file, "Catatan crash") })
                    }
                }
            }
        },
        right = {
            Panel(Modifier.fillMaxWidth()) {
                SectionLabel("Pemulihan crash otomatis")
                ToggleRow("Start ulang sesi setelah crash", "Setelah panic atau fault engine, sesi iPadOS dijalankan lagi dengan jeda yang makin panjang. Catatan crash tetap disimpan.", settings.autoRestart) { v ->
                    graph.settings.update { it.copy(autoRestart = v) }
                }
                Text("Batas start ulang", style = Type.body, color = p.text, modifier = Modifier.padding(top = 6.dp, bottom = 6.dp))
                Segmented(listOf(1, 2, 3, 5).map { it to "$it×" }, settings.maxRestarts, { v -> graph.settings.update { it.copy(maxRestarts = v) } })
                Text("xnuhost sendiri juga memulai ulang guest di tempat hingga 8 kali sebelum keluar dengan kode 3.",
                    style = Type.small, color = p.textMuted, modifier = Modifier.padding(top = 10.dp))
            }
        },
    )

    viewing?.let { c ->
        val text = remember(c) { runCatching { c.file.readText() }.getOrDefault("") }
        AlertDialog(
            onDismissRequest = { viewing = null },
            confirmButton = { TextButton({ viewing = null }) { Text("Tutup") } },
            dismissButton = { TextButton({ graph.crashes.delete(c); viewing = null }) { Text("Hapus", color = p.failed) } },
            title = { Text(c.title, maxLines = 2) },
            text = {
                Box(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState())) {
                    Text(text, style = Type.code, color = p.text)
                }
            },
        )
    }
}

@Composable
private fun Console(lines: List<String>) {
    val p = LocalPalette.current
    val state = rememberLazyListState()
    LaunchedEffect(lines.size) { if (lines.isNotEmpty()) state.scrollToItem(lines.size - 1) }
    val shape = RoundedCornerShape(10.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .height(440.dp)
            .background(if (p.dark) p.canvas else p.panelRaised, shape)
            .border(1.dp, p.line, shape)
            .padding(10.dp)
    ) {
        if (lines.isEmpty()) {
            Text("Belum ada output. Jalankan uji di atas atau Start iPadOS.", style = Type.code, color = p.textFaint)
        }
        LazyColumn(state = state) {
            itemsIndexed(lines) { _, line ->
                val color = when {
                    CrashStore.PANIC.containsMatchIn(line) || line.startsWith("xnuhost !!") || line.contains("FAIL") -> p.failed
                    line.contains("passed") || line.trim() == "ok" || line.contains("PASS") -> p.accent
                    line.startsWith("$") || line.startsWith("iPadOS6") -> p.textMuted
                    else -> p.text
                }
                Text(line, style = Type.code, color = color, softWrap = true)
            }
        }
    }
}

private fun shareFile(ctx: Context, file: File, title: String) {
    val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
    val copy = File(dir, file.name.let { if (it.endsWith(".log") || it.endsWith(".txt")) it else "$it.txt" })
    file.copyTo(copy, overwrite = true)
    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", copy)
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(send, title))
}
