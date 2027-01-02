package com.handhero.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handhero.engine.BeatView
import com.handhero.engine.Ink
import com.handhero.engine.Notation
import com.handhero.engine.RowView
import com.handhero.engine.Segment
import com.handhero.engine.Shape

/**
 * Two lines of music: the one being played and the one after it. They take turns, so nothing
 * moves while it is being read: when the top line ends the eye goes down, and the top one
 * already shows what follows. [beat] is where the playing is, [stroke] the note in that beat.
 */
@Composable
fun NotationPair(segments: List<Segment>, beat: Int, stroke: Int?) {
    val rows = remember(segments) { Notation.rows(segments) }
    val now = rows.indexOfLast { it.start <= beat }.coerceAtLeast(0)
    val top = if (now % 2 == 0) now else now + 1
    val bottom = if (now % 2 == 0) now + 1 else now
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (i in listOf(top, bottom)) NotationRow(segments, rows.getOrNull(i), if (i == now) beat - rows[now].start else null, stroke, dim = i != now)
    }
}

/** One line; empty when the block has no more music. */
@Composable
fun NotationRow(segments: List<Segment>, row: RowView?, beat: Int? = null, stroke: Int? = null, dim: Boolean = false) {
    val measurer = rememberTextMeasurer(cacheSize = 32)
    val beats = remember(segments, row) { row?.let { Notation.beats(segments, it) }.orEmpty() }
    val spoken = remember(beats) { beats.joinToString(", ") { "${it.segment.sub.title} ${it.hands.toList().joinToString(" ")}" } }
    Canvas(Modifier.fillMaxWidth().height(Notation.HEIGHT.dp).alpha(if (dim) 0.55f else 1f).semantics { contentDescription = spoken }) {
        if (beats.isNotEmpty()) drawRow(beats, beat, stroke, measurer)
    }
}

private fun ink(i: Ink): Color = when (i) {
    Ink.STAFF -> C.lineStrong
    Ink.NOTE -> C.text
    Ink.RIGHT -> C.speed
    Ink.LEFT -> C.left
    Ink.BOTH -> C.warm
    Ink.LABEL -> C.muted
}

private fun DrawScope.drawRow(beats: List<BeatView>, beat: Int?, stroke: Int?, measurer: TextMeasurer) {
    val width = size.width.toDp().value
    fun p(x: Float, y: Float) = Offset(x.dp.toPx(), y.dp.toPx())
    if (beat != null && beat in beats.indices) drawRoundRect(
        Color.White.copy(alpha = 0.10f),
        p(Notation.beatX(beat, width, beats.size), 11f),
        Size(Notation.beatWidth(width, beats.size).dp.toPx(), (Notation.HEIGHT - 11f).dp.toPx()),
        CornerRadius(6.dp.toPx()),
    )
    for (h in Notation.layout(beats, width)) when (h) {
        is Shape.Line -> drawLine(ink(h.ink), p(h.x1, h.y1), p(h.x2, h.y2), h.width.dp.toPx())
        is Shape.Box -> drawRect(C.text, p(h.x, h.y), Size(h.w.dp.toPx(), h.h.dp.toPx()))
        is Shape.Head -> rotate(-18f, p(h.x, h.y)) {
            val on = h.beat == beat && h.stroke == stroke
            val grow = if (on) 1.25f else 1f
            drawOval(if (on) Color.White else ink(h.ink), p(h.x - h.w * grow / 2, h.y - h.h * grow / 2), Size((h.w * grow).dp.toPx(), (h.h * grow).dp.toPx()))
        }
        is Shape.Text -> {
            // Fixed to the drawing: the system's font size would push the letters into each other.
            val t = measurer.measure(h.text, hud((h.size / fontScale).sp, color = ink(h.ink)))
            drawText(t, topLeft = p(h.x, h.y) - if (h.centred) Offset(t.size.width / 2f, 0f) else Offset.Zero)
        }
    }
}
