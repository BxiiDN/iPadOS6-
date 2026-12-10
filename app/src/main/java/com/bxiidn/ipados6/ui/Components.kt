package com.bxiidn.ipados6.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bxiidn.ipados6.core.Status
import com.bxiidn.ipados6.ui.theme.LocalPalette
import com.bxiidn.ipados6.ui.theme.Type

val PanelShape = RoundedCornerShape(14.dp)

@Composable
fun Panel(modifier: Modifier = Modifier, padding: Dp = 18.dp, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current
    Column(
        modifier
            .clip(PanelShape)
            .background(p.panel)
            .border(1.dp, p.line, PanelShape)
            .padding(padding),
        content = content,
    )
}

@Composable
fun PageHeader(title: String, subtitle: String? = null, actions: @Composable RowScope.() -> Unit = {}) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(bottom = 20.dp), verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
            Text(title, style = Type.display, color = p.text)
            if (subtitle != null) Text(subtitle, style = Type.body, color = p.textMuted, modifier = Modifier.padding(top = 4.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), content = actions)
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), style = Type.label, color = LocalPalette.current.textFaint, modifier = modifier.padding(bottom = 10.dp))
}

@Composable
fun StatusChip(status: Status, modifier: Modifier = Modifier, label: String = status.name) {
    val p = LocalPalette.current
    val c = p.status(status)
    Row(
        modifier
            .clip(RoundedCornerShape(6.dp))
            .background(c.copy(alpha = if (p.dark) 0.14f else 0.10f))
            .padding(horizontal = 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(c))
        Spacer(Modifier.width(6.dp))
        Text(label, style = Type.label, color = c)
    }
}

@Composable
fun Metric(label: String, value: String, unit: String = "", modifier: Modifier = Modifier, sub: String? = null) {
    val p = LocalPalette.current
    Column(modifier) {
        Text(label.uppercase(), style = Type.label, color = p.textFaint)
        Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 6.dp)) {
            Text(value, style = Type.metric, color = p.text)
            if (unit.isNotEmpty()) Text(" $unit", style = Type.body, color = p.textMuted, modifier = Modifier.padding(bottom = 3.dp))
        }
        if (sub != null) Text(sub, style = Type.small, color = p.textMuted, modifier = Modifier.padding(top = 2.dp))
    }
}

enum class ButtonKind { Primary, Ghost, Danger }

@Composable
fun ActionButton(
    text: String,
    onClick: () -> Unit,
    icon: ImageVector? = null,
    kind: ButtonKind = ButtonKind.Ghost,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    val (bg, fg, border) = when (kind) {
        ButtonKind.Primary -> Triple(p.accent, p.onAccent, Color.Transparent)
        ButtonKind.Ghost -> Triple(Color.Transparent, p.text, p.line)
        ButtonKind.Danger -> Triple(Color.Transparent, p.failed, p.failed.copy(alpha = 0.45f))
    }
    val alpha = if (enabled) 1f else 0.4f
    Row(
        modifier
            .heightIn(min = 40.dp)
            .clip(shape)
            .background(bg.copy(alpha = bg.alpha * alpha))
            .border(1.dp, border.copy(alpha = border.alpha * alpha), shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = fg.copy(alpha = alpha), modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = Type.body, color = fg.copy(alpha = alpha), maxLines = 1)
    }
}

@Composable
fun IconAction(icon: ImageVector, description: String, onClick: () -> Unit, enabled: Boolean = true, tint: Color? = null) {
    val p = LocalPalette.current
    Box(
        Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(9.dp))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, tint = (tint ?: p.textMuted).copy(alpha = if (enabled) 1f else 0.35f), modifier = Modifier.size(19.dp))
    }
}

@Composable
fun KeyValue(key: String, value: String, mono: Boolean = false) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
        Text(key, style = Type.body, color = p.textMuted, modifier = Modifier.width(190.dp))
        Text(value, style = if (mono) Type.code else Type.body, color = p.text, modifier = Modifier.weight(1f))
    }
}

@Composable
fun Hairline(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(LocalPalette.current.line))
}

@Composable
fun Bar(fraction: Float, modifier: Modifier = Modifier, color: Color? = null, indeterminate: Boolean = false) {
    val p = LocalPalette.current
    val f by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(400), label = "bar")
    Box(modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(p.line)) {
        Box(
            Modifier
                .fillMaxWidth(if (indeterminate) 0.25f else f)
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(color ?: p.accent)
        )
    }
}

/** A compact line of the last readings. Null readings leave gaps; nothing is interpolated. */
@Composable
fun Sparkline(values: List<Float?>, max: Float, modifier: Modifier = Modifier, color: Color? = null) {
    val p = LocalPalette.current
    val c = color ?: p.accent
    Canvas(modifier.fillMaxWidth().height(44.dp)) {
        if (values.size < 2 || max <= 0f) return@Canvas
        val step = size.width / (values.size - 1)
        var path: Path? = null
        values.forEachIndexed { i, v ->
            if (v == null) {
                path?.let { drawPath(it, c, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round)) }
                path = null
            } else {
                val x = i * step
                val y = size.height - (v / max).coerceIn(0f, 1f) * size.height
                val cur = path
                if (cur == null) path = Path().apply { moveTo(x, y) } else cur.lineTo(x, y)
            }
        }
        path?.let { drawPath(it, c, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round)) }
        drawLine(p.line, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
    }
}

@Composable
fun ToggleRow(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(title, style = Type.body, color = p.text)
            Text(detail, style = Type.small, color = p.textMuted)
        }
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = p.accent, checkedThumbColor = p.onAccent, uncheckedTrackColor = p.panelRaised, uncheckedBorderColor = p.line),
        )
    }
}

@Composable
fun <T> Segmented(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Row(modifier.clip(RoundedCornerShape(10.dp)).background(p.panelRaised).border(1.dp, p.line, RoundedCornerShape(10.dp)).padding(3.dp)) {
        options.forEach { (v, label) ->
            val on = v == selected
            val bg by animateColorAsState(if (on) p.panel else Color.Transparent, label = "seg")
            Box(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(bg)
                    .clickable { onSelect(v) }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            ) {
                Text(label, style = Type.small, color = if (on) p.text else p.textMuted)
            }
        }
    }
}

@Composable
fun EmptyState(title: String, detail: String, action: (@Composable () -> Unit)? = null) {
    val p = LocalPalette.current
    Panel(Modifier.fillMaxWidth()) {
        Text(title, style = Type.heading, color = p.text)
        Text(detail, style = Type.body, color = p.textMuted, modifier = Modifier.padding(top = 4.dp, bottom = if (action != null) 14.dp else 0.dp))
        action?.invoke()
    }
}

@Composable
fun CheckRow(title: String, status: Status, detail: String) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.Top) {
        StatusChip(status, Modifier.width(98.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = Type.body, color = p.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(detail, style = Type.small, color = p.textMuted)
        }
    }
}

fun bytes(b: Long): String = when {
    b < 0 -> "?"
    b >= 1L shl 30 -> String.format(java.util.Locale.US, "%.1f GB", b / 1073741824.0)
    b >= 1L shl 20 -> String.format(java.util.Locale.US, "%.0f MB", b / 1048576.0)
    b >= 1L shl 10 -> String.format(java.util.Locale.US, "%.0f KB", b / 1024.0)
    else -> "$b B"
}
