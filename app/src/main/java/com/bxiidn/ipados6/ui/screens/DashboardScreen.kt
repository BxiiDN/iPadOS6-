package com.bxiidn.ipados6.ui.screens

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bxiidn.ipados6.AppGraph
import com.bxiidn.ipados6.core.Status
import com.bxiidn.ipados6.core.jobs.JobState
import com.bxiidn.ipados6.ui.ActionButton
import com.bxiidn.ipados6.ui.Bar
import com.bxiidn.ipados6.ui.ButtonKind
import com.bxiidn.ipados6.ui.CheckRow
import com.bxiidn.ipados6.ui.Glyphs
import com.bxiidn.ipados6.ui.Hairline
import com.bxiidn.ipados6.ui.KeyValue
import com.bxiidn.ipados6.ui.Metric
import com.bxiidn.ipados6.ui.PageHeader
import com.bxiidn.ipados6.ui.Panel
import com.bxiidn.ipados6.ui.Screen
import com.bxiidn.ipados6.ui.SectionLabel
import com.bxiidn.ipados6.ui.StatusChip
import com.bxiidn.ipados6.ui.bytes
import com.bxiidn.ipados6.ui.theme.LocalPalette
import com.bxiidn.ipados6.ui.theme.Type

@Composable
fun DashboardScreen(graph: AppGraph, wide: Boolean, go: (Screen) -> Unit) {
    val p = LocalPalette.current
    val host by graph.host.collectAsStateWithLifecycle()
    val systems by graph.systems.systems.collectAsStateWithLifecycle()
    val jobs by graph.jobs.jobs.collectAsStateWithLifecycle()
    val gate = remember(host, systems) { graph.gate(systems.firstOrNull()) }
    val blockers = gate.filter { it.status == Status.FAILED }

    PageHeader(
        "iPadOS6",
        "${Build.MANUFACTURER} ${Build.MODEL} · ${host?.kernel?.release?.let { "kernel $it" } ?: "mengukur perangkat…"}",
    ) {
        ActionButton("Katalog", { go(Screen.CATALOG) }, Glyphs.Catalog, ButtonKind.Primary)
    }

    Columns(
        wide,
        left = {
            Panel(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth()) {
                    Text("Kesiapan runtime", style = Type.heading, color = p.text, modifier = Modifier.weight(1f))
                    StatusChip(Status.worst(gate.map { it.status }))
                }
                Text(
                    if (blockers.isEmpty()) "Tidak ada penghalang terukur."
                    else "${blockers.size} penghalang terukur. iPadOS belum bisa dijalankan di perangkat ini dengan build ini.",
                    style = Type.body, color = p.textMuted, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
                )
                gate.sortedBy { it.status.ordinal * -1 }.take(6).forEach { CheckRow(it.title, it.status, it.detail) }
                Spacer(Modifier.height(8.dp))
                ActionButton("Jalankan diagnostik", { graph.runDiagnostics(); go(Screen.DIAGNOSTICS) }, Glyphs.Diagnostics)
            }
        },
        right = {
            Panel(Modifier.fillMaxWidth()) {
                SectionLabel("Perangkat")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    Metric("CPU", host?.cpu?.cores?.size?.toString() ?: "–", "core", Modifier.weight(1f), host?.cpu?.isa)
                    Metric("GPU", host?.kgsl?.adrenoName?.removePrefix("Adreno ") ?: "–", "", Modifier.weight(1f),
                        host?.kgsl?.adrenoName?.let { "Adreno · ${host?.kgsl?.chipId}" } ?: host?.vulkan?.devices?.firstOrNull()?.name)
                    Metric("RAM", (graph.runtime.totalRamMb() / 1024.0).let { String.format(java.util.Locale.US, "%.1f", it) }, "GB", Modifier.weight(1f))
                }
            }
            Panel(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth()) {
                    Text("Sistem terpasang", style = Type.heading, color = p.text, modifier = Modifier.weight(1f))
                    Text("${systems.size}", style = Type.heading, color = p.textMuted)
                }
                if (systems.isEmpty()) {
                    Text("Belum ada. Pilih versi di katalog untuk memasang firmware iPadOS dari server Apple.",
                        style = Type.body, color = p.textMuted, modifier = Modifier.padding(top = 6.dp))
                } else {
                    systems.take(4).forEach { s ->
                        Hairline(Modifier.padding(vertical = 8.dp))
                        KeyValue(s.title, "${s.board} · ${if (s.allCrcOk) "terverifikasi" else "periksa integritas"}")
                    }
                }
                Spacer(Modifier.height(10.dp))
                ActionButton("Kelola", { go(Screen.INSTALLED) }, Glyphs.Installed)
            }
            val active = jobs.filter { it.state == JobState.RUNNING || it.state == JobState.VERIFYING || it.state == JobState.PAUSED }
            if (active.isNotEmpty()) {
                Panel(Modifier.fillMaxWidth()) {
                    SectionLabel("Aktivitas")
                    active.take(3).forEach { j ->
                        Text(j.title, style = Type.body, color = p.text)
                        Text("${bytes(j.done)} / ${bytes(j.total)} · ${j.state.name.lowercase()}", style = Type.small, color = p.textMuted)
                        Bar(j.fraction, Modifier.padding(top = 6.dp, bottom = 12.dp))
                    }
                    ActionButton("Download Manager", { go(Screen.DOWNLOADS) }, Glyphs.Download)
                }
            }
        },
    )
}
