package com.handhero.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.ceil
import com.handhero.data.AppData
import com.handhero.engine.Block
import com.handhero.engine.Motion
import com.handhero.engine.Notation
import com.handhero.engine.Phrase
import com.handhero.engine.Position
import com.handhero.engine.Rating
import com.handhero.engine.Segment
import com.handhero.engine.TestItem
import com.handhero.session.LiveSession
import com.handhero.session.Phase
import com.handhero.session.SessionController
import com.handhero.session.SessionService.Companion.clock

@Composable
fun PlayerScreen(s: LiveSession, session: SessionController, data: AppData) {
    if (s.phase == Phase.DONE) return SummaryScreen(s, session, data)
    var closing by remember { mutableStateOf(false) }
    var muted by remember { mutableStateOf(session.metronome.muted) }
    val color = s.plan?.kind?.color() ?: C.speed
    fun close() {
        if (!s.paused && s.phase == Phase.PLAY) session.togglePause()
        closing = true
    }
    BackHandler { close() }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconTap(Icons.close, "Stop") { close() }
                Text(
                    s.plan?.let { "${it.kind.title} · ${s.index + 1} of ${it.blocks.size}" } ?: "Test · ${(s.test?.index ?: 0) + 1} of ${TestItem.entries.size}",
                    color = C.muted, fontSize = 15.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
                )
                IconTap(if (muted) Icons.mute else Icons.sound, if (muted) "Sound on" else "Mute") { muted = !muted; session.setMuted(muted) }
            }
            if (s.plan != null) ProgressBar(s.fraction, color)
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                when (s.phase) {
                    Phase.READY -> Ready(s)
                    Phase.PLAY -> if (s.block.hasClick) Clicked(s, session, color) else Free(s, color)
                    Phase.CHANGE -> Change(s, session, color)
                    else -> Ask(s, session)
                }
            }
            when (s.phase) {
                Phase.READY -> PrimaryButton("Start", session::ready, color = color, height = 68.dp)
                Phase.PLAY -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PrimaryButton(if (s.paused) "Resume" else "Pause", session::togglePause, Modifier.weight(2f), color = if (s.paused) color else C.textSoft, height = 68.dp)
                    GhostButton("Skip", session::skip, Modifier.weight(1f), height = 68.dp)
                }
                Phase.CHANGE -> if (s.needsRating) GhostButton("Go on without rating", session::skip, Modifier.fillMaxWidth())
                else Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PrimaryButton("Go now", session::ready, Modifier.weight(2f), color = color, height = 68.dp)
                    GhostButton(if (s.paused) "Resume" else "Hold", session::togglePause, Modifier.weight(1f), height = 68.dp)
                }
                else -> Unit
            }
        }
        if (closing) Modal({ closing = false }) {
            Hud("Stop here?", 28.sp)
            if (s.plan != null) {
                Body("What you played is saved. An unfinished session never raises a tempo.")
                PrimaryButton("Stop and save", { closing = false; session.finish(pain = false) })
                GhostButton("Stop: something hurts", { closing = false; session.finish(pain = true) }, Modifier.fillMaxWidth(), color = C.bad, border = C.bad)
                GhostButton("Throw this session away", { closing = false; session.discard() }, Modifier.fillMaxWidth(), color = C.muted)
            } else {
                Body("The test isn't saved until its last step.")
                PrimaryButton("Stop the test", { closing = false; session.finish(pain = false) })
            }
            GhostButton("Keep playing", { closing = false }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun IconTap(icon: ImageVector, label: String, onClick: () -> Unit) =
    Box(Modifier.size(48.dp).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = label, tint = C.textSoft, modifier = Modifier.size(24.dp))
    }

@Composable
private fun GearLine(b: Block) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.surface).padding(14.dp)) {
        Text(b.gear.title, color = C.left, fontSize = 18.sp)
    }
}

@Composable
private fun ColumnScope.Ready(s: LiveSession) {
    Gap(12.dp)
    Hud(s.block.title, 40.sp)
    if (s.block.hasClick) Hud("${s.block.bpm} BPM", 30.sp, C.textSoft)
    GearLine(s.block)
    FirstLine(s.block)
    Body(s.block.tip, size = 17.sp)
    if (s.test != null) Body(
        if (s.test.item == TestItem.STAMINA) "Five minutes at ${s.block.bpm}. Then you say how it went."
        else "Eight bars. If they were clean and relaxed, it goes up by 10. It ends at the first tempo that isn't.",
        color = C.muted, size = 15.sp,
    )
}

/** Where the audio is: read on every frame, renewed on every stroke. */
@Composable
private fun rememberPosition(session: SessionController, segments: List<Segment>): Position? {
    var p by remember(segments) { mutableStateOf<Position?>(null) }
    LaunchedEffect(segments) {
        while (true) withFrameNanos {
            val at = session.metronome.position()
            val per = at?.let { segments.getOrNull(it.segment)?.sub?.perBeat }
            p = if (at == null || per == null) null else Position(at.segment, at.stroke(segments[at.segment]) / per.toDouble())
        }
    }
    return p
}

@Composable
private fun ColumnScope.Clicked(s: LiveSession, session: SessionController, color: Color) {
    val segments = s.block.segments
    val phrases = remember(segments) { Phrase.of(segments) }
    val live = rememberPosition(session, segments)
    // Paused or counting in: show where it will start again.
    val at = live ?: startPosition(s)
    val seg = segments[at.segment.coerceIn(segments.indices)]
    val phrase = phrases.last { it.first <= at.segment }
    val following = phrases.getOrNull(phrases.indexOf(phrase) + 1)
    val beat = phrase.startBeat + (at.segment - phrase.first) * phrase.each + at.beatInSegment
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(s.block.title, color = C.textSoft, fontSize = 16.sp)
            Row(verticalAlignment = Alignment.Bottom) {
                Hud("${s.block.bpm}", 58.sp)
                Text(" BPM", color = C.muted, fontSize = 15.sp, modifier = Modifier.padding(bottom = 10.dp))
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Hud(clock(s.leftMs), 34.sp, C.textSoft)
            Text(if (s.paused) "paused" else if (s.countingIn) "count-in" else "left", color = if (s.countingIn) C.endurance else C.muted, fontSize = 14.sp)
        }
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.surface).padding(horizontal = 10.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // In quick groups the heading names the whole pattern and stays put.
        if (phrase.quick) {
            Hud("${phrase.length} each", 32.sp, color)
            Text(phrase.description, color = C.text, fontSize = 18.sp)
        } else {
            Hud(seg.hands, 32.sp, color)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(seg.sub.title, C.textSoft, size = 18.sp)
                Chip(seg.motion.title, motionColor(seg.motion), size = 18.sp)
            }
        }
        NotationPair(segments, beat.toInt(), live?.let { it.stroke(seg) % seg.sub.perBeat })
        val left = if (phrase.quick) phrase.endBeat - beat else seg.beats - at.beatInSegment
        Row(verticalAlignment = Alignment.Bottom) {
            Hud("${ceil(left / 4).toInt().coerceAtLeast(1)}", 40.sp)
            Text(if (phrase.quick) " bars to the next groups" else " bars to the change", color = C.muted, fontSize = 15.sp, modifier = Modifier.padding(bottom = 8.dp))
        }
    }
    val next = segments.getOrNull(at.segment + 1)
    val then = when {
        phrase.quick || at.segment == phrase.first + phrase.count - 1 -> following?.let { p -> "${p.length} each" + if (p.description.isNotBlank() && p.pattern.size in 2..4) ", ${p.description.lowercase()}" else "" }
        else -> next?.let { "${it.hands}, ${it.sub.title}, ${it.motion.title.lowercase()}" }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("Then ", color = C.muted, fontSize = 16.sp)
        Text(then ?: s.next?.title ?: "the end", color = C.text, fontSize = 16.sp)
    }
    Body(s.block.tip, color = C.muted, size = 15.sp)
}

/** The first line of a block, to read before it starts. */
@Composable
private fun FirstLine(b: Block) {
    if (!b.hasClick) return
    val rows = remember(b) { Notation.rows(b.segments) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("It starts like this", color = C.muted, fontSize = 13.sp)
        NotationRow(b.segments, rows.firstOrNull())
    }
}

private fun startPosition(s: LiveSession): Position {
    var beat = s.elapsedMs * s.block.bpm / 60_000.0
    s.block.segments.forEachIndexed { i, seg ->
        if (beat < seg.beats) return Position(i, beat)
        beat -= seg.beats
    }
    return Position(s.block.segments.lastIndex, 0.0)
}

private fun motionColor(m: Motion): Color = when (m) {
    Motion.WRIST -> C.speedSoft
    Motion.OPEN_CLOSE -> C.left
    Motion.SPLIT -> C.warm
}

@Composable
private fun ColumnScope.Free(s: LiveSession, color: Color) {
    val i = s.cueIndex.coerceAtLeast(0)
    val cue = s.block.cues[i]
    val end = (s.block.cues.getOrNull(i + 1)?.atSec ?: s.block.freeSeconds) * 1000L
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(s.block.title, color = C.textSoft, fontSize = 16.sp)
            Text(s.block.gear.title, color = C.left, fontSize = 15.sp)
        }
        Hud(clock(s.leftMs), 34.sp, C.textSoft)
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.surface).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Hud(cue.title, 40.sp, color)
        Body(cue.text, size = 18.sp, color = C.text)
        Hud(clock((end - s.elapsedMs).coerceAtLeast(0)), 48.sp)
        ProgressBar((s.elapsedMs - cue.atSec * 1000f) / (end - cue.atSec * 1000f), color)
    }
    s.block.cues.getOrNull(i + 1)?.let { Body("Then: ${it.title}", size = 16.sp) }
    Body(s.block.tip, color = C.muted, size = 15.sp)
}

@Composable
private fun ColumnScope.Change(s: LiveSession, session: SessionController, color: Color) {
    if (s.block.rated) {
        Hud("How was ${s.block.bpm}?", 32.sp)
        ToggleRow("I got tense", "Forearms, shoulders or neck. Choose it before rating.", s.tense, session::setTense)
        ChoiceRow(Rating.entries.map { Triple(it.title, it.color(), s.results[s.index]?.rating == it) }, { session.rate(Rating.entries[it]) }, height = 72.dp)
    }
    val n = s.next ?: return
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.surface).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Next", color = C.muted, fontSize = 15.sp, modifier = Modifier.weight(1f))
            Hud(if (s.held) "waiting" else clock(s.leftMs), 26.sp, if (s.held) C.endurance else C.textSoft)
        }
        Hud(n.title + if (n.hasClick) "  ${n.bpm}" else "", 32.sp, color)
        Text(n.gear.title, color = if (n.gear != s.block.gear) C.left else C.muted, fontSize = 18.sp)
        if (n.gear != s.block.gear) Text("Change your gear", color = C.left, fontSize = 15.sp)
        FirstLine(n)
        Body(n.tip, size = 16.sp)
    }
}

@Composable
private fun ColumnScope.Ask(s: LiveSession, session: SessionController) {
    Gap(12.dp)
    Text("${s.block.title} · ${s.block.bpm} BPM", color = C.textSoft, fontSize = 17.sp)
    if (s.test?.item == TestItem.STAMINA) {
        Hud("How were the five minutes?", 36.sp)
        Body("Clean: 16ths all the way. Shaky: you had to slow down once or twice. Broken: more than that.", size = 16.sp)
        ChoiceRow(Rating.entries.map { Triple(it.title, it.color(), false) }, { session.rate(Rating.entries[it]) }, height = 84.dp)
    } else {
        Hud("Clean and relaxed?", 40.sp)
        Body("All strokes equally loud, evenly spaced, no tension.", size = 16.sp)
        ChoiceRow(
            listOf(Triple("Yes", C.hybrid, false), Triple("No", C.bad, false)),
            { session.rate(if (it == 0) Rating.CLEAN else Rating.BROKEN) }, height = 96.dp,
        )
    }
}

@Composable
private fun SummaryScreen(s: LiveSession, session: SessionController, data: AppData) {
    BackHandler { session.dismiss() }
    if (s.plan == null) Page("Test done", "These are your starting tempos.") {
        data.tests.lastOrNull()?.let { t -> Card { TestRows(null, t.result) } }
        data.test.weakSticking?.let { Body("${if (it == "RRLL") "Doubles" else "Paradiddles"} are below 180: one tempo of the Pyramid session goes to them.") }
        PrimaryButton("Done", session::dismiss)
    } else Page(if (s.pain) "Stopped" else if (s.blocksDone >= s.plan.blocks.size) "Done" else "Saved", s.plan.kind.title) {
        if (s.pain) Card(border = C.bad) {
            Body("No tempo goes up after this one. Rest your hands. If the pain comes back or stays, see a doctor or a physiotherapist before you go on.", size = 16.sp, color = C.text)
        }
        val rated = s.plan.blocks.withIndex().filter { it.value.rated }
        if (rated.isNotEmpty()) Card {
            rated.forEach { (i, b) ->
                val r = s.results[i]
                val now = data.progress.bpm[data.progress.key(b.track!!, b.gear)] ?: b.bpm
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Hud("${b.bpm}", 26.sp, modifier = Modifier.weight(1f))
                    Text(r?.let { it.rating.title + if (it.tense) ", tense" else "" } ?: "Not rated", color = r?.rating?.color() ?: C.muted, fontSize = 16.sp, modifier = Modifier.weight(2f))
                    Text(if (now > b.bpm) "next $now ↑" else if (now < b.bpm) "next $now ↓" else "same", color = if (now > b.bpm) C.hybrid else if (now < b.bpm) C.bad else C.muted, fontSize = 15.sp)
                }
            }
            Body("Two sessions in a row all clean and relaxed raise every tempo.", color = C.muted, size = 14.sp)
        }
        PrimaryButton("Done", session::dismiss)
    }
}
