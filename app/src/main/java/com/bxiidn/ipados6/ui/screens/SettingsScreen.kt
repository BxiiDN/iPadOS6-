package com.bxiidn.ipados6.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bxiidn.ipados6.AppGraph
import com.bxiidn.ipados6.core.ThemeMode
import com.bxiidn.ipados6.core.WindowMode
import com.bxiidn.ipados6.ui.Hairline
import com.bxiidn.ipados6.ui.PageHeader
import com.bxiidn.ipados6.ui.Panel
import com.bxiidn.ipados6.ui.SectionLabel
import com.bxiidn.ipados6.ui.Segmented
import com.bxiidn.ipados6.ui.ToggleRow
import com.bxiidn.ipados6.ui.theme.LocalPalette
import com.bxiidn.ipados6.ui.theme.Type

@Composable
fun SettingsScreen(graph: AppGraph) {
    val p = LocalPalette.current
    val s by graph.settings.state.collectAsStateWithLifecycle()

    PageHeader("System Settings")
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Panel(Modifier.fillMaxWidth()) {
            SectionLabel("Tampilan aplikasi")
            Segmented(
                listOf(ThemeMode.SYSTEM to "Ikuti sistem", ThemeMode.DARK to "Gelap", ThemeMode.LIGHT to "Terang"),
                s.theme, { v -> graph.settings.update { it.copy(theme = v) } },
            )
        }
        Panel(Modifier.fillMaxWidth()) {
            SectionLabel("Sesi iPadOS")
            Text("Mode jendela", style = Type.body, color = p.text, modifier = Modifier.padding(bottom = 6.dp))
            Segmented(
                listOf(WindowMode.FULLSCREEN to "Layar penuh", WindowMode.FLOATING to "Jendela mengambang"),
                s.windowMode, { v -> graph.settings.update { it.copy(windowMode = v) } },
            )
            Hairline(Modifier.padding(vertical = 14.dp))
            var ram by remember(s.guestRamMb) { mutableFloatStateOf(s.guestRamMb.toFloat()) }
            Text(
                if (ram < 2048f) "RAM guest bawaan: adaptif (sekarang ${graph.runtime.adaptiveGuestRamMb()} MB dari ${graph.runtime.totalRamMb()} MB)"
                else "RAM guest bawaan: ${ram.toInt()} MB",
                style = Type.body, color = p.text,
            )
            Text("Adaptif membaca memori bebas Android saat Start dan menyisakan ruang agar Android tidak menutup sesi.",
                style = Type.small, color = p.textMuted)
            Slider(
                ram, { ram = if (it < 1792f) 0f else (Math.round(it / 512f) * 512).toFloat() }, valueRange = 1536f..5120f,
                onValueChangeFinished = { graph.settings.update { it.copy(guestRamMb = if (ram < 2048f) 0 else ram.toInt()) } },
                colors = SliderDefaults.colors(thumbColor = p.accent, activeTrackColor = p.accent, inactiveTrackColor = p.line),
            )
        }
        Panel(Modifier.fillMaxWidth()) {
            SectionLabel("Unduhan")
            ToggleRow("Hanya lewat Wi-Fi", "Unduhan dijeda di jaringan berkuota dan lanjut saat Wi-Fi tersambung.", s.wifiOnly) { v ->
                graph.settings.update { it.copy(wifiOnly = v) }
            }
            ToggleRow("Jeda saat panas", "Unduhan dan instalasi dijeda saat Android melaporkan suhu berat atau lebih.", s.pauseWhenHot) { v ->
                graph.settings.update { it.copy(pauseWhenHot = v) }
            }
        }
        Panel(Modifier.fillMaxWidth()) {
            SectionLabel("Privasi")
            Text(
                "Tanpa akun, tanpa iklan, tanpa telemetry. Aplikasi hanya menghubungi api.ipsw.me (daftar firmware), server Apple (file firmware dan kunci AEA yang alamatnya tertulis di arsip), dan rilis GitHub proyek ini (kit kernel). " +
                    "Laporan diagnostik hanya disimpan di tablet dan dibagikan bila Anda mengekspornya.",
                style = Type.body, color = p.textMuted,
            )
        }
    }
}
