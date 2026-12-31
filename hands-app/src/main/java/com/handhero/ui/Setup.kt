package com.handhero.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handhero.data.AppData
import com.handhero.data.Store
import com.handhero.engine.Bag
import com.handhero.engine.Cycle
import com.handhero.engine.WeekPlanner
import com.handhero.engine.dayIndex
import com.handhero.engine.weekStart
import com.handhero.session.SessionController
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

val DAYS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
private val dayMonth = DateTimeFormatter.ofPattern("d MMM", Locale.US)
fun LocalDate.short(): String = format(dayMonth)

@Composable
fun Page(title: String, subtitle: String? = null, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column {
            Hud(title, 34.sp)
            subtitle?.let { Body(it, color = C.muted) }
        }
        content()
    }
}

@Composable
fun OnboardingScreen(store: Store, today: LocalDate, askNotifications: () -> Unit) {
    var rest by remember { mutableStateOf(listOf(0, 4)) }
    var bag by remember { mutableStateOf(Bag()) }
    var left by remember { mutableStateOf(false) }
    // From Thursday on, the first full week is the next one.
    val start = if (today.dayIndex() > 2) today.weekStart().plusWeeks(1) else today.weekStart()
    var deload by remember { mutableStateOf(start.plusWeeks(Cycle.HARD_WEEKS)) }
    Page("Hand Hero", "30 minutes for your hands, four days a week.") {
        Card {
            Label("Days off for your feet")
            Body("Pick the two rest days you use in Double Bass Hero. The hardest hand session goes on one of them.")
            FeetDays(rest) { rest = it }
            WeekStrip(WeekPlanner.recommend(rest.toSet()), rest.toSet())
        }
        Card {
            Label("What you have")
            GearPicker(bag) { bag = it }
        }
        Card {
            Label("Next deload in Double Bass Hero")
            Body("Hands and feet recover in the same week.")
            DeloadPicker(deload, start.weekStart()..start.plusWeeks(Cycle.HARD_WEEKS + Cycle.MAX_DELAY_WEEKS)) { deload = it }
        }
        Card { ToggleRow("Left-handed", "Mirrors every sticking", left) { left = it } }
        PrimaryButton("Build my plan", {
            askNotifications()
            val cycle = Cycle(start).moveDeload(start, deload)
            store.update {
                it.copy(
                    onboarded = true, startedOn = today.toEpochDay(), feetRest = rest, week = WeekPlanner.encode(WeekPlanner.recommend(rest.toSet())), bag = bag, leftHanded = left,
                    cycleStart = cycle.start.toEpochDay(), cycleNumber = cycle.number, movedDeload = cycle.movedDeload?.toEpochDay(),
                )
            }
        }, enabled = bag.valid)
    }
}

@Composable
fun FeetDays(rest: List<Int>, onChange: (List<Int>) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        DAYS.forEachIndexed { i, d ->
            val on = i in rest
            Box(
                Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(8.dp)).background(if (on) C.rest else C.surfaceDeep)
                    .border(1.dp, if (on) C.rest else C.lineStrong, RoundedCornerShape(8.dp))
                    .clickable(role = Role.Checkbox) { if (!on) onChange(listOf(rest[1], i)) },
                contentAlignment = Alignment.Center,
            ) { Text(d, color = if (on) C.ink else C.textSoft, fontSize = 14.sp) }
        }
    }
}

/** The four sessions over the week, with the feet's days off marked. */
@Composable
fun WeekStrip(plan: Map<Int, com.handhero.engine.Kind>, feetRest: Set<Int>) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        DAYS.forEachIndexed { i, d ->
            val k = plan[i]
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(d, color = C.muted, fontSize = 12.sp)
                Box(
                    Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(8.dp)).background(k?.color() ?: C.restTile),
                    contentAlignment = Alignment.Center,
                ) { Text(k?.name ?: "–", style = hud(20.sp, color = if (k != null) C.ink else C.faint)) }
                Text(if (i in feetRest) "feet off" else " ", color = C.muted, fontSize = 11.sp, maxLines = 1)
            }
        }
    }
}

@Composable
fun GearPicker(bag: Bag, onChange: (Bag) -> Unit) {
    // The last pair of sticks and the last pad can't be switched off.
    fun set(b: Bag) { if (b.valid) onChange(b) }
    ToggleRow("Normal sticks", "For every medium and fast tempo", bag.normal) { set(bag.copy(normal = it)) }
    ToggleRow("Heavy sticks", "Warm-ups and the slowest singles", bag.heavy) { set(bag.copy(heavy = it)) }
    ToggleRow("Rebound pad", "The one to learn open / close on", bag.rebound) { set(bag.copy(rebound = it)) }
    ToggleRow("No-rebound pad", "Slow tempos, as if on a tom", bag.dead) { set(bag.copy(dead = it)) }
}

@Composable
fun DeloadPicker(selected: LocalDate, range: ClosedRange<LocalDate>, onPick: (LocalDate) -> Unit) {
    val weeks = generateSequence(range.start) { it.plusWeeks(1) }.takeWhile { it <= range.endInclusive }.toList()
    weeks.chunked(3).forEach { row ->
        ChoiceRow(row.map { Triple(it.short(), C.endurance, it == selected) }, { onPick(row[it]) }, height = 46.dp)
    }
    Body("Week starting ${selected.short()}", color = C.muted, size = 13.sp)
}

@Composable
fun SettingsScreen(data: AppData, store: Store, session: SessionController, today: LocalDate) = Page("Settings") {
    var confirmRetest by remember { mutableStateOf(false) }
    Card {
        Label("What you have with you")
        GearPicker(data.bag) { b -> store.update { it.copy(bag = b) } }
        Body("Each mix of sticks and pad keeps its own tempos.", color = C.muted, size = 13.sp)
    }
    Card {
        Label("Days off for your feet")
        FeetDays(data.feetRest) { r ->
            store.update { it.copy(feetRest = r, week = WeekPlanner.encode(WeekPlanner.recommend(r.toSet())), weekChanges = emptyMap()) }
        }
        WeekStrip(WeekPlanner.decode(data.week), data.feetRest.toSet())
        Body("Changing these builds a new week. Single sessions move from the Week tab.", color = C.muted, size = 13.sp)
    }
    Card {
        Label("Next deload")
        DeloadPicker(data.cycle.at(today).deload, data.cycle.moveRange(today)) { w ->
            store.update {
                val c = it.cycle.moveDeload(today, w)
                it.copy(cycleStart = c.start.toEpochDay(), cycleNumber = c.number, movedDeload = c.movedDeload?.toEpochDay())
            }
        }
    }
    Card {
        Label("Sound")
        ToggleRow("Voice", "Names every change before it comes", data.voice) { v -> store.update { it.copy(voice = v) } }
        ToggleRow("Subdivision clicks", "Soft clicks between the beats", data.subdivisions) { v -> store.update { it.copy(subdivisions = v) } }
    }
    Card { ToggleRow("Left-handed", "Mirrors every sticking", data.leftHanded) { v -> store.update { it.copy(leftHanded = v) } } }
    Card {
        Label("Test")
        Body("About 25 minutes. A new test can raise your tempos, never lower them.")
        if (confirmRetest) PrimaryButton("Start the test", { session.startTest(today) })
        else GhostButton("Test again", { confirmRetest = true }, Modifier.fillMaxWidth())
    }
}
