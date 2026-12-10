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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bxiidn.ipados6.AppGraph
import com.bxiidn.ipados6.core.Status
import com.bxiidn.ipados6.core.jobs.Job
import com.bxiidn.ipados6.core.jobs.JobKind
import com.bxiidn.ipados6.core.jobs.JobState
import com.bxiidn.ipados6.ui.Bar
import com.bxiidn.ipados6.ui.ButtonKind
import com.bxiidn.ipados6.ui.ActionButton
import com.bxiidn.ipados6.ui.EmptyState
import com.bxiidn.ipados6.ui.Glyphs
import com.bxiidn.ipados6.ui.IconAction
import com.bxiidn.ipados6.ui.PageHeader
import com.bxiidn.ipados6.ui.Panel
import com.bxiidn.ipados6.ui.StatusChip
import com.bxiidn.ipados6.ui.bytes
import com.bxiidn.ipados6.ui.theme.LocalPalette
import com.bxiidn.ipados6.ui.theme.Type
import java.io.File

@Composable
fun DownloadsScreen(graph: AppGraph) {
    val jobs by graph.jobs.jobs.collectAsStateWithLifecycle()
    val free = runCatching { StatFs(graph.paths.root.absolutePath).availableBytes }.getOrDefault(-1L)

    PageHeader("Download Manager", "Ruang kosong ${bytes(free)}. Unduhan dan instalasi berlanjut di latar belakang dan bisa dilanjutkan setelah aplikasi ditutup.")

    if (jobs.isEmpty()) {
        EmptyState("Belum ada unduhan", "Pilih build di iPadOS Catalog. \"Instal langsung\" hanya mengambil komponen yang dibutuhkan; \"Unduh IPSW\" menyimpan file utuh untuk dipasang nanti.")
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        jobs.forEach { JobCard(graph, it) }
    }
}

@Composable
private fun JobCard(graph: AppGraph, j: Job) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    val chip = when (j.state) {
        JobState.DONE -> Status.VERIFIED
        JobState.FAILED -> Status.FAILED
        JobState.CANCELED -> Status.UNTESTED
        JobState.PAUSED -> Status.PARTIAL
        else -> Status.UNTESTED
    }
    val label = when (j.state) {
        JobState.QUEUED -> "ANTRE"
        JobState.RUNNING -> if (j.kind == JobKind.INSTALL) "MEMASANG" else "MENGUNDUH"
        JobState.PAUSED -> "DIJEDA"
        JobState.VERIFYING -> "VERIFIKASI"
        JobState.DONE -> "SELESAI"
        JobState.FAILED -> "GAGAL"
        JobState.CANCELED -> "DIBATALKAN"
    }
    Panel(Modifier.fillMaxWidth(), padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(j.title, style = Type.heading, color = p.text)
                Text(
                    (if (j.kind == JobKind.DOWNLOAD) "IPSW utuh" else if (j.isRemote) "Komponen dari server Apple" else "Dari IPSW lokal") +
                        " · ${bytes(j.done)} / ${bytes(j.total)}" + speed(j.bytesPerSecond).let { if (it.isEmpty()) "" else " · $it" },
                    style = Type.small, color = p.textMuted,
                )
            }
            StatusChip(chip, label = label)
            Row(Modifier.padding(start = 8.dp)) {
                when (j.state) {
                    JobState.RUNNING, JobState.VERIFYING, JobState.QUEUED ->
                        IconAction(Glyphs.Pause, "Jeda", { graph.jobs.pause(j.id) })
                    JobState.PAUSED, JobState.FAILED ->
                        IconAction(Glyphs.Play, "Lanjutkan", { graph.jobs.start(j.id) }, tint = p.accent)
                    else -> Unit
                }
                if (!j.state.finished) IconAction(Glyphs.Close, "Batalkan", { graph.jobs.cancel(j.id) })
                if (j.state.finished) IconAction(Glyphs.Trash, "Hapus dari daftar", { graph.jobs.remove(j.id) })
            }
        }
        if (!j.state.finished || j.state == JobState.FAILED) {
            Bar(j.fraction, Modifier.padding(top = 10.dp), color = if (j.state == JobState.FAILED) p.failed else null, indeterminate = j.total <= 0 && j.state == JobState.RUNNING)
        }
        if (j.message.isNotBlank()) {
            Text(j.message, style = Type.small, color = if (j.state == JobState.FAILED) p.failed else p.textMuted, modifier = Modifier.padding(top = 8.dp))
        }
        if (j.kind == JobKind.DOWNLOAD && j.state == JobState.DONE) {
            val file = File(j.target)
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton("Instal dari file ini", {
                    graph.jobs.enqueueInstallLocal(file.absolutePath, j.firmware, j.title)
                }, Glyphs.Installed, ButtonKind.Primary, enabled = file.exists())
                ActionButton("Hapus file IPSW", {
                    file.delete()
                    graph.jobs.remove(j.id)
                    toast(ctx, "${file.name} dihapus.")
                }, Glyphs.Trash, ButtonKind.Danger, enabled = file.exists())
            }
        }
    }
}
