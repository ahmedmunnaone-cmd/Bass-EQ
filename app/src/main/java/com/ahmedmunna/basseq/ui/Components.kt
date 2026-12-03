package com.ahmedmunna.basseq.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.round
import kotlin.math.sin

private fun snap(v: Float): Float {
    val r = round(v * 2f) / 2f
    return if (kotlin.math.abs(r) < 0.4f) 0f else r
}

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Surface1)
            .padding(14.dp),
        content = content
    )
}

@Composable
fun SectionLabel(text: String) {
    Text(
        text, color = TextDim, fontSize = 11.sp, fontWeight = FontWeight.Bold,
        letterSpacing = 1.5.sp, modifier = Modifier.padding(bottom = 8.dp)
    )
}

@Composable
fun accentSwitchColors(): SwitchColors = SwitchDefaults.colors(
    checkedTrackColor = Accent,
    checkedThumbColor = Color.White,
    uncheckedTrackColor = Surface2,
    uncheckedThumbColor = TextDim,
    uncheckedBorderColor = TextDim,
)

@Composable
fun ToggleRow(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 14.sp)
            Text(sub, color = TextDim, fontSize = 11.sp)
        }
        Switch(checked = checked, onCheckedChange = onChange, colors = accentSwitchColors())
    }
}

@Composable
fun PresetChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) Accent else Surface2)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(
            text,
            color = if (selected) Color.Black else Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

/** Poweramp-style vertical fader. Touch anywhere on it, or drag. */
@Composable
fun VerticalSlider(
    value: Float,
    min: Float,
    max: Float,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cb by rememberUpdatedState(onChange)
    Canvas(
        modifier = modifier
            .width(34.dp)
            .pointerInput(min, max) {
                val pad = 14.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown()
                    fun toValue(y: Float): Float {
                        val t = ((y - pad) / (size.height - 2 * pad)).coerceIn(0f, 1f)
                        return max - t * (max - min)
                    }
                    cb(snap(toValue(down.position.y)))
                    down.consume()
                    do {
                        val event = awaitPointerEvent()
                        event.changes.forEach { c ->
                            if (c.positionChanged()) {
                                cb(snap(toValue(c.position.y)))
                                c.consume()
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
    ) {
        val pad = 14.dp.toPx()
        val cx = size.width / 2f
        val top = pad
        val bottom = size.height - pad
        fun yOf(v: Float) = top + (max - v) / (max - min) * (bottom - top)

        val track = 4.dp.toPx()
        drawLine(Color(0xFF2E3037), Offset(cx, top), Offset(cx, bottom), track, StrokeCap.Round)

        val y = yOf(value)
        val y0 = yOf(if (min < 0f) 0f else min)
        drawLine(Accent, Offset(cx, y0), Offset(cx, y), track, StrokeCap.Round)
        drawLine(
            Color(0xFF5A5F6A),
            Offset(cx - 9.dp.toPx(), y0), Offset(cx + 9.dp.toPx(), y0), 1.5.dp.toPx()
        )
        drawCircle(Color.White, 9.dp.toPx(), Offset(cx, y))
        drawCircle(Accent, 4.5.dp.toPx(), Offset(cx, y))
    }
}

/** Rotary knob: drag up/down to change. */
@Composable
fun Knob(
    label: String,
    value: Float,
    min: Float,
    max: Float,
    display: String,
    bipolar: Boolean = false,
    onChange: (Float) -> Unit,
) {
    val cur by rememberUpdatedState(value)
    val cb by rememberUpdatedState(onChange)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(
            Modifier
                .size(78.dp)
                .pointerInput(min, max) {
                    detectVerticalDragGestures { change, dy ->
                        change.consume()
                        val range = max - min
                        cb((cur - dy / 260f * range).coerceIn(min, max))
                    }
                }
        ) {
            val stroke = 7.dp.toPx()
            val arcSize = Size(size.width - 2 * stroke, size.height - 2 * stroke)
            val topLeft = Offset(stroke, stroke)
            val style = Stroke(stroke, cap = StrokeCap.Round)
            drawArc(Color(0xFF2E3037), 135f, 270f, false, topLeft, arcSize, style = style)
            val frac = ((value - min) / (max - min)).coerceIn(0f, 1f)
            if (bipolar) {
                // Arc grows from the 12 o'clock centre in either direction.
                if (frac != 0.5f) drawArc(Accent, 270f, 270f * (frac - 0.5f), false, topLeft, arcSize, style = style)
            } else if (frac > 0f) {
                drawArc(Accent, 135f, 270f * frac, false, topLeft, arcSize, style = style)
            }

            val c = Offset(size.width / 2f, size.height / 2f)
            val r = arcSize.width / 2f
            drawCircle(Surface2, r * 0.72f, c)
            val ang = Math.toRadians((135f + 270f * frac).toDouble())
            val dx = cos(ang).toFloat()
            val dyy = sin(ang).toFloat()
            drawLine(
                Color.White,
                Offset(c.x + dx * r * 0.30f, c.y + dyy * r * 0.30f),
                Offset(c.x + dx * r * 0.64f, c.y + dyy * r * 0.64f),
                3.dp.toPx(), StrokeCap.Round
            )
        }
        Text(display, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Text(label, color = TextDim, fontSize = 10.sp, letterSpacing = 1.sp)
    }
}
