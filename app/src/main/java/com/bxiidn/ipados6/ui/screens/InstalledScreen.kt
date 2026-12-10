package com.bxiidn.ipados6.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bxiidn.ipados6.AppGraph
import com.bxiidn.ipados6.core.Status
import com.bxiidn.ipados6.core.runtime.GateCheck
import com.bxiidn.ipados6.core.runtime.RuntimeGate
import com.bxiidn.ipados6.core.runtime.SessionState
import com.bxiidn.ipados6.core.runtime.StartResult
import com.bxiidn.ipados6.core.system.InstalledSystem
import com.bxiidn.ipados6.ui.ActionButton
import com.bxiidn.ipados6.ui.Bar
import com.bxiidn.ipados6.ui.ButtonKind
import com.bxiidn.ipados6.ui.CheckRow
import com.bxiidn.ipados6.ui.EmptyState
import com.bxiidn.ipados6.ui.Glyphs
import com.bxiidn.ipados6.ui.Hairline
import com.bxiidn.ipados6.ui.KeyValue
import com.bxiidn.ipados6.ui.PageHeader
import com.bxiidn.ipados6.ui.Panel
import com.bxiidn.ipados6.ui.SectionLabel
import com.bxiidn.ipados6.ui.Segmented
import com.bxiidn.ipados6.ui.StatusChip
import com.bxiidn.ipados6.ui.bytes
import com.bxiidn.ipados6.ui.theme.LocalPalette
import com.bxiidn.ipados6.ui.theme.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private sealed interface Dialog {
    data class Gate(val system: InstalledSystem, val checks: List<GateCheck>) : Dialog
    data class Confirm(val title: String, val text: String, val danger: String, val action: () -> Unit) : Dialog
    data class NewSnapshot(val system: InstalledSystem) : Dialog
}

@Composable
fun InstalledScreen(graph: AppGraph, wide: Boolean) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val systems by graph.systems.systems.collectAsStateWithLifecycle()
    var dialog by remember { mutableStateOf<Dialog?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    var exportId by remember { mutableStateOf<String?>(null) }
    var refreshKey by remember { mutableStateOf(0) }

    fun work(label: String, block: suspend () -> String?) {
        if (busy != null) return
        busy = label
        progress = 0f
        scope.launch {
            val msg = try {
                withContext(Dispatchers.IO) { block() }
            } catch (e: Throwable) {
                "Gagal: ${e.message ?: e.javaClass.simpleName}"
            }
            busy = null
            refreshKey++
            graph.systems.refresh()
            if (msg != null) toast(ctx, msg)
        }
    }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val id = exportId ?: return@rememberLauncherForActivityResult
        if (uri != null) work("Mengekspor data") {
            graph.systems.export(id, ctx.contentResolver, uri) { d, t -> progress = if (t > 0) d.toFloat() / t else 0f }
            "Data diekspor."
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) work("Mengimpor data") { "Data dipulihkan ke ${graph.systems.importData(ctx.contentResolver, uri)}." }
    }

    PageHeader("Installed Systems", "Setiap versi punya firmware, disk data, dan snapshot sendiri.") {
        ActionButton("Impor data", { importer.launch(arrayOf("application/zip", "application/octet-stream")) }, Glyphs.Import)
    }

    busy?.let {
        Panel(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
            Text(it, style = Type.body, color = p.text)
            Bar(progress, Modifier.padding(top = 8.dp), indeterminate = progress <= 0f)
        }
    }

    if (systems.isEmpty()) {
        EmptyState("Belum ada iPadOS terpasang", "Buka iPadOS Catalog, pilih versi, lalu \"Instal langsung\" atau unduh IPSW terlebih dahulu.")
        return
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        systems.forEach { s ->
            SystemCard(
                graph, s, wide, refreshKey,
                onStart = {
                    val checks = graph.gate(s)
                    if (!RuntimeGate.canStart(checks)) {
                        dialog = Dialog.Gate(s, checks)
                    } else {
                        graph.scope.launch {
                            when (val r = graph.startSystem(s)) {
                                is StartResult.Refused -> dialog = Dialog.Gate(s, r.checks)
                                StartResult.Started -> Unit
                            }
                        }
                        ctx.startActivity(android.content.Intent(ctx, com.bxiidn.ipados6.SessionActivity::class.java).putExtra(com.bxiidn.ipados6.SessionActivity.EXTRA_SYSTEM, s.id))
                        toast(ctx, "Sesi dimulai. Log boot ada di Engine & Boot Log.")
                    }
                },
                onSnapshot = { dialog = Dialog.NewSnapshot(s) },
                onRestore = { name ->
                    dialog = Dialog.Confirm("Pulihkan snapshot?", "Disk data ${s.title} diganti dengan snapshot \"$name\". Perubahan sejak snapshot hilang.", "Pulihkan") {
                        work("Memulihkan snapshot") {
                            graph.systems.restoreSnapshot(s.id, name) { d, t -> progress = d.toFloat() / maxOf(1, t) }
                            "Snapshot dipulihkan."
                        }
                    }
                },
                onDeleteSnapshot = { name -> work("Menghapus snapshot") { graph.systems.deleteSnapshot(s.id, name); "Snapshot dihapus." } },
                onReset = {
                    dialog = Dialog.Confirm("Reset iPadOS?", "Semua data di disk ${s.title} dihapus. Firmware dan snapshot tetap ada.", "Reset") {
                        work("Mereset disk") { graph.systems.reset(s.id); "Disk data dikosongkan." }
                    }
                },
                onExport = {
                    exportId = s.id
                    exporter.launch("${s.id}-data.zip")
                },
                onUninstall = {
                    dialog = Dialog.Confirm("Hapus instalasi?", "Firmware, disk data, dan semua snapshot ${s.title} dihapus dari tablet.", "Hapus") {
                        work("Menghapus") { graph.systems.uninstall(s.id); "${s.title} dihapus." }
                    }
                },
                onConfig = { ram, disk -> work("Menyimpan") { graph.systems.updateConfig(s.id) { it.copy(ramMb = ram, dataDiskGb = disk) }; null } },
                onDecrypt = { work("Mendekripsi image AEA (log di Engine & Boot Log)") { graph.decryptSystem(s) } },
                onKernel = { work("Menyiapkan kernel.kc di tablet (log di Engine & Boot Log)") { graph.prepareKernel(s) } },
                onGpu = { work("Memasang plug-in GPU iPadOS") { graph.installGpuPlugin(s) } },
                onImage = { work("Membuat image set di tablet: bisa 10-30 menit (log di Engine & Boot Log)") { graph.buildImage(s) } },
                onPrepareAll = {
                    work("Menyiapkan iPadOS: kernel lalu image set (log di Engine & Boot Log)") {
                        val k = graph.prepareKernel(s)
                        if (!graph.runtime.hasKernelCollection(graph.systems.dir(s.id))) k
                        else graph.buildImage(graph.systems.get(s.id) ?: s)
                    }
                },
            )
        }
    }

    when (val d = dialog) {
        is Dialog.Gate -> AlertDialog(
            onDismissRequest = { dialog = null },
            confirmButton = { TextButton({ dialog = null }) { Text("Tutup") } },
            title = { Text("${d.system.title} belum bisa dijalankan") },
            text = {
                Column(Modifier.fillMaxWidth()) {
                    Text("Hasil pemeriksaan di perangkat ini:", style = Type.body, color = p.textMuted)
                    d.checks.sortedByDescending { it.status.ordinal }.forEach { CheckRow(it.title, it.status, it.detail) }
                }
            },
        )
        is Dialog.Confirm -> AlertDialog(
            onDismissRequest = { dialog = null },
            confirmButton = { TextButton({ dialog = null; d.action() }) { Text(d.danger, color = p.failed) } },
            dismissButton = { TextButton({ dialog = null }) { Text("Batal") } },
            title = { Text(d.title) },
            text = { Text(d.text) },
        )
        is Dialog.NewSnapshot -> {
            var name by remember { mutableStateOf("snapshot-${System.currentTimeMillis() / 1000}") }
            AlertDialog(
                onDismissRequest = { dialog = null },
                confirmButton = {
                    TextButton({
                        dialog = null
                        work("Membuat snapshot") {
                            graph.systems.snapshot(d.system.id, name) { done, t -> progress = done.toFloat() / maxOf(1, t) }
                            "Snapshot dibuat."
                        }
                    }) { Text("Buat") }
                },
                dismissButton = { TextButton({ dialog = null }) { Text("Batal") } },
                title = { Text("Snapshot disk data") },
                text = { OutlinedTextField(name, { name = it }, label = { Text("Nama") }, singleLine = true) },
            )
        }
        null -> Unit
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SystemCard(
    graph: AppGraph,
    s: InstalledSystem,
    wide: Boolean,
    refreshKey: Int,
    onStart: () -> Unit,
    onSnapshot: () -> Unit,
    onRestore: (String) -> Unit,
    onDeleteSnapshot: (String) -> Unit,
    onReset: () -> Unit,
    onExport: () -> Unit,
    onUninstall: () -> Unit,
    onConfig: (Int, Int) -> Unit,
    onDecrypt: () -> Unit,
    onKernel: () -> Unit,
    onImage: () -> Unit,
    onGpu: () -> Unit,
    onPrepareAll: () -> Unit,
) {
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val usage = remember(s, refreshKey) { graph.systems.usage(s.id) }
    val engineBusy by graph.engine.running.collectAsStateWithLifecycle()
    val session = if (engineBusy == "session") SessionState.RUNNING else graph.runtime.state
    val profile = remember(s.major) { graph.catalog.profile(s.major) }

    Panel(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text(s.title, style = Type.title, color = p.text)
                Text("${s.identifier} · ${s.board} · dipasang ${dateText(s.installedAt)}", style = Type.small, color = p.textMuted)
            }
            StatusChip(profile.status, label = "PROFIL ${profile.status.name}")
        }
        Spacer(Modifier.height(14.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionButton("Start iPadOS", onStart, Glyphs.Play, ButtonKind.Primary)
            ActionButton("Layar iPadOS", {
                ctx.startActivity(android.content.Intent(ctx, com.bxiidn.ipados6.SessionActivity::class.java).putExtra(com.bxiidn.ipados6.SessionActivity.EXTRA_SYSTEM, s.id))
            }, Glyphs.Play, enabled = session == SessionState.RUNNING)
            ActionButton("Shutdown", { graph.runtime.stop() }, Glyphs.Power, enabled = session == SessionState.RUNNING)
            ActionButton("Restart", { graph.restartSystem(s) }, Glyphs.Restart, enabled = session == SessionState.RUNNING)
            ActionButton("Force stop", { graph.engine.stop() }, Glyphs.Stop, ButtonKind.Danger, enabled = session != SessionState.STOPPED)
        }
        Text("Sesi: ${if (session == SessionState.STOPPED) "berhenti" else session.name.lowercase()}", style = Type.small, color = p.textFaint, modifier = Modifier.padding(top = 6.dp))

        Hairline(Modifier.padding(vertical = 16.dp))
        Columns(
            wide,
            left = {
                Column {
                    SectionLabel("Integritas firmware")
                    s.members.forEach { m ->
                        val st = when {
                            !m.crcOk -> Status.FAILED
                            m.digest == "match" -> Status.VERIFIED
                            m.isAea && m.plainFile != null -> Status.VERIFIED
                            else -> Status.PARTIAL
                        }
                        val what = when {
                            m.digest == "match" -> "CRC-32 dan digest Apple cocok"
                            m.digest == "mismatch" -> "CRC-32 cocok, digest Apple berbeda"
                            m.isAea && m.plainFile != null -> "didekripsi; setiap segmen diautentikasi HMAC AEA"
                            m.isAea -> "CRC-32 cocok; masih terenkripsi AEA"
                            else -> "CRC-32 cocok"
                        }
                        CheckRow("${m.role} · ${bytes(m.bytes)}", st, what)
                    }
                }
            },
            right = {
                Column {
                    SectionLabel("Penyimpanan")
                    KeyValue("Firmware", bytes(usage.firmwareBytes))
                    KeyValue("Disk data", "${bytes(usage.diskAllocated)} terpakai dari ${bytes(usage.diskLogical)} (sparse)")
                    KeyValue("Snapshot", if (usage.snapshots.isEmpty()) "tidak ada" else "${usage.snapshots.size} · ${bytes(usage.snapshotsAllocated)}")
                    usage.snapshots.forEach { name ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                            Text(name, style = Type.code, color = p.text, modifier = Modifier.weight(1f).padding(top = 8.dp))
                            ActionButton("Pulihkan", { onRestore(name) })
                            Spacer(Modifier.padding(4.dp))
                            ActionButton("Hapus", { onDeleteSnapshot(name) }, kind = ButtonKind.Danger)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    SectionLabel("Alokasi")
                    var ram by remember(s.config.ramMb) { mutableFloatStateOf(s.config.ramMb.toFloat()) }
                    Text(
                        if (ram < 2048f) "RAM guest: adaptif (sekarang ${graph.runtime.adaptiveGuestRamMb()} MB)" else "RAM guest: ${ram.toInt()} MB",
                        style = Type.body, color = p.text,
                    )
                    Slider(
                        value = ram, onValueChange = { ram = if (it < 1792f) 0f else (Math.round(it / 512f) * 512f) },
                        valueRange = 1536f..5120f, onValueChangeFinished = { onConfig(ram.toInt().let { v -> if (v < 2048) 0 else v }, s.config.dataDiskGb) },
                        colors = SliderDefaults.colors(thumbColor = p.accent, activeTrackColor = p.accent, inactiveTrackColor = p.line),
                    )
                    Text("Ukuran disk data (hanya bisa diperbesar)", style = Type.body, color = p.text, modifier = Modifier.padding(bottom = 6.dp))
                    Segmented(
                        listOf(32, 48, 64, 96, 128).filter { it >= s.config.dataDiskGb }.map { it to "$it GB" },
                        s.config.dataDiskGb,
                        { onConfig(s.config.ramMb, it) },
                    )
                }
            },
        )
        Hairline(Modifier.padding(vertical = 16.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (s.encryptedMembers.isNotEmpty() && graph.engine.oneiosTool.exists()) {
                ActionButton("Dekripsi image AEA", onDecrypt, Glyphs.Check, ButtonKind.Primary, enabled = engineBusy == null)
            }
            if (graph.imageBuilder.supports(s) && graph.engine.oneiosTool.exists() && !graph.runtime.hasImageSet(graph.systems.dir(s.id))) {
                ActionButton("Siapkan iPadOS (kernel + image set)", onPrepareAll, Glyphs.Check, ButtonKind.Primary, enabled = engineBusy == null)
            }
            if (graph.imageBuilder.supports(s) && graph.engine.oneiosTool.exists() && graph.runtime.hasKernelCollection(graph.systems.dir(s.id))) {
                ActionButton(
                    if (graph.runtime.hasImageSet(graph.systems.dir(s.id))) "Buat ulang image set" else "Buat image set",
                    onImage, Glyphs.Console, enabled = engineBusy == null,
                )
            }
            if (graph.imageBuilder.supports(s) && graph.runtime.hasImageSet(graph.systems.dir(s.id))) {
                ActionButton(
                    if (graph.gpuPlugin.installed(graph.runtime.imageSet(graph.systems.dir(s.id)))) "Perbarui plug-in GPU" else "Pasang plug-in GPU",
                    onGpu, Glyphs.Check, enabled = engineBusy == null,
                )
            }
            if (graph.kernelPrep.supports(s) && graph.engine.oneiosTool.exists()) {
                ActionButton(
                    if (graph.runtime.hasKernelCollection(graph.systems.dir(s.id))) "Siapkan ulang kernel" else "Siapkan kernel (prelink)",
                    onKernel, Glyphs.Console, enabled = engineBusy == null,
                )
            }
            ActionButton("Snapshot", onSnapshot, Glyphs.Snapshot)
            ActionButton("Ekspor data", onExport, Glyphs.Export)
            ActionButton("Reset iPadOS", onReset, Glyphs.Reset, ButtonKind.Danger)
            ActionButton("Hapus instalasi", onUninstall, Glyphs.Trash, ButtonKind.Danger)
        }
    }
}
