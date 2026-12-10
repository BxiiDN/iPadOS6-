package com.bxiidn.ipados6.ui.screens

import android.hardware.display.DisplayManager
import android.view.Display
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bxiidn.ipados6.AppGraph
import com.bxiidn.ipados6.core.Status
import com.bxiidn.ipados6.ui.ActionButton
import com.bxiidn.ipados6.ui.CheckRow
import com.bxiidn.ipados6.ui.Glyphs
import com.bxiidn.ipados6.ui.KeyValue
import com.bxiidn.ipados6.ui.PageHeader
import com.bxiidn.ipados6.ui.Panel
import com.bxiidn.ipados6.ui.SectionLabel
import com.bxiidn.ipados6.ui.Segmented
import com.bxiidn.ipados6.ui.ToggleRow
import com.bxiidn.ipados6.ui.bytes
import com.bxiidn.ipados6.ui.theme.LocalPalette
import com.bxiidn.ipados6.ui.theme.Type
import kotlinx.coroutines.launch

@Composable
fun GpuScreen(graph: AppGraph, wide: Boolean) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val host by graph.host.collectAsStateWithLifecycle()
    val settings by graph.settings.state.collectAsStateWithLifecycle()
    val rates = remember {
        ctx.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)?.supportedModes
            ?.map { Math.round(it.refreshRate) }?.distinct()?.sorted().orEmpty()
    }

    PageHeader("GPU Settings", "Informasi diambil langsung dari driver Vulkan dan KGSL tablet ini.") {
        ActionButton("Ukur ulang", { scope.launch { graph.measureHost() } }, Glyphs.Refresh)
    }

    Columns(
        wide,
        left = {
            Panel(Modifier.fillMaxWidth()) {
                SectionLabel("Vulkan")
                val vk = host?.vulkan
                val d = vk?.devices?.firstOrNull()
                if (d == null) {
                    Text(vk?.error ?: "Belum diukur.", style = Type.body, color = p.textMuted)
                } else {
                    KeyValue("Perangkat", d.name)
                    KeyValue("API", "Vulkan ${d.api} (instance ${vk?.instanceVersion ?: "?"})")
                    KeyValue("ID vendor:perangkat", d.ids, mono = true)
                    KeyValue("Versi driver", "0x" + d.driverVersion.toString(16), mono = true)
                    KeyValue("Heap memori", d.heaps.joinToString { (b, local) -> bytes(b) + if (local) " lokal" else "" })
                    KeyValue("Ekstensi", "${d.extensionCount}")
                    d.keyExtensions.forEach { (name, has) ->
                        CheckRow(name, if (has) Status.VERIFIED else Status.FAILED, if (has) "ada" else "tidak ada di driver sistem")
                    }
                }
            }
        },
        right = {
            Panel(Modifier.fillMaxWidth()) {
                SectionLabel("KGSL dan jalur Metal")
                val k = host?.kgsl
                KeyValue("Node", if (k?.open == true) "/dev/kgsl-3d0 terbuka" else "tidak terbuka: ${k?.error ?: "-"}")
                KeyValue("GPU", "${k?.adrenoName ?: "?"} · chip ${k?.chipId ?: "?"}")
                KeyValue("GMEM", k?.gmemBytes?.let { bytes(it) } ?: "-")
                CheckRow(
                    "Host pointer memfd (RAM guest langsung ke GPU)",
                    when (k?.importMemfd?.ok) { true -> Status.VERIFIED; false -> Status.FAILED; null -> Status.UNTESTED },
                    k?.importMemfd?.let { if (it.ok) "Diterima." else "Ditolak: ${it.error}" } ?: "Belum diukur.",
                )
                CheckRow("Turnip (Mesa) untuk Adreno 650", Status.UNTESTED, "Belum dibundel. Driver yang terukur di kiri adalah driver Qualcomm bawaan sistem.")
                CheckRow("Metal → Vulkan (metal2vulkan-rt)", Status.UNTESTED, "Berjalan di dalam iPadOS sebagai plug-in; butuh engine hosted.")
            }
            Panel(Modifier.fillMaxWidth()) {
                SectionLabel("Tampilan sesi iPadOS")
                Text("Disimpan sekarang, dipakai saat sesi dimulai.", style = Type.small, color = p.textMuted, modifier = Modifier.padding(bottom = 10.dp))
                Text("Refresh rate", style = Type.body, color = p.text, modifier = Modifier.padding(bottom = 6.dp))
                Segmented(rates.ifEmpty { listOf(60) }.map { it to "$it Hz" }, settings.refreshHz.takeIf { it in rates } ?: rates.lastOrNull() ?: 60,
                    { v -> graph.settings.update { it.copy(refreshHz = v) } })
                var scale by remember(settings.renderScalePercent) { mutableFloatStateOf(settings.renderScalePercent.toFloat()) }
                Text("Skala render: ${scale.toInt()}% (${2880 * scale.toInt() / 100}×${1800 * scale.toInt() / 100})",
                    style = Type.body, color = p.text, modifier = Modifier.padding(top = 14.dp))
                Slider(
                    scale, { scale = (Math.round(it / 5f) * 5).toFloat() }, valueRange = 50f..100f,
                    onValueChangeFinished = { graph.settings.update { it.copy(renderScalePercent = scale.toInt()) } },
                    colors = SliderDefaults.colors(thumbColor = p.accent, activeTrackColor = p.accent, inactiveTrackColor = p.line),
                )
                ToggleRow("Resolusi dinamis", "Turunkan skala render saat frame terlambat atau suhu naik.", settings.dynamicResolution) { v ->
                    graph.settings.update { it.copy(dynamicResolution = v) }
                }
            }
        },
    )
}
