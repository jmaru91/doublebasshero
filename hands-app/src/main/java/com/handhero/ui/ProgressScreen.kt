package com.handhero.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handhero.data.AppData
import com.handhero.data.SessionLog
import com.handhero.engine.Kind
import com.handhero.engine.Rating
import com.handhero.engine.TestResult
import java.time.LocalDate

@Composable
fun ProgressScreen(data: AppData) = Page("Progress") {
    if (data.tests.isNotEmpty()) Card {
        val first = data.tests.first()
        val last = data.tests.last()
        Label(if (first === last) "Test, ${day(first.date)}" else "Test, ${day(first.date)} to ${day(last.date)}")
        TestRows(first.result.takeIf { first !== last }, last.result)
    }
    if (data.history.none { !it.light && it.blocks.isNotEmpty() }) {
        Card { Body("Your tempos show up here after the first session.") }
    } else Kind.entries.forEach { k ->
        // Phase 2 plays other exercises, at other clicks: a line of its own.
        listOf(1, 2).forEach { ph ->
            val logs = data.history.filter { it.kind == k && it.phase == ph && !it.light && it.blocks.isNotEmpty() }
            if (logs.isNotEmpty()) TempoCard(k, ph, logs)
        }
    }
    val recent = data.history.asReversed().take(12)
    if (recent.isNotEmpty()) Card {
        Label("Sessions")
        recent.forEach { h ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Tile(h.kind.name, h.kind.color(), C.ink, 38.dp, 28.dp, size = 16.sp)
                HGap(10.dp)
                Column(Modifier.weight(1f)) {
                    Text(day(h.date), color = C.text, fontSize = 15.sp)
                    Text(if (h.pain) "Stopped for pain" else if (h.light) "Light week" else if (h.complete) "Complete" else "Partial", color = if (h.pain) C.bad else C.muted, fontSize = 13.sp)
                }
                Row {
                    h.blocks.forEach { b -> b.rating?.let { Column(Modifier.padding(start = 5.dp)) { Dot(it.color(), 13.dp, ring = b.tense) } } }
                }
            }
        }
        if (recent.any { h -> h.blocks.any { it.rating != null && it.tense } }) Body("An empty circle means you got tense at that tempo.", color = C.muted, size = 13.sp)
    }
}

private fun day(epoch: Long): String = LocalDate.ofEpochDay(epoch).short()

@Composable
private fun TempoCard(kind: Kind, phase: Int, logs: List<SessionLog>) = Card {
    val name = logs.last().blocks.last().title
    // The fastest tempo played clean each time; nothing clean that day leaves a gap.
    val points = logs.map { l -> l.blocks.filter { it.rating == Rating.CLEAN && !it.tense }.maxOfOrNull { it.bpm } }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Hud(kind.title, 24.sp, kind.color())
            Body(name, color = C.muted, size = 13.sp)
        }
        points.lastOrNull { it != null }?.let { Hud("$it", 34.sp) }
    }
    val known = points.filterNotNull()
    if (known.size >= 2) {
        Lines(points, kind.color(), Modifier.fillMaxWidth().height(96.dp))
        Row(Modifier.fillMaxWidth()) {
            Text(day(logs.first().date), color = C.muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Text("${known.min()}–${known.max()} BPM", color = C.muted, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            Text(day(logs.last().date), color = C.muted, fontSize = 13.sp, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        }
    }
    Body(if (known.isEmpty()) "No tempo clean and relaxed yet." else "Fastest tempo per session, clean and relaxed.", color = C.muted, size = 13.sp)
}

@Composable
private fun Lines(points: List<Int?>, color: Color, modifier: Modifier) = Canvas(modifier) {
    val known = points.filterNotNull()
    val lo = known.min() - 5f
    val hi = known.max() + 5f
    fun at(i: Int, v: Int) = Offset(
        8.dp.toPx() + (size.width - 16.dp.toPx()) * i / (points.size - 1).coerceAtLeast(1),
        size.height * (1 - (v - lo) / (hi - lo)),
    )
    drawLine(C.line, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
    val dots = points.mapIndexedNotNull { i, v -> v?.let { at(i, it) } }
    dots.zipWithNext { a, b -> drawLine(color, a, b, 2.5.dp.toPx(), StrokeCap.Round) }
    dots.forEach { drawCircle(color, 4.dp.toPx(), it) }
}

@Composable
fun TestRows(before: TestResult?, now: TestResult) {
    val rows = listOf<Pair<String, (TestResult) -> Int>>(
        "Singles" to { it.singles }, "Doubles" to { it.doubles }, "Paradiddles" to { it.paradiddle },
        "Right, wrist" to { it.rightWrist }, "Left, wrist" to { it.leftWrist },
        "Right, open / close" to { it.rightOpenClose }, "Left, open / close" to { it.leftOpenClose },
    )
    rows.forEach { (name, f) ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(name, color = C.textSoft, fontSize = 15.sp, modifier = Modifier.weight(1f))
            if (before != null) {
                val d = f(now) - f(before)
                Text(if (d > 0) "+$d" else "$d", color = if (d > 0) C.hybrid else if (d < 0) C.bad else C.muted, fontSize = 15.sp, modifier = Modifier.padding(end = 12.dp))
            }
            Hud("${f(now)}", 24.sp)
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("Five minutes at 130", color = C.textSoft, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Text(now.stamina.title, color = now.stamina.color(), fontSize = 16.sp)
    }
}
