package com.bxiidn.ipados6.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.bxiidn.ipados6.core.Status
import com.bxiidn.ipados6.core.ThemeMode

/** The app's own palette: graphite, white and one electric blue. Status colours only where a status is shown. */
@Immutable
data class Palette(
    val dark: Boolean,
    val canvas: Color,
    val panel: Color,
    val panelRaised: Color,
    val line: Color,
    val text: Color,
    val textMuted: Color,
    val textFaint: Color,
    val accent: Color,
    val accentSoft: Color,
    val onAccent: Color,
    val ok: Color,
    val partial: Color,
    val untested: Color,
    val failed: Color,
) {
    fun status(s: Status) = when (s) {
        Status.VERIFIED -> ok
        Status.PARTIAL -> partial
        Status.UNTESTED -> untested
        Status.FAILED -> failed
    }
}

private val Graphite = Palette(
    dark = true,
    canvas = Color(0xFF15171B),
    panel = Color(0xFF1D2025),
    panelRaised = Color(0xFF252931),
    line = Color(0xFF30353E),
    text = Color(0xFFF3F5F8),
    textMuted = Color(0xFFA3ABB7),
    textFaint = Color(0xFF6C7480),
    accent = Color(0xFF3D8BFF),
    accentSoft = Color(0x263D8BFF),
    onAccent = Color(0xFFFFFFFF),
    ok = Color(0xFF5AB0FF),
    partial = Color(0xFFE7B34A),
    untested = Color(0xFF8A929E),
    failed = Color(0xFFF0645A),
)

private val Paper = Palette(
    dark = false,
    canvas = Color(0xFFF2F3F5),
    panel = Color(0xFFFFFFFF),
    panelRaised = Color(0xFFF7F8FA),
    line = Color(0xFFE1E4E9),
    text = Color(0xFF14171C),
    textMuted = Color(0xFF59616D),
    textFaint = Color(0xFF8D949F),
    accent = Color(0xFF1764F2),
    accentSoft = Color(0x1A1764F2),
    onAccent = Color(0xFFFFFFFF),
    ok = Color(0xFF1764F2),
    partial = Color(0xFFB77B0A),
    untested = Color(0xFF7A818C),
    failed = Color(0xFFD23B30),
)

val LocalPalette = staticCompositionLocalOf { Graphite }

object Type {
    val mono = FontFamily.Monospace
    val display = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.6).sp, lineHeight = 40.sp)
    val title = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp, lineHeight = 28.sp)
    val heading = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, lineHeight = 22.sp)
    val body = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Normal, lineHeight = 20.sp)
    val small = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Normal, lineHeight = 16.sp)
    val label = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.9.sp, lineHeight = 14.sp)
    val metric = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 26.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.5).sp)
    val code = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 17.sp)
}

@Composable
fun AppTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val p = if (dark) Graphite else Paper
    val scheme = if (dark) darkColorScheme(
        primary = p.accent, onPrimary = p.onAccent, background = p.canvas, surface = p.panel,
        onSurface = p.text, onBackground = p.text, surfaceVariant = p.panelRaised, outline = p.line, error = p.failed,
    ) else lightColorScheme(
        primary = p.accent, onPrimary = p.onAccent, background = p.canvas, surface = p.panel,
        onSurface = p.text, onBackground = p.text, surfaceVariant = p.panelRaised, outline = p.line, error = p.failed,
    )
    CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(colorScheme = scheme, typography = Typography(), content = content)
    }
}
