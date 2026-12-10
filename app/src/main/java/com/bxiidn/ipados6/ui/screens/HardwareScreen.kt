package com.bxiidn.ipados6.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bxiidn.ipados6.AppGraph
import com.bxiidn.ipados6.ui.ActionButton
import com.bxiidn.ipados6.ui.ButtonKind
import com.bxiidn.ipados6.ui.EmptyState
import com.bxiidn.ipados6.ui.Glyphs
import com.bxiidn.ipados6.ui.Hairline
import com.bxiidn.ipados6.ui.KeyValue
import com.bxiidn.ipados6.ui.PageHeader
import com.bxiidn.ipados6.ui.Panel
import com.bxiidn.ipados6.ui.Screen
import com.bxiidn.ipados6.ui.SectionLabel
import com.bxiidn.ipados6.ui.StatusChip
import com.bxiidn.ipados6.ui.theme.LocalPalette
import com.bxiidn.ipados6.ui.theme.Type
import org.json.JSONObject

@Composable
fun HardwareScreen(graph: AppGraph, go: (Screen) -> Unit) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    val report by graph.diag.collectAsStateWithLifecycle()
    val busy by graph.diagBusy.collectAsStateWithLifecycle()
    val host by graph.host.collectAsStateWithLifecycle()
    val profile = remember {
        runCatching { JSONObject(ctx.assets.open("device/pipa.json").bufferedReader().use { it.readText() }) }.getOrNull()
    }

    PageHeader("Hardware Compatibility", "Kolom host diukur langsung di tablet. Kolom iPadOS hanya berubah setelah diuji lewat sesi iPadOS.") {
        ActionButton(if (busy) "Menguji…" else "Uji ulang", { graph.runDiagnostics() }, Glyphs.Refresh, ButtonKind.Primary, enabled = !busy)
    }

    if (profile != null) {
        Panel(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
            SectionLabel("Profil perangkat: ${profile.optString("name")} (${profile.optString("codename")})")
            KeyValue("SoC", profile.optString("soc"))
            KeyValue("CPU", profile.optString("cpu"))
            val expected = profile.optJSONArray("expectedCpuFeatures")
            val missing = profile.optJSONArray("missingCpuFeatures")
            val measured = host?.cpu?.features
            if (expected != null && measured != null) {
                val exp = (0 until expected.length()).map { expected.getString(it) }
                val miss = (0 until (missing?.length() ?: 0)).map { missing!!.getString(it) }
                KeyValue("Fitur diharapkan", exp.joinToString(" ") { if (it in measured) "$it ✓" else "$it ✗" }, mono = true)
                KeyValue("Tidak ada di ARMv8.2", miss.joinToString(" ") { if (it in measured) "$it (ada!)" else it }, mono = true)
            }
            KeyValue("GPU", "${profile.optString("gpu")} · terukur: ${host?.kgsl?.adrenoName ?: "?"} ${host?.kgsl?.chipId ?: ""}")
            KeyValue("Layar", profile.optJSONObject("display")?.let { "${it.optInt("width")}×${it.optInt("height")}, hingga ${it.optInt("maxHz")} Hz" } ?: "-")
        }
    }

    val r = report
    if (r == null) {
        EmptyState("Belum ada hasil", "Jalankan diagnostik untuk mengisi matriks kompatibilitas.") {
            ActionButton("Jalankan diagnostik", { graph.runDiagnostics() }, Glyphs.Diagnostics, ButtonKind.Primary, enabled = !busy)
        }
        return
    }

    Panel(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
            Text("Komponen", style = Type.label, color = p.textFaint, modifier = Modifier.weight(1f))
            Text("HOST", style = Type.label, color = p.textFaint, modifier = Modifier.width(108.dp))
            Text("IPADOS", style = Type.label, color = p.textFaint, modifier = Modifier.width(108.dp))
        }
        r.items.groupBy { it.group }.forEach { (group, items) ->
            Hairline(Modifier.padding(vertical = 8.dp))
            Text(group, style = Type.heading, color = p.text, modifier = Modifier.padding(bottom = 4.dp))
            items.forEach { item ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(item.name, style = Type.body, color = p.text)
                        Text(item.detail, style = Type.small, color = p.textMuted)
                    }
                    Row(Modifier.width(108.dp)) { StatusChip(item.host) }
                    Row(Modifier.width(108.dp)) { StatusChip(item.bridge) }
                }
            }
        }
        Spacer(Modifier.padding(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionButton("Ekspor laporan", { go(Screen.DIAGNOSTICS) }, Glyphs.Export)
        }
    }
}
