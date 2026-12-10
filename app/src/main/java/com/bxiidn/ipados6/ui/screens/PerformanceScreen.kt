package com.bxiidn.ipados6.ui.screens

import android.hardware.display.DisplayManager
import android.view.Display
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.bxiidn.ipados6.AppGraph
import com.bxiidn.ipados6.core.diag.DiagnosticsRunner
import com.bxiidn.ipados6.core.perf.PerfSample
import com.bxiidn.ipados6.ui.KeyValue
import com.bxiidn.ipados6.ui.Metric
import com.bxiidn.ipados6.ui.PageHeader
import com.bxiidn.ipados6.ui.Panel
import com.bxiidn.ipados6.ui.SectionLabel
import com.bxiidn.ipados6.ui.Sparkline
import com.bxiidn.ipados6.ui.bytes
import com.bxiidn.ipados6.ui.theme.LocalPalette
import com.bxiidn.ipados6.ui.theme.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

private const val HISTORY = 90

@Composable
fun PerformanceScreen(graph: AppGraph, wide: Boolean) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    val samples = remember { mutableStateListOf<PerfSample>() }
    val refresh = remember {
        ctx.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)?.refreshRate ?: 0f
    }

    DisposableEffect(Unit) {
        graph.perf.startFps()
        onDispose { graph.perf.stopFps() }
    }
    LaunchedEffect(Unit) {
        while (true) {
            val s = withContext(Dispatchers.IO) { graph.perf.sample() }
            samples.add(s)
            if (samples.size > HISTORY) samples.removeAt(0)
            delay(1000)
        }
    }

    PageHeader("Performance Monitor", "Data asli dari /proc, sysfs dan layanan Android, setiap detik. Nilai yang tidak boleh dibaca aplikasi ditandai, tidak ditebak.")
    val last = samples.lastOrNull()
    if (last == null) {
        Text("Mengambil sampel…", style = Type.body, color = p.textMuted)
        return
    }
    fun pct(v: Float?) = v?.let { String.format(Locale.US, "%.0f", it) } ?: "—"

    Columns(
        wide,
        left = {
            Panel(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    if (last.cpuSystemPercent != null) Metric("CPU sistem", pct(last.cpuSystemPercent), "%", Modifier.weight(1f))
                    Metric("CPU aplikasi", pct(last.cpuAppPercent), "%", Modifier.weight(1f),
                        if (last.cpuSystemPercent == null) "/proc/stat ditutup oleh Android" else null)
                }
                Sparkline(samples.map { it.cpuSystemPercent ?: it.cpuAppPercent }, 100f, Modifier.padding(top = 12.dp))
                SectionLabel("Frekuensi per core", Modifier.padding(top = 16.dp))
                CoreBars(last.coreMhz)
            }
            Panel(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Metric("GPU", pct(last.gpuBusyPercent), "%", Modifier.weight(1f), if (last.gpuBusyPercent == null) "KGSL sysfs tidak terbaca" else null)
                    Metric("Clock GPU", last.gpuMhz?.toString() ?: "—", "MHz", Modifier.weight(1f))
                    Metric("FPS", last.fps?.let { String.format(Locale.US, "%.0f", it) } ?: "—", "", Modifier.weight(1f),
                        "jendela app · layar ${refresh.toInt()} Hz")
                }
                Sparkline(samples.map { it.gpuBusyPercent }, 100f, Modifier.padding(top = 12.dp))
            }
        },
        right = {
            Panel(Modifier.fillMaxWidth()) {
                Metric("RAM terpakai", String.format(Locale.US, "%.2f", last.ramUsedMb / 1024.0), "GB", sub = "dari ${String.format(Locale.US, "%.1f", last.ramTotalMb / 1024.0)} GB")
                Sparkline(samples.map { it.ramUsedMb.toFloat() }, last.ramTotalMb.toFloat(), Modifier.padding(top = 12.dp))
            }
            Panel(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Metric("Baterai", last.batteryTempC?.let { String.format(Locale.US, "%.1f", it) } ?: "—", "°C", Modifier.weight(1f))
                    Metric("Termal", DiagnosticsRunner.thermalName(last.thermalStatus), "", Modifier.weight(1f), "status Android")
                }
                if (last.zones.isEmpty()) {
                    Text("Zona termal sysfs tidak terbaca dari aplikasi di perangkat ini.", style = Type.small, color = p.textMuted, modifier = Modifier.padding(top = 10.dp))
                } else {
                    SectionLabel("Zona termal", Modifier.padding(top = 14.dp))
                    last.zones.forEach { (n, t) -> KeyValue(n, String.format(Locale.US, "%.1f °C", t), mono = true) }
                }
                Sparkline(samples.map { it.batteryTempC }, 60f, Modifier.padding(top = 8.dp))
            }
            Panel(Modifier.fillMaxWidth()) {
                Metric("Penyimpanan kosong", bytes(last.storageFreeBytes).substringBefore(' '), bytes(last.storageFreeBytes).substringAfter(' '),
                    sub = "dari ${bytes(last.storageTotalBytes)}")
            }
        },
    )
}

@Composable
private fun CoreBars(mhz: List<Int?>) {
    val p = LocalPalette.current
    val max = (mhz.filterNotNull().maxOrNull() ?: 1).coerceAtLeast(3200)
    Row(Modifier.fillMaxWidth().height(92.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
        mhz.forEachIndexed { i, v ->
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.weight(1f).width(14.dp).clip(RoundedCornerShape(4.dp)).background(p.line), contentAlignment = Alignment.BottomCenter) {
                    Box(Modifier.fillMaxWidth().fillMaxHeight(((v ?: 0).toFloat() / max).coerceIn(0.02f, 1f)).background(p.accent))
                }
                Text(v?.toString() ?: "—", style = Type.label, color = p.textMuted, modifier = Modifier.padding(top = 4.dp))
                Text("cpu$i", style = Type.label, color = p.textFaint)
            }
        }
    }
}
