package com.doublebasshero.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.doublebasshero.engine.WarmupExercise

/**
 * A Hand–Foot bar as drum notation on a 5-line staff: one bar of 16ths, kick in the
 * first space and snare in the third, one stem-up voice beamed by beat (two beams),
 * R/L under each note (feet in their colour, hands in white). The 16th being played
 * ([activeCell], 0–15) is highlighted.
 */
@Composable
fun HandFootNotation(ex: WarmupExercise, activeCell: Int?, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val description = (0 until 16).joinToString(" ") { i ->
        when {
            ex.feet[i] != '-' -> "${ex.feet[i]} foot"
            ex.snare[i] != '-' -> "${ex.snare[i]} hand"
            else -> "rest"
        }
    }
    Canvas(modifier.fillMaxWidth().height(120.dp).semantics { contentDescription = description }) {
        drawBar(ex, activeCell, measurer)
    }
}

private fun DrawScope.drawBar(ex: WarmupExercise, activeCell: Int?, measurer: TextMeasurer) {
    val pad = 6.dp.toPx()
    val slotW = (size.width - pad * 2) / 16
    val space = 7.dp.toPx()
    val top = 34.dp.toPx()
    val bottom = top + 4 * space
    val kickY = bottom - space / 2 // first space (F4)
    val snareY = top + 1.5f * space // third space from the bottom (C5)
    val headW = minOf(slotW * 0.62f, 11.dp.toPx())
    val headH = headW * 0.75f
    val stroke = 1.6.dp.toPx()
    val stemTop = 8.dp.toPx()
    val beamH = 3.5.dp.toPx()
    val ink = C.text.copy(alpha = 0.85f)

    for (l in 0 until 5) {
        val y = top + l * space
        drawLine(C.lineStrong, Offset(pad, y), Offset(size.width - pad, y), 1.dp.toPx())
    }
    listOf(pad, size.width - pad).forEach { x -> drawLine(C.dim, Offset(x, top), Offset(x, bottom), 1.2.dp.toPx()) }

    fun cx(i: Int) = pad + (i + 0.5f) * slotW
    fun stemX(i: Int) = cx(i) + headW / 2 - stroke / 2

    for (i in 0 until 16) {
        val active = activeCell == i
        if (active) {
            drawRoundRect(
                Color.White.copy(alpha = 0.14f),
                topLeft = Offset(pad + i * slotW + 1.dp.toPx(), 2.dp.toPx()),
                size = Size(slotW - 2.dp.toPx(), size.height - 4.dp.toPx()),
                cornerRadius = CornerRadius(6.dp.toPx()),
            )
        }
        val foot = ex.feet[i]
        val hand = ex.snare[i]
        val (letter, y, base) = when {
            foot != '-' -> Triple(foot, kickY, if (foot == 'R') C.speed else C.left)
            hand != '-' -> Triple(hand, snareY, C.textSoft)
            else -> continue
        }
        val color = if (active) Color.White else base
        drawOval(color, topLeft = Offset(cx(i) - headW / 2, y - headH / 2), size = Size(headW, headH))
        drawLine(color, Offset(stemX(i), y), Offset(stemX(i), stemTop), stroke)
        val label = measurer.measure("$letter", hud(13.sp, color = color))
        drawText(label, topLeft = Offset(cx(i) - label.size.width / 2f, bottom + 8.dp.toPx()))
    }

    // Two beams per beat: four 16ths.
    for (beat in 0 until 4) {
        val a = beat * 4
        val b = a + 3
        listOf(0f, beamH + 2.dp.toPx()).forEach { dy ->
            drawRect(ink, Offset(stemX(a) - stroke / 2, stemTop + dy), Size(stemX(b) - stemX(a) + stroke, beamH))
        }
    }
}
