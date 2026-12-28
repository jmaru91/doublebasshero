package com.doublebasshero.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.doublebasshero.engine.BarKind
import com.doublebasshero.engine.CapStages
import com.doublebasshero.engine.DayType
import com.doublebasshero.engine.Figures
import com.doublebasshero.engine.Foot
import com.doublebasshero.engine.FormRating
import com.doublebasshero.engine.Levels
import com.doublebasshero.engine.Ramp
import com.doublebasshero.engine.RestKind
import com.doublebasshero.engine.Rests
import com.doublebasshero.engine.SessionRunner
import com.doublebasshero.engine.Step
import com.doublebasshero.engine.Warmup
import com.doublebasshero.engine.WarmupExercise
import com.doublebasshero.engine.WarmupKind
import com.doublebasshero.session.LiveSession
import com.doublebasshero.session.Outcome

fun mmss(sec: Long) = "${sec / 60}:${"%02d".format(sec % 60)}"

@Composable
fun PlayerScreen(vm: AppViewModel) {
    val live by vm.live.collectAsState()
    val s = live ?: return
    when (s.outcome) {
        Outcome.BENCHMARK -> BenchmarkResult(vm, s)
        Outcome.COMPLETE, Outcome.PARTIAL -> Summary(vm, s)
        null -> Running(vm, s)
    }
}

@Composable
private fun Running(vm: AppViewModel, s: LiveSession) {
    var confirmClose by remember { mutableStateOf(false) }
    val c = vm.controller
    // Beat position straight from the audio clock, refreshed every frame.
    var pos by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var sixteenth by remember { mutableStateOf<Long?>(null) }
    var beats by remember { mutableStateOf<Double?>(null) }
    LaunchedEffect(Unit) {
        while (true) {
            withFrameNanos { }
            pos = c.metronome.position()
            // Warm-up: the bodyweight figure and the Hand–Foot 16th, four per quarter click.
            sixteenth = c.metronome.sixteenthPosition()
            beats = c.metronome.beatPosition()
        }
    }
    BackHandler { c.pauseForDialog(); confirmClose = true }

    val r = s.runner
    val step = s.step ?: return
    val dayColor = r.plan.dayType.color()
    val color = when (step) {
        is Step.Rest, is Step.WarmupRest -> C.muted
        is Step.Warmup, is Step.SitDown -> C.warm
        else -> dayColor
    }
    val muted = c.metronome.muted

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().height(4.dp).background(color))
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                IconBox(Icons.close, "Close session", 44.dp) { c.pauseForDialog(); confirmClose = true }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Hud(
                        when (step) {
                            is Step.Warmup, is Step.SitDown -> "Warm-up"
                            is Step.Rest, is Step.WarmupRest -> "Rest"
                            is Step.BenchmarkTest -> if (step.exercise != null) "Boss fight" else "Benchmark"
                            is Step.ComebackTest -> "Comeback test"
                            else -> r.plan.dayType.dayName() + if (r.plan.deload) " · deload" else ""
                        },
                        15.sp, color,
                    )
                    val left = r.steps.drop(r.index).sumOf { SessionRunner.hintSeconds(r.plan, it) } - s.elapsedMs / 1000
                    Text("Step ${r.index + 1}/${r.steps.size} · ~${(left.coerceAtLeast(0) + 30) / 60} min left", color = C.muted, fontSize = 12.sp)
                }
                IconBox(if (muted) Icons.mute else Icons.sound, if (muted) "Sound off" else "Sound on", 44.dp) { c.setMuted(!muted) }
            }

            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                StepHeader(s, step)
                when (step) {
                    is Step.Rest -> RestView(vm, s, step)
                    is Step.SitDown -> SitDownView(vm, s)
                    is Step.WarmupRest -> WarmupRestView(vm, s)
                    else -> PlayView(s, step, color, pos, sixteenth, beats)
                }
            }

            Column(Modifier.fillMaxWidth().background(C.night).padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (s.pausable) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Hud(
                            when {
                                s.paused -> "Paused"
                                s.countingIn -> "Count-in"
                                else -> mmss(s.secondsLeft)
                            },
                            30.sp, modifier = Modifier.weight(1f),
                        )
                        Text("of ${mmss(s.stepSeconds.toLong())}", color = C.muted, fontSize = 13.sp)
                    }
                    ProgressBar((s.elapsedMs / 1000f / s.stepSeconds).coerceAtMost(1f), color, height = 6.dp)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (s.pausable) {
                        Box(
                            Modifier.size(72.dp).clip(CircleShape).background(color).clickable(role = Role.Button) { c.togglePause() }
                                .semantics { contentDescription = if (s.paused) "Resume" else "Pause" },
                            contentAlignment = Alignment.Center,
                        ) { Icon(if (s.paused) Icons.play else Icons.pause, null, tint = C.ink, modifier = Modifier.size(28.dp)) }
                        HGap(12.dp)
                    }
                    Column(Modifier.weight(1f)) {
                        Label("Up next")
                        Text(nextLabel(s), color = C.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconBox(Icons.skip, "Skip step", 52.dp) { c.advance() }
                }
            }
        }

        if (confirmClose) CloseDialog(vm, s) { confirmClose = false }
    }
}

private fun nextLabel(s: LiveSession): String {
    val r = s.runner
    val next = r.steps.drop(r.index + 1).firstOrNull { SessionRunner.isTimed(it) } ?: return "Summary"
    return when (next) {
        is Step.Work -> "${next.exercise.title} · Set ${next.set}/${next.of}"
        is Step.Warmup -> r.plan.warmup[next.index].title
        is Step.BenchmarkTest -> next.exercise?.let { "Boss fight · ${it.title}" } ?: "Benchmark"
        is Step.ComebackTest -> "Comeback test · ${next.exercise.title}"
        else -> ""
    }
}

@Composable
private fun StepHeader(s: LiveSession, step: Step) {
    val (label, title, sub) = when (step) {
        is Step.Warmup -> s.runner.plan.warmup[step.index].let { ex -> Triple((if (step.rewarm) "Re-warm-up " else "") + "${step.index + 1}/${s.runner.plan.warmup.size}", ex.title, ex.subtitle) }
        is Step.SitDown -> Triple(if (step.rewarm) "Re-warm-up" else "", Warmup.sitDownTitle(s.runner.plan.floorWarmup), "${s.runner.plan.warmup.last { it.kind == WarmupKind.BODYWEIGHT }.title} done.")
        is Step.WarmupRest -> Triple(if (step.rewarm) "Re-warm-up" else "", "Warm-up done", "Next: ${nextLabel(s)}")
        is Step.Work -> {
            val stage = s.runner.plan.capStageOf(step.exercise)
            Triple(
                "Exercise ${step.exerciseIndex}/${step.exerciseCount} · Set ${step.set}/${step.of}", step.exercise.title,
                listOfNotNull(
                    if (stage > 0) "At the cap · stage $stage: ${CapStages.describe(Levels.byNumber(s.runner.plan.level), s.runner.plan.dayType, stage)}" else null,
                    when {
                        !s.runner.plan.oneFoot -> null
                        !SessionRunner.isOneFoot(s.runner.plan, step) -> "Last set: both feet, alternating as usual"
                        s.runner.plan.dayType == DayType.HYBRID -> "Quarters and 8ths with one foot, the other planted"
                        else -> "8ths with one foot, the other planted"
                    },
                ).joinToString("\n").ifEmpty { step.exercise.description },
            )
        }
        is Step.BenchmarkTest -> step.exercise?.let { Triple("Boss fight · Exercise ${step.index}/${step.count} · 4:00", it.title, "Non-stop 16ths at ${step.bpm}: clean form for all four minutes") }
            ?: Triple("4:00 · non-stop 16ths", "Benchmark", "Clean form for all four minutes")
        is Step.ComebackTest -> Triple("Comeback test · 4:00", step.exercise.title, "Non-stop 16ths at ${step.bpm}: clean form for all four minutes")
        is Step.Rest -> Triple(
            "", when (step.kind) { RestKind.FINAL -> "Last set done"; RestKind.SWITCH_EXERCISE -> "Switch exercise"; else -> "Rest" },
            nextLabel(s).let { if (step.kind == RestKind.FINAL) "Rate it, then see your summary." else "Next: $it" },
        )
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (label.isNotEmpty()) Label(label)
        if (step !is Step.Rest && step !is Step.WarmupRest) Hud(title, 34.sp, align = TextAlign.Center)
        Body(sub, color = C.muted, align = TextAlign.Center)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlayView(s: LiveSession, step: Step, color: Color, pos: Pair<Int, Int>?, sixteenth: Long?, beats: Double?) {
    val r = s.runner
    val bpm = SessionRunner.bpm(r)
    Row(verticalAlignment = Alignment.Bottom) {
        Hud("$bpm", 120.sp, color)
        HGap(8.dp)
        Column(Modifier.padding(bottom = 18.dp)) {
            Hud("BPM", 20.sp, C.muted)
            if (step is Step.Warmup) Text(
                r.plan.warmup[step.index].let { if (it.kind != WarmupKind.BODYWEIGHT) "16ths: 4 notes per click" else if (it.repsPerBar == 1) "1 rep per bar" else "1 rep per click" },
                color = C.muted, fontSize = 12.sp,
            )
        }
    }
    if (step is Step.Work) {
        val prev = r.sets[step.exercise].orEmpty()
        if (prev.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Label("Sets", Modifier.align(Alignment.CenterVertically))
                prev.forEach { set ->
                    val c = set.rating?.color() ?: C.dim
                    Box(Modifier.clip(RoundedCornerShape(6.dp)).border(1.dp, c, RoundedCornerShape(6.dp)).padding(horizontal = 10.dp, vertical = 3.dp)) {
                        Text("${set.bpm}", style = hud(16.sp, FontWeight.Bold, c))
                    }
                }
                Box(Modifier.clip(RoundedCornerShape(6.dp)).background(color).padding(horizontal = 10.dp, vertical = 3.dp)) {
                    Text("$bpm", style = hud(16.sp, FontWeight.Bold, C.ink))
                }
            }
        }
    }
    val active = !s.paused && pos != null
    Row(Modifier.height(22.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        (0..3).forEach { i ->
            val on = active && pos!!.first == i
            Dot(if (on) (if (i == 0) Color.White else color) else C.line, if (i == 0) 20.dp else 14.dp)
        }
    }
    if (step is Step.Warmup) {
        val ex = r.plan.warmup[step.index]
        val at = if (active) sixteenth else null
        if (ex.kind == WarmupKind.BODYWEIGHT) RepCue(ex, if (active) beats else null, color)
        else HandFootGrid(ex, r.plan.warmupBars(step.index), at)
    } else {
        val pattern = SessionRunner.pattern(r)
        val beat = if (active) pos!!.second * 4L + pos.first else -1L
        val dayType = if (step is Step.BenchmarkTest || step is Step.ComebackTest) DayType.BENCHMARK else r.plan.dayType
        val foot = s.foot
        PatternCells(dayType, pattern, beat, 40.dp, oneFoot = foot != null)
        val kind = if (beat >= 0) pattern[(beat % pattern.size).toInt()] else pattern.first()
        Hud(
            when {
                s.countingIn -> "Get ready"
                dayType == DayType.SPEED -> if (kind == BarKind.REST) "Rest" else "Play!"
                dayType == DayType.HYBRID -> when {
                    foot == null -> if (kind == BarKind.EIGHTHS) "8ths" else "16ths"
                    else -> if (kind == BarKind.EIGHTHS) "Quarters" else "8ths"
                }
                else -> if (foot != null) "Non-stop 8ths" else "Non-stop 16ths"
            },
            40.sp, if (kind == BarKind.REST && !s.countingIn) C.dim else color, italic = true,
        )
        // One-foot sets: who plays now (on Speed's rest bars, who plays next).
        foot?.let { Hud(it.title, 34.sp, if (it == Foot.LEFT) C.left else C.speed, align = TextAlign.Center) }
    }
}

/** A bodyweight exercise: the figure and its cue follow the metronome. [beats] = position, null while counting in. */
@Composable
private fun RepCue(ex: WarmupExercise, beats: Double?, color: Color) {
    val beatsPerRep = 4.0 / ex.repsPerBar
    val reps = beats?.let { it / beatsPerRep }
    val rep = reps?.let { it.toInt() + 1 }?.coerceAtMost(ex.reps)
    // Lunges change leg: their figure's loop takes two reps, two poses each; the others' loop is one rep.
    val repsPerLoop = if (ex.figure == Figures.LUNGE) 2 else 1
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ex.figure?.let { FigureView(it, color, Modifier.fillMaxWidth(0.6f), phase = (reps ?: 0.0) / repsPerLoop) }
        Label(if (rep == null) "${ex.reps} reps" else "Rep $rep of ${ex.reps}")
        Hud(if (reps == null) "Get ready" else if (reps % 1.0 < 0.5) ex.cues.first else ex.cues.second, 48.sp, if (reps == null) C.dim else color, italic = true)
    }
}

/** Hand–Foot as drum notation; the highlighted 16th follows the metronome. */
@Composable
private fun HandFootGrid(ex: WarmupExercise, bars: Int, sixteenth: Long?) {
    val bar = sixteenth?.let { (it / 16).toInt() + 1 }?.coerceAtMost(bars)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Label(if (bar == null) "$bars bars" else "Bar $bar of $bars", Modifier.align(Alignment.CenterHorizontally))
        HandFootNotation(ex, sixteenth?.let { (it % 16).toInt() })
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally)) {
            if ('R' in ex.feet) Legend(C.speed, "R right foot") else Legend(C.left, "L left foot")
            Legend(C.textSoft, "${if ('R' in ex.snare) "R right" else "L left"} hand · snare")
        }
    }
}

/** After the squats: nothing starts until Ready, then a short countdown. */
@Composable
private fun SitDownView(vm: AppViewModel, s: LiveSession) {
    val r = s.runner
    val next = r.steps.drop(r.index + 1).firstOrNull { it is Step.Warmup } as? Step.Warmup
    Body(
        (next?.let { "${r.plan.warmup[it.index].title} at ${r.plan.warmupBpm(it.index)} BPM. " } ?: "") +
            if (s.sitReady) "Get in position." else "Tap Ready when you're set.",
        color = C.muted, align = TextAlign.Center,
    )
    if (s.sitReady) Hud("Starting in ${s.secondsLeft}", 30.sp, align = TextAlign.Center)
    else Body("Waiting · ${mmss(s.elapsedMs / 1000)}", color = C.muted, size = 13.sp, align = TextAlign.Center)
    PrimaryButton(if (s.sitReady) "Start now" else "Ready", { vm.controller.ready() }, color = C.text)
}

/** After the warm-up: a short rest that starts the first set by itself. */
@Composable
private fun WarmupRestView(vm: AppViewModel, s: LiveSession) {
    Hud("Short rest", 60.sp, C.textSoft, italic = true, align = TextAlign.Center)
    Hud("${Rests.SHORT_SEC} seconds", 20.sp, C.muted, align = TextAlign.Center)
    Body(
        if (s.paused) "Paused · resume to go on" else "Goes on by itself in ${mmss(s.secondsLeft)} · Ready to go now",
        color = C.muted, size = 13.sp, align = TextAlign.Center,
    )
    PrimaryButton("Ready", { vm.controller.ready() }, color = C.text)
}

@Composable
private fun Legend(color: Color, text: String, border: Color = color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(RoundedCornerShape(2.dp)).background(color).border(1.dp, border, RoundedCornerShape(2.dp)))
        HGap(5.dp)
        Text(text, color = C.muted, fontSize = 12.sp)
    }
}

@Composable
private fun RestView(vm: AppViewModel, s: LiveSession, step: Step.Rest) {
    val c = vm.controller
    val r = s.runner
    val long = step.kind != RestKind.SHORT
    val (name, hint, col) = when (step.kind) {
        RestKind.FINAL -> Triple("Done!", "Last set of the session", C.hybrid)
        RestKind.SHORT -> Triple("Short rest", "${Rests.SHORT_SEC} seconds", C.textSoft)
        else -> Triple("Long rest", "${Rests.LONG_SEC} seconds", C.warm)
    }
    Hud(name, 60.sp, col, italic = true, align = TextAlign.Center)
    Hud(hint, 20.sp, C.muted, align = TextAlign.Center)

    val boss = r.plan.isBenchmark
    val answer = r.tests[step.ratedExercise]
    if (step.test) {
        val bpm = r.plan.benchmarkBpm ?: r.plan.exercises.firstOrNull { it.exercise == step.ratedExercise }?.comebackBpm
        Card {
            Text("Clean for all 4 minutes?", color = C.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text("${step.ratedExercise.title} · $bpm BPM", color = C.muted, fontSize = 13.sp)
            ChoiceRow(listOf(Triple("Yes, clean", C.hybrid, answer == true), Triple("No, it broke down", C.bad, answer == false)), { c.answerTest(it == 0) })
            if (boss && answer == false) Body("Boss fight lost: it ends here.", color = C.bad, size = 13.sp)
        }
    }
    val set = r.sets[step.ratedExercise]?.lastOrNull()
    if (set != null && SessionRunner.asksRating(r)) {
        val rating = set.rating
        Card {
            Text("How was that set?  ", color = C.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text("${step.ratedExercise.title} · ${set.bpm} BPM", color = C.muted, fontSize = 13.sp)
            ChoiceRow(FormRating.entries.map { Triple(it.title, it.color(), rating == it) }, { c.rate(FormRating.entries[it]) })
        }
    }
    if (step.nextSetOf != null) {
        val cur = r.bpm.getValue(step.nextSetOf!!)
        val next = SessionRunner.nextBpm(r) ?: cur
        val rating = set?.rating
        val steps = Ramp.of(r.plan.dayType)
        Card {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("Next set", color = C.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Hud("$next BPM", 26.sp, r.plan.dayType.color())
            }
            Body(
                when {
                    next >= r.plan.cap && next > cur -> "+${next - cur} · level cap reached (${r.plan.cap})."
                    next >= r.plan.cap -> "Level cap reached (${r.plan.cap})."
                    rating == null -> "Clean → +${steps.clean} (+${steps.strong} after two clean sets in a row) · " +
                        if (steps.broken < 0) "Shaky → same BPM · Broken → −${-steps.broken}." else "Shaky or Broken → same BPM."
                    rating == FormRating.CLEAN && next - cur == steps.strong -> "+${steps.strong} · two clean sets in a row."
                    rating == FormRating.CLEAN -> "+${next - cur} · clean set."
                    next < cur -> "−${cur - next} · broken set."
                    else -> "Same BPM · ${rating.title.lowercase()} set."
                },
                color = C.muted, size = 13.sp,
            )
        }
    }
    Body(
        when {
            !SessionRunner.autoStarts(r) -> "Resting ${mmss(s.elapsedMs / 1000)}"
            s.held -> if (step.test) "Time's up · answer to go on" else "Time's up · rate your set to go on"
            s.paused -> "Paused · resume to go on"
            else -> "Goes on by itself in ${mmss(s.secondsLeft)} · Ready to go now"
        },
        color = C.muted, size = 13.sp, align = TextAlign.Center,
    )
    PrimaryButton(
        when {
            boss && (step.kind == RestKind.FINAL || answer == false) -> "See result"
            step.kind == RestKind.FINAL -> "See summary"
            else -> "Ready"
        },
        { c.ready() }, color = C.text,
        // Waits for the set's rating, or the test's answer.
        enabled = !SessionRunner.waitsForAnswer(r),
    )
    if (long) Spacer(Modifier.height(4.dp))
}

@Composable
private fun CloseDialog(vm: AppViewModel, s: LiveSession, dismiss: () -> Unit) {
    val c = vm.controller
    val bench = s.runner.plan.isBenchmark
    val done = s.runner.setsDone
    val keepGoing = { dismiss(); if (s.paused) c.togglePause() }
    Modal(keepGoing) {
        Hud(if (bench) "Stop the test?" else "End this session?", 26.sp)
        Body(
            when {
                bench && s.runner.plan.exercises.isNotEmpty() -> "The boss fight only counts if you play every exercise for the full 4 minutes."
                bench -> "The test only counts if you play the full 4 minutes."
                done > 0 -> "You played $done of ${s.runner.setsTotal} sets. Save them as a partial session (they count toward ${if (s.runner.plan.oneFoot) "your cycle, not the week review" else "the week review"}), or discard them."
                else -> "You haven't finished a set yet. Nothing to save."
            },
        )
        PrimaryButton("Keep going", keepGoing)
        if (!bench && done > 0 && !s.placement) GhostButton("End and save $done set${if (done == 1) "" else "s"}", { dismiss(); c.endAndSave() }, Modifier.fillMaxWidth(), C.text, C.speed)
        GhostButton(
            if (bench) "Stop the test" else if (done > 0) "Discard session" else "Leave session",
            { dismiss(); c.discard(); vm.go(if (s.placement) Screen.Onboarding else Screen.Today) },
            Modifier.fillMaxWidth(), C.bad, Color(0xFF5A2E2E),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Summary(vm: AppViewModel, s: LiveSession) {
    val r = s.runner
    val partial = s.outcome == Outcome.PARTIAL
    BackHandler { vm.finishSummary() }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Label(if (partial) "Partial session · saved" else "Session complete · saved")
            Hud(r.plan.dayType.dayName() + if (r.plan.deload) " · deload" else "", 40.sp, r.plan.dayType.color(), italic = true)
            val minutes = (System.currentTimeMillis() - s.startedAt) / 60000
            Body("$minutes min · ${r.setsDone}${if (partial) " of ${r.setsTotal}" else ""} sets · LV ${r.plan.level}", color = C.muted)
        }
        if (!partial && !s.placement) RoutinePrompt(vm, s.date)
        Body(
            if (r.plan.deload) "Deload sessions aren't rated: they're for recovery, and they don't count toward the week review or your form."
            else if (r.plan.oneFoot) "One-foot sessions count for your cycle, but not toward the week review: your start BPMs stay as they are."
            else "Each exercise's rating is the average of its sets. It feeds next week's review, where the app recommends your new start BPMs.",
        )
        val comebacks = SessionRunner.comebackResults(r)
        r.plan.exercises.forEach { pe ->
            comebacks[pe.exercise]?.let { passed ->
                // Its own level is the one whose cap it had; passing moves it up one.
                val from = com.doublebasshero.engine.Levels.all.first { it.cap == pe.cap }.number
                Card(border = if (passed) C.hybrid else C.line) {
                    Text(pe.exercise.title, color = C.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text(
                        (if (passed) "Comeback passed · back to LV ${from + 1}" else "Comeback not passed").uppercase(),
                        style = hud(16.sp, color = if (passed) C.hybrid else C.bad),
                    )
                    Body("4:00 at ${pe.comebackBpm} BPM.", color = C.muted, size = 13.sp)
                }
                return@forEach
            }
            val sets = r.sets[pe.exercise] ?: return@forEach
            val rating = com.doublebasshero.engine.Ratings.average(sets.mapNotNull { it.rating })
            Card {
                Row {
                    Text(pe.exercise.title, color = C.text, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    if (!r.plan.deload) Text((rating?.title ?: "Not rated").uppercase(), style = hud(16.sp, color = rating?.color() ?: C.muted))
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    sets.forEach { Chip("${it.bpm}", it.rating?.color() ?: C.faint, size = 16.sp) }
                }
            }
        }
        PrimaryButton("Done", vm::finishSummary)
    }
}

@Composable
private fun BenchmarkResult(vm: AppViewModel, s: LiveSession) {
    val bpm = s.runner.plan.benchmarkBpm ?: 0
    if (s.runner.plan.exercises.isNotEmpty()) return BossResult(vm, s, bpm)
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 40.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Label("Benchmark · $bpm BPM")
        Hud("4:00 done", 44.sp)
        Body("Did your form stay clean for all 4 minutes of 16ths? No tension, no twitching, even legs. Be honest: form decides.", size = 17.sp)
        Spacer(Modifier.weight(1f))
        PrimaryButton("Yes, clean form", { vm.benchmarkResult(true) }, color = C.hybrid)
        GhostButton("No, it broke down", { vm.benchmarkResult(false) }, Modifier.fillMaxWidth())
    }
}

/** The boss fight is over: won only if every exercise was clean (§3.11). */
@Composable
private fun BossResult(vm: AppViewModel, s: LiveSession, bpm: Int) {
    val r = s.runner
    val won = SessionRunner.bossWon(r)
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 40.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Label("Boss fight · $bpm BPM")
        Hud(if (won) "Boss fight won" else "Boss fight lost", 44.sp, if (won) C.hybrid else C.bad, italic = true)
        Card {
            r.plan.exercises.forEach { pe ->
                val answer = r.tests[pe.exercise]
                Row {
                    Text(pe.exercise.title, color = C.text, fontSize = 15.sp, modifier = Modifier.weight(1f))
                    Text(
                        when (answer) { true -> "CLEAN"; false -> "BROKE DOWN"; null -> "NOT PLAYED" },
                        style = hud(16.sp, FontWeight.Bold, when (answer) { true -> C.hybrid; false -> C.bad; null -> C.dim }),
                    )
                }
            }
        }
        Body(
            if (won) "Every exercise clean for 4 minutes at $bpm. On to the next level."
            else "It's all or nothing: the fight locks again until every exercise is back at the cap on Endurance days.",
            size = 15.sp,
        )
        Spacer(Modifier.weight(1f))
        PrimaryButton("Continue", { vm.benchmarkResult(won) }, color = if (won) C.hybrid else C.text)
    }
}

@Composable
fun LevelUpScreen(vm: AppViewModel, s: Screen.LevelUp) {
    val level = com.doublebasshero.engine.Levels.byNumber(s.to)
    val from = com.doublebasshero.engine.Levels.byNumber(s.from)
    Column(
        Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 60.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Hud("Level up!", 30.sp, C.endurance, italic = true)
        Tile("LV ${level.number}", C.speed, C.ink, 200.dp, 96.dp, size = 72.sp)
        Hud("${level.minBpm}–${level.maxBpm} BPM", 24.sp)
        if (from.quest != level.quest) {
            Box(Modifier.clip(RoundedCornerShape(10.dp)).background(C.goodBg).padding(horizontal = 16.dp, vertical = 10.dp)) {
                Text("New quest unlocked: ${level.quest.title}", color = C.hybrid, fontWeight = FontWeight.Bold)
            }
        }
        Body("The cap went up: Speed and Hybrid days are back.", align = TextAlign.Center)
        Card {
            Label("New session")
            Text(level.exercises.joinToString(" · ") { it.title }, color = C.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text("${level.setsPerExercise} × ${level.setDurationSec / 60} min ramp", color = C.muted, fontSize = 13.sp)
        }
        Spacer(Modifier.weight(1f))
        PrimaryButton("Continue", { vm.go(Screen.Today) })
    }
}
