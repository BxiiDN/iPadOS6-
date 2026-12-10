package com.bxiidn.ipados6.ui.screens

import android.os.StatFs
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bxiidn.ipados6.AppGraph
import com.bxiidn.ipados6.ui.ActionButton
import com.bxiidn.ipados6.ui.Bar
import com.bxiidn.ipados6.ui.ButtonKind
import com.bxiidn.ipados6.ui.Glyphs
import com.bxiidn.ipados6.ui.Hairline
import com.bxiidn.ipados6.ui.KeyValue
import com.bxiidn.ipados6.ui.Metric
import com.bxiidn.ipados6.ui.PageHeader
import com.bxiidn.ipados6.ui.Panel
import com.bxiidn.ipados6.ui.SectionLabel
import com.bxiidn.ipados6.ui.bytes
import com.bxiidn.ipados6.ui.theme.LocalPalette
import com.bxiidn.ipados6.ui.theme.Type
import java.io.File

@Composable
fun StorageScreen(graph: AppGraph) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    val systems by graph.systems.systems.collectAsStateWithLifecycle()
    val jobs by graph.jobs.jobs.collectAsStateWithLifecycle()
    var tick by remember { mutableIntStateOf(0) }

    val st = remember(tick) { runCatching { StatFs(graph.paths.root.absolutePath) }.getOrNull() }
    val total = st?.totalBytes ?: 0L
    val free = st?.availableBytes ?: 0L
    val downloads = remember(tick, jobs) { graph.paths.downloads.listFiles().orEmpty().filter { it.isFile }.sortedByDescending { it.length() } }
    val shader = remember(tick) { graph.paths.shaderCache.walkTopDown().filter { it.isFile }.sumOf { it.length() } }
    val usage = remember(tick, systems) { systems.associate { it.id to graph.systems.usage(it.id) } }
    val busyFiles = jobs.filter { !it.state.finished }.flatMap { listOf(it.target, it.target + ".part") }.toSet()

    PageHeader("Storage Manager", "Semua data ada di penyimpanan internal milik aplikasi dan terhapus bersama aplikasi.") {
        ActionButton("Hitung ulang", { tick++ }, Glyphs.Refresh)
    }

    Panel(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Metric("Kosong", bytes(free).substringBefore(' '), bytes(free).substringAfter(' '), Modifier.weight(1f))
            val mine = usage.values.sumOf { it.firmwareBytes + maxOf(0, it.diskAllocated) + it.snapshotsAllocated } + downloads.sumOf { it.length() }
            Metric("Dipakai iPadOS6", bytes(mine).substringBefore(' '), bytes(mine).substringAfter(' '), Modifier.weight(1f))
            Metric("Total", bytes(total).substringBefore(' '), bytes(total).substringAfter(' '), Modifier.weight(1f))
        }
        Bar(if (total > 0) 1f - free.toFloat() / total else 0f, Modifier.padding(top = 14.dp))
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Panel(Modifier.fillMaxWidth()) {
            SectionLabel("Sistem terpasang")
            if (systems.isEmpty()) Text("Tidak ada.", style = Type.body, color = p.textMuted)
            systems.forEach { s ->
                val u = usage[s.id] ?: return@forEach
                Text(s.title, style = Type.heading, color = p.text, modifier = Modifier.padding(top = 6.dp))
                KeyValue("Firmware", bytes(u.firmwareBytes))
                KeyValue("Disk data (sparse)", "${bytes(u.diskAllocated)} nyata · ${bytes(u.diskLogical)} kapasitas")
                KeyValue("Snapshot", "${u.snapshots.size} · ${bytes(u.snapshotsAllocated)}")
                Hairline(Modifier.padding(vertical = 8.dp))
            }
        }
        Panel(Modifier.fillMaxWidth()) {
            SectionLabel("File unduhan")
            if (downloads.isEmpty()) Text("Tidak ada.", style = Type.body, color = p.textMuted)
            downloads.forEach { f ->
                val inUse = f.absolutePath in busyFiles
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(f.name, style = Type.code, color = p.text)
                        Text(bytes(f.length()) + (if (f.name.endsWith(".part")) " · unduhan belum selesai" else "") + (if (inUse) " · sedang dipakai" else ""),
                            style = Type.small, color = p.textMuted)
                    }
                    ActionButton("Hapus", {
                        if (f.delete()) toast(ctx, "${f.name} dihapus.")
                        tick++
                    }, Glyphs.Trash, ButtonKind.Danger, enabled = !inUse)
                }
            }
        }
        Panel(Modifier.fillMaxWidth()) {
            SectionLabel("Cache")
            KeyValue("Shader cache", bytes(shader))
            KeyValue("Laporan diagnostik", bytes(graph.paths.reports.walkTopDown().filter(File::isFile).sumOf { it.length() }))
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton("Kosongkan shader cache", {
                    graph.paths.shaderCache.listFiles().orEmpty().forEach { it.deleteRecursively() }
                    tick++
                }, Glyphs.Trash)
            }
        }
    }
}
