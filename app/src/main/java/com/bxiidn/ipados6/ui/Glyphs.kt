package com.bxiidn.ipados6.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** The app's own line icons, drawn on a 24-unit grid with one stroke weight. */
object Glyphs {

    private fun glyph(name: String, block: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round, pathBuilder = block,
            )
        }.build()

    private fun PathBuilder.rrect(l: Float, t: Float, r: Float, b: Float, rad: Float) {
        moveTo(l + rad, t)
        lineTo(r - rad, t)
        arcTo(rad, rad, 0f, false, true, r, t + rad)
        lineTo(r, b - rad)
        arcTo(rad, rad, 0f, false, true, r - rad, b)
        lineTo(l + rad, b)
        arcTo(rad, rad, 0f, false, true, l, b - rad)
        lineTo(l, t + rad)
        arcTo(rad, rad, 0f, false, true, l + rad, t)
        close()
    }

    private fun PathBuilder.circle(cx: Float, cy: Float, r: Float) {
        moveTo(cx - r, cy)
        arcTo(r, r, 0f, true, true, cx + r, cy)
        arcTo(r, r, 0f, true, true, cx - r, cy)
        close()
    }

    private fun PathBuilder.line(x1: Float, y1: Float, x2: Float, y2: Float) {
        moveTo(x1, y1)
        lineTo(x2, y2)
    }

    /** A landscape tablet with a main pane and a narrow side pane. */
    val Dashboard = glyph("dashboard") {
        rrect(2.5f, 5f, 21.5f, 19f, 2.5f)
        line(15f, 8f, 15f, 16f)
        line(5.5f, 8f, 12f, 8f)
    }
    val Installed = glyph("installed") {
        rrect(4f, 4f, 20f, 9f, 1.5f)
        rrect(4f, 11.5f, 20f, 16.5f, 1.5f)
        line(6.5f, 20f, 17.5f, 20f)
        line(7f, 6.5f, 7.01f, 6.5f)
        line(7f, 14f, 7.01f, 14f)
    }
    val Catalog = glyph("catalog") {
        rrect(3.5f, 4f, 20.5f, 8.5f, 1.2f)
        moveTo(5f, 8.5f); lineTo(5f, 18.5f)
        arcTo(1.5f, 1.5f, 0f, false, false, 6.5f, 20f)
        lineTo(17.5f, 20f)
        arcTo(1.5f, 1.5f, 0f, false, false, 19f, 18.5f)
        lineTo(19f, 8.5f)
        line(10f, 12.5f, 14f, 12.5f)
    }
    val Download = glyph("download") {
        line(12f, 3.5f, 12f, 14.5f)
        moveTo(7.5f, 10f); lineTo(12f, 14.5f); lineTo(16.5f, 10f)
        moveTo(4f, 15.5f); lineTo(4f, 18.5f)
        arcTo(1.5f, 1.5f, 0f, false, false, 5.5f, 20f)
        lineTo(18.5f, 20f)
        arcTo(1.5f, 1.5f, 0f, false, false, 20f, 18.5f)
        lineTo(20f, 15.5f)
    }
    val Chip = glyph("chip") {
        rrect(6.5f, 6.5f, 17.5f, 17.5f, 1.8f)
        rrect(9.5f, 9.5f, 14.5f, 14.5f, 0.8f)
        line(9.5f, 3f, 9.5f, 6.5f); line(14.5f, 3f, 14.5f, 6.5f)
        line(9.5f, 17.5f, 9.5f, 21f); line(14.5f, 17.5f, 14.5f, 21f)
        line(3f, 9.5f, 6.5f, 9.5f); line(3f, 14.5f, 6.5f, 14.5f)
        line(17.5f, 9.5f, 21f, 9.5f); line(17.5f, 14.5f, 21f, 14.5f)
    }
    val Pulse = glyph("pulse") {
        moveTo(2.5f, 12.5f); lineTo(6.5f, 12.5f); lineTo(9f, 6f); lineTo(13f, 18.5f); lineTo(15.5f, 10.5f); lineTo(17f, 12.5f); lineTo(21.5f, 12.5f)
    }
    val Storage = glyph("storage") {
        rrect(3.5f, 5f, 20.5f, 11f, 1.8f)
        rrect(3.5f, 13f, 20.5f, 19f, 1.8f)
        line(16.5f, 8f, 17.5f, 8f)
        line(16.5f, 16f, 17.5f, 16f)
    }
    val Gpu = glyph("gpu") {
        rrect(2.5f, 6f, 21.5f, 17f, 2f)
        circle(9f, 11.5f, 3f)
        line(15f, 9.5f, 18.5f, 9.5f)
        line(15f, 13.5f, 18.5f, 13.5f)
        line(6f, 17f, 6f, 19.5f)
        line(10f, 17f, 10f, 19.5f)
    }
    val Sliders = glyph("sliders") {
        line(4f, 7f, 20f, 7f); line(4f, 12f, 20f, 12f); line(4f, 17f, 20f, 17f)
        circle(9f, 7f, 1.8f); circle(15f, 12f, 1.8f); circle(7f, 17f, 1.8f)
    }
    val Diagnostics = glyph("diagnostics") {
        rrect(5f, 4f, 19f, 20.5f, 2f)
        line(9f, 4f, 9f, 2.8f); line(15f, 4f, 15f, 2.8f)
        moveTo(8.5f, 12f); lineTo(10.8f, 14.3f); lineTo(15.5f, 9.5f)
    }
    val About = glyph("about") {
        circle(12f, 12f, 8.5f)
        line(12f, 11f, 12f, 16f)
        line(12f, 8f, 12.01f, 8f)
    }
    /** A console window with a prompt: the engine and its boot log. */
    val Console = glyph("console") {
        rrect(2.5f, 4.5f, 21.5f, 19.5f, 2.2f)
        moveTo(6.5f, 9.5f); lineTo(9.5f, 12f); lineTo(6.5f, 14.5f)
        line(11.5f, 15f, 16.5f, 15f)
    }
    val Play = glyph("play") {
        moveTo(8f, 5.5f); lineTo(18.5f, 12f); lineTo(8f, 18.5f); close()
    }
    val Stop = glyph("stop") { rrect(6.5f, 6.5f, 17.5f, 17.5f, 1.5f) }
    val Pause = glyph("pause") { line(9f, 6f, 9f, 18f); line(15f, 6f, 15f, 18f) }
    val Refresh = glyph("refresh") {
        moveTo(19.5f, 12f)
        arcTo(7.5f, 7.5f, 0f, true, true, 17.3f, 6.7f)
        moveTo(17.8f, 3.5f); lineTo(17.8f, 7.2f); lineTo(14.1f, 7.2f)
    }
    val Trash = glyph("trash") {
        line(4.5f, 6.5f, 19.5f, 6.5f)
        moveTo(9.5f, 6.5f); lineTo(9.5f, 4f); lineTo(14.5f, 4f); lineTo(14.5f, 6.5f)
        moveTo(6.5f, 6.5f); lineTo(7.5f, 20f); lineTo(16.5f, 20f); lineTo(17.5f, 6.5f)
    }
    val Export = glyph("export") {
        line(12f, 15f, 12f, 3.5f)
        moveTo(7.5f, 8f); lineTo(12f, 3.5f); lineTo(16.5f, 8f)
        moveTo(5f, 12.5f); lineTo(5f, 19f); lineTo(19f, 19f); lineTo(19f, 12.5f)
    }
    val Import = glyph("import") {
        line(12f, 3.5f, 12f, 14f)
        moveTo(7.5f, 9.5f); lineTo(12f, 14f); lineTo(16.5f, 9.5f)
        moveTo(5f, 12.5f); lineTo(5f, 19f); lineTo(19f, 19f); lineTo(19f, 12.5f)
    }
    val Snapshot = glyph("snapshot") {
        rrect(3.5f, 6.5f, 20.5f, 19f, 2f)
        moveTo(8.5f, 6.5f); lineTo(9.8f, 4.5f); lineTo(14.2f, 4.5f); lineTo(15.5f, 6.5f)
        circle(12f, 12.8f, 3.3f)
    }
    val Check = glyph("check") { moveTo(5f, 12.5f); lineTo(9.8f, 17.2f); lineTo(19f, 7.5f) }
    val Close = glyph("close") { line(6f, 6f, 18f, 18f); line(18f, 6f, 6f, 18f) }
    val ChevronRight = glyph("chevron") { moveTo(9.5f, 5.5f); lineTo(16f, 12f); lineTo(9.5f, 18.5f) }
    val Power = glyph("power") {
        line(12f, 3.5f, 12f, 11f)
        moveTo(7.2f, 6.6f)
        arcTo(7.5f, 7.5f, 0f, true, false, 16.8f, 6.6f)
    }
    val Restart = Refresh
    val Reset = glyph("reset") {
        moveTo(4.5f, 12f)
        arcTo(7.5f, 7.5f, 0f, true, false, 6.7f, 6.7f)
        moveTo(6.2f, 3.5f); lineTo(6.2f, 7.2f); lineTo(9.9f, 7.2f)
    }
}
