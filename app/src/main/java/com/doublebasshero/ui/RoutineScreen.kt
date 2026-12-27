package com.doublebasshero.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.doublebasshero.data.AppData
import com.doublebasshero.engine.PushUps
import com.doublebasshero.engine.RestRoutines
import com.doublebasshero.engine.RoutinePhase
import com.doublebasshero.engine.RoutineState
import com.doublebasshero.engine.weekStart
import com.doublebasshero.session.LiveRoutine

/** Today, on a rest day: the optional routine (§3.15), or what was done. */
@Composable
fun RoutineCard(vm: AppViewModel, d: AppData) {
    val done = d.routineOn(d.today)
    val routine = done?.let { d.routineOf(it) } ?: d.nextRoutine
    val week = d.calendar.week(d.today.weekStart()).filter { it.offersRoutine }.map { it.date }
    Card(border = C.hybrid) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label("Optional · ${routine.title}", Modifier.weight(1f))
            Text(
                (if (done != null) "Done" else "${week.count { d.routineOn(it) != null }} of ${week.size} this week").uppercase(),
                style = hud(14.sp, FontWeight.Bold, if (done != null) C.hybrid else C.muted),
            )
        }
        if (done != null) {
            val reps = PushUps.decode(done.pushUps)
            Hud("Full-body routine done", 24.sp, C.hybrid, italic = true)
            if (reps.isNotEmpty()) Body("Push-ups: ${reps.joinToString(" + ")}. Next time: ${d.pushUpTarget.joinToString(" + ")}.")
            return@Card
        }
        Hud("Full body · ~${RestRoutines.minutes(routine)}′", 24.sp, italic = true)
        Body("Two easy rounds, then stretching. Light on the legs, so the next session starts fresh.", size = 13.sp)
        Column {
            routine.strength.forEach { ex ->
                Box(Modifier.fillMaxWidth().height(1.dp).background(C.line))
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    FigureView(ex.figure, C.hybrid, Modifier.width(66.dp))
                    HGap(12.dp)
                    Text(ex.title, color = C.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text(
                        if (ex == RestRoutines.PUSH_UPS) d.pushUpTarget.joinToString(" + ") else "${RestRoutines.ROUNDS} × ${RestRoutines.WORK_SEC} s",
                        color = C.muted, fontSize = 13.sp,
                    )
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(C.line))
            Row(Modifier.fillMaxWidth().padding(vertical = 9.dp)) {
                Text("${RestRoutines.STRETCHES.size} stretches", color = C.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text("${RestRoutines.STRETCH_SEC / 2} s per side", color = C.muted, fontSize = 13.sp)
            }
        }
        PrimaryButton("Start routine", vm::startRoutine, color = C.hybrid)
    }
}

@Composable
fun RoutineScreen(vm: AppViewModel) {
    val live by vm.routine.state.collectAsState()
    val s = live ?: return
    if (s.runner.finished) RoutineDone(vm, s.runner) else RoutineRunning(vm, s)
}

@Composable
private fun RoutineRunning(vm: AppViewModel, s: LiveRoutine) {
    val c = vm.routine
    val r = s.runner
    val step = r.step ?: return
    var confirmClose by remember { mutableStateOf(false) }
    val close = { c.setPaused(true); confirmClose = true }
    BackHandler { close() }
    val work = step.phase == RoutinePhase.WORK
    val color = if (work) C.hybrid else C.muted
    val second = RestRoutines.onSecondSide(step, s.elapsedMs)
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().height(4.dp).background(color))
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                IconBox(Icons.close, "Stop the routine", 44.dp) { close() }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Hud(r.routine.title, 15.sp, color)
                    Text(
                        if (step.round == 0) "Stretching" else "Round ${step.round} of ${RestRoutines.ROUNDS}",
                        color = C.muted, fontSize = 12.sp,
                    )
                }
                IconBox(Icons.skip, "Skip step", 44.dp) { c.skip() }
            }
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Label(when (step.phase) { RoutinePhase.READY -> "Get ready"; RoutinePhase.REST -> "Rest · next"; RoutinePhase.WORK -> "Now" })
                Hud(step.exercise.title, 34.sp, align = TextAlign.Center)
                FigureView(step.exercise.figure, if (work) C.hybrid else C.faint, Modifier.fillMaxWidth(0.85f), far = if (work) C.dim else C.lineStrong)
                Body(step.exercise.how, color = C.muted, align = TextAlign.Center)
                when {
                    r.isPushUps -> Hud("${r.target[step.round - 1]} reps", 56.sp, color)
                    s.paused -> Hud("Paused", 56.sp, C.muted)
                    else -> Hud("${s.secondsLeft}", 72.sp, color)
                }
                if (work && step.exercise.switchSides) Hud(if (second) "Second side" else "First side", 24.sp, if (second) C.left else C.speed)
                r.justCounted?.let { RepsRow("Push-ups done", r.pushUps.getValue(it)) { n -> c.correct(it, n) } }
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
                if (r.isPushUps) PrimaryButton("Done", { c.done() }, color = C.hybrid)
                else PrimaryButton(if (s.paused) "Resume" else "Pause", { c.setPaused(!s.paused) }, color = color)
            }
        }
        if (confirmClose) {
            val keepGoing = { confirmClose = false; c.setPaused(false) }
            Modal(keepGoing) {
                Hud("Stop the routine?", 26.sp)
                Body(if (r.canCount) "You finished the first round: you can still count it as done." else "It counts from the end of the first round.")
                PrimaryButton("Keep going", keepGoing)
                if (r.canCount) GhostButton("Stop and count it", { vm.leaveRoutine(count = true) }, Modifier.fillMaxWidth(), C.text, C.hybrid)
                GhostButton("Leave", { vm.leaveRoutine(count = false) }, Modifier.fillMaxWidth(), C.bad, Color(0xFF5A2E2E))
            }
        }
    }
}

@Composable
private fun RoutineDone(vm: AppViewModel, r: RoutineState) {
    BackHandler { vm.leaveRoutine(count = false) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Hud("Routine done!", 34.sp, C.hybrid, italic = true)
        Body("Rest well: the next session starts fresh.", align = TextAlign.Center)
        if (r.pushUps.isNotEmpty()) Card {
            Label("Push-ups · full reps only")
            r.pushUps.toSortedMap().forEach { (round, reps) ->
                RepsRow("Round $round · target ${r.target[round - 1]}", reps) { vm.routine.correct(round, it) }
            }
        }
        PrimaryButton("Back to Today", { vm.leaveRoutine(count = false) }, color = C.hybrid)
    }
}

@Composable
private fun RepsRow(title: String, reps: Int, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Body(title, Modifier.weight(1f))
        SquareButton("−", "One rep less") { onChange(reps - 1) }
        Hud("$reps", 28.sp, modifier = Modifier.width(56.dp), align = TextAlign.Center)
        SquareButton("+", "One rep more") { onChange(reps + 1) }
    }
}
