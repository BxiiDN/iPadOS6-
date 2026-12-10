package com.bxiidn.ipados6.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bxiidn.ipados6.AppGraph
import com.bxiidn.ipados6.R
import com.bxiidn.ipados6.core.jobs.JobState
import com.bxiidn.ipados6.ui.screens.AboutScreen
import com.bxiidn.ipados6.ui.screens.CatalogScreen
import com.bxiidn.ipados6.ui.screens.DashboardScreen
import com.bxiidn.ipados6.ui.screens.DiagnosticsScreen
import com.bxiidn.ipados6.ui.screens.DownloadsScreen
import com.bxiidn.ipados6.ui.screens.EngineScreen
import com.bxiidn.ipados6.ui.screens.GpuScreen
import com.bxiidn.ipados6.ui.screens.HardwareScreen
import com.bxiidn.ipados6.ui.screens.InstalledScreen
import com.bxiidn.ipados6.ui.screens.PerformanceScreen
import com.bxiidn.ipados6.ui.screens.SettingsScreen
import com.bxiidn.ipados6.ui.screens.StorageScreen
import com.bxiidn.ipados6.ui.theme.LocalPalette
import com.bxiidn.ipados6.ui.theme.Type

enum class Screen(val title: String, val glyph: ImageVector) {
    DASHBOARD("Dashboard", Glyphs.Dashboard),
    INSTALLED("Installed Systems", Glyphs.Installed),
    ENGINE("Engine & Boot Log", Glyphs.Console),
    CATALOG("iPadOS Catalog", Glyphs.Catalog),
    DOWNLOADS("Download Manager", Glyphs.Download),
    HARDWARE("Hardware Compatibility", Glyphs.Chip),
    PERFORMANCE("Performance Monitor", Glyphs.Pulse),
    STORAGE("Storage Manager", Glyphs.Storage),
    GPU("GPU Settings", Glyphs.Gpu),
    SETTINGS("System Settings", Glyphs.Sliders),
    DIAGNOSTICS("Diagnostics", Glyphs.Diagnostics),
    ABOUT("About", Glyphs.About),
}

@Composable
fun AppRoot(graph: AppGraph) {
    val p = LocalPalette.current
    var screen by rememberSaveable { mutableStateOf(Screen.DASHBOARD) }
    val jobs by graph.jobs.jobs.collectAsStateWithLifecycle()
    val activeJobs = jobs.count { it.state == JobState.RUNNING || it.state == JobState.VERIFYING }

    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(p.canvas).windowInsetsPadding(WindowInsets.safeDrawing)) {
        val wide = maxWidth >= 1000.dp
        Row(Modifier.fillMaxSize()) {
            Sidebar(screen, wide, activeJobs) { screen = it }
            Box(Modifier.weight(1f).fillMaxHeight()) {
                AnimatedContent(
                    targetState = screen,
                    transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) },
                    label = "screen",
                ) { s ->
                    val pad = if (wide) 36.dp else 22.dp
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = pad, vertical = 28.dp)
                    ) {
                        when (s) {
                            Screen.DASHBOARD -> DashboardScreen(graph, wide) { screen = it }
                            Screen.INSTALLED -> InstalledScreen(graph, wide)
                            Screen.ENGINE -> EngineScreen(graph, wide)
                            Screen.CATALOG -> CatalogScreen(graph, wide) { screen = it }
                            Screen.DOWNLOADS -> DownloadsScreen(graph)
                            Screen.HARDWARE -> HardwareScreen(graph) { screen = it }
                            Screen.PERFORMANCE -> PerformanceScreen(graph, wide)
                            Screen.STORAGE -> StorageScreen(graph)
                            Screen.GPU -> GpuScreen(graph, wide)
                            Screen.SETTINGS -> SettingsScreen(graph)
                            Screen.DIAGNOSTICS -> DiagnosticsScreen(graph)
                            Screen.ABOUT -> AboutScreen()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Sidebar(current: Screen, wide: Boolean, activeJobs: Int, onSelect: (Screen) -> Unit) {
    val p = LocalPalette.current
    Column(
        Modifier
            .width(if (wide) 252.dp else 76.dp)
            .fillMaxHeight()
            .background(p.panel)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = if (wide) 14.dp else 10.dp, vertical = 20.dp),
        horizontalAlignment = if (wide) Alignment.Start else Alignment.CenterHorizontally,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = if (wide) 6.dp else 0.dp, bottom = 26.dp)) {
            Image(painterResource(R.drawable.logo_mark), null, Modifier.size(34.dp))
            if (wide) {
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("iPadOS6", style = Type.heading, color = p.text)
                    Text("Xiaomi Pad 6 · pipa", style = Type.small, color = p.textFaint)
                }
            }
        }
        Screen.entries.forEach { s ->
            if (s == Screen.HARDWARE || s == Screen.SETTINGS) Spacer(Modifier.height(14.dp))
            NavItem(s, s == current, wide, badge = if (s == Screen.DOWNLOADS && activeJobs > 0) activeJobs else 0) { onSelect(s) }
        }
    }
}

@Composable
private fun NavItem(s: Screen, selected: Boolean, wide: Boolean, badge: Int, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier
            .then(if (wide) Modifier.fillMaxWidth() else Modifier.size(52.dp))
            .padding(vertical = 2.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) p.accentSoft else p.panel)
            .clickable(onClick = onClick)
            .padding(horizontal = if (wide) 12.dp else 0.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (wide) Arrangement.Start else Arrangement.Center,
    ) {
        Icon(s.glyph, s.title, tint = if (selected) p.accent else p.textMuted, modifier = Modifier.size(20.dp))
        if (wide) {
            Spacer(Modifier.width(12.dp))
            Text(s.title, style = Type.body, color = if (selected) p.text else p.textMuted, modifier = Modifier.weight(1f), maxLines = 1)
            if (badge > 0) {
                Box(Modifier.clip(RoundedCornerShape(8.dp)).background(p.accent).padding(horizontal = 7.dp, vertical = 1.dp)) {
                    Text("$badge", style = Type.label, color = p.onAccent)
                }
            }
        }
    }
}
