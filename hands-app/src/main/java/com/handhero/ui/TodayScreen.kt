package com.handhero.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handhero.data.AppData
import com.handhero.data.Store
import com.handhero.engine.Gear
import com.handhero.engine.Kind
import com.handhero.engine.SessionPlan
import com.handhero.engine.dayIndex
import com.handhero.engine.weekStart
import com.handhero.session.SessionController
import java.time.LocalDate

fun weekLabel(data: AppData, date: LocalDate): String {
    val p = data.program
    return when {
        date.weekStart() < p.start -> "Week 1 starts Monday ${p.start.short()}"
        p.isLight(date) -> "Light week"
        p.isTestWeek(date) -> "Week ${p.week(date)}, test week"
        else -> "Week ${p.week(date)}"
    }
}

@Composable
fun TodayScreen(data: AppData, store: Store, session: SessionController, today: LocalDate) = Page("Today", "${DAYS[today.dayIndex()]} ${today.short()} · ${weekLabel(data, today)}") {
    val live = data.live
    if (live != null) {
        Card(border = C.endurance) {
            Label("Unfinished session", color = C.endurance)
            Hud("${live.plan.kind.name} · ${live.plan.kind.title}", 24.sp)
            Body("Stopped before “${live.plan.blocks.getOrNull(live.index)?.title ?: "the end"}”.")
            if (live.date == today.toEpochDay()) PrimaryButton("Go on", { session.resume(live) }, color = C.endurance)
            GhostButton("Save what I played", {
                store.finish(live.plan, live.results, live.index, false, LocalDate.ofEpochDay(live.date))
            }, Modifier.fillMaxWidth())
        }
        return@Page
    }
    val first = data.tests.isEmpty()
    var typing by rememberSaveable { mutableStateOf(false) }
    if (data.testDue(today)) Card(border = C.speed) {
        Label(if (first) "Start here" else "Test week", color = C.speedSoft)
        Hud("The test", 28.sp)
        Body(
            if (first) "About 25 minutes: singles, doubles, paradiddles, one hand at a time, then five minutes of 16ths. It sets your starting tempos."
            else "The same test as last time, to see what has moved. Do it rested, in place of one of this week's sessions.",
        )
        Body("Normal sticks, rebound pad. Warm up for five minutes first.", color = C.muted, size = 13.sp)
        PrimaryButton("Start the test", { session.startTest(today) })
        if (first) GhostButton("I know my results", { typing = true }, Modifier.fillMaxWidth())
        if (typing) TestEntry({ typing = false }) { store.addTest(it, today) }
        if (first) Body("Until then the plan assumes 200 BPM singles by wrist.", color = C.muted, size = 13.sp)
    }
    data.lightOffer(today)?.let { w ->
        Card(border = C.endurance) {
            Label("Take it easier?", color = C.endurance)
            Body("Your last three sessions were tense or had a broken tempo. A light week keeps you playing: the two slowest tempos, no ratings. The program waits for you.")
            PrimaryButton(if (w == today.weekStart()) "Make this week light" else "Make next week light", { store.update { it.withLight(w, true) } }, color = C.endurance)
            GhostButton("Not now", { store.update { it.copy(lightAnsweredAt = it.history.size) } }, Modifier.fillMaxWidth())
        }
    }
    val done = data.doneInWeek(today)
    val week = data.weekPlan(today)
    val kind = week[today.dayIndex()]
    when {
        kind != null && kind !in done -> SessionCard(data.build(kind, today), feetToo = today.dayIndex() !in data.feetRest) { session.start(data.build(kind, today), today) }
        kind != null -> Card(border = C.hybrid) {
            Hud("Done for today", 26.sp, C.hybrid)
            Body("${kind.title}: ${if (done.getValue(kind).complete) "complete" else "saved as partial"}.")
        }
        else -> Card {
            Hud("Rest day for the hands", 26.sp, C.rest)
            next(data, today)?.let { (d, k) -> Body("Next: ${k.title}, ${DAYS[d.dayIndex()]} ${d.short()}.") }
        }
    }
    val open = week.filterKeys { it != today.dayIndex() }.filterValues { it !in done }
    fun missed(d: Int) = d < today.dayIndex() && today.weekStart().plusDays(d.toLong()).toEpochDay() >= data.startedOn
    if (open.isNotEmpty()) Card {
        Label("Still to do this week")
        open.forEach { (d, k) ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Tile(k.name, k.color(), C.ink, 44.dp, 34.dp, size = 18.sp)
                HGap(12.dp)
                Column(Modifier.weight(1f)) {
                    Text(k.title, color = C.text, fontSize = 16.sp)
                    Text(DAYS[d] + if (missed(d)) ", missed" else "", color = if (missed(d)) C.endurance else C.muted, fontSize = 13.sp)
                }
                GhostButton("Do it now", { session.start(data.build(k, today), today) })
            }
        }
        if (Kind.A in open.values && data.history.lastOrNull { it.kind == Kind.D }?.date == today.toEpochDay() - 1) {
            Body("You did endurance yesterday: leave open / close for another day.", color = C.endurance, size = 13.sp)
        }
    }
}

private fun next(data: AppData, today: LocalDate): Pair<LocalDate, Kind>? =
    (1L..7L).map { today.plusDays(it) }.firstNotNullOfOrNull { d ->
        data.weekPlan(d)[d.dayIndex()]?.takeIf { d.weekStart() != today.weekStart() || it !in data.doneInWeek(today) }?.let { d to it }
    }

@Composable
private fun SessionCard(plan: SessionPlan, feetToo: Boolean, onStart: () -> Unit) = Card(border = plan.kind.color()) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Tile(plan.kind.name, plan.kind.color(), C.ink, 62.dp, 50.dp, dashed = plan.light, size = 28.sp)
        HGap(14.dp)
        Column {
            Hud(plan.kind.title, 30.sp)
            Body("${plan.kind.aim} · ${(plan.millis + 30_000) / 60_000} min", color = C.muted)
        }
    }
    var explain by rememberSaveable(plan.kind) { mutableStateOf(false) }
    if (explain) GuideText(plan.kind, plan.phase)
    GhostButton(if (explain) "Close" else "What is this session?", { explain = !explain }, Modifier.fillMaxWidth())
    val gear = plan.blocks.map { it.gear }.filter { it != Gear.HANDS }.distinct()
    Body("Get ready: " + (gear.map { it.sticks.title } + gear.map { it.pad.title }).distinct().joinToString(", ").lowercase() + ".")
    if (feetToo) Body("Feet today too? Hands first.", color = C.muted, size = 13.sp)
    PrimaryButton("Start", onStart, color = plan.kind.color())
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        plan.blocks.forEach { b ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(if (b.hasClick) "${b.bpm}" else "–", style = hud(22.sp, color = if (b.rated) plan.kind.color() else if (b.steady) C.textSoft else C.dim), modifier = Modifier.width(52.dp))
                Column(Modifier.weight(1f)) {
                    Text(b.title + if (b.steady) ", mid tempo" else "", color = C.text, fontSize = 15.sp)
                    Text(b.gear.title, color = if (b.gear == Gear.BASE || b.gear == Gear.HANDS) C.muted else C.left, fontSize = 13.sp)
                }
                Text("${(b.millis + 30_000) / 60_000} min", color = C.muted, fontSize = 14.sp)
            }
        }
    }
}
