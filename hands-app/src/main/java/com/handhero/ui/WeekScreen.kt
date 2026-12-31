package com.handhero.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.handhero.data.AppData
import com.handhero.data.Store
import com.handhero.engine.Kind
import com.handhero.engine.WeekPlanner
import com.handhero.engine.weekStart
import java.time.LocalDate

@Composable
fun WeekScreen(data: AppData, store: Store, today: LocalDate) {
    var offset by remember { mutableIntStateOf(0) }
    var moving by remember { mutableStateOf<Kind?>(null) }
    val monday = today.weekStart().plusWeeks(offset.toLong())
    val plan = data.weekPlan(monday)
    val done = data.doneInWeek(monday)
    Box(Modifier.fillMaxSize()) {
        Page("Week", weekLabel(data, monday)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Arrow(Icons.back, "Previous week") { offset-- }
                Hud("${monday.short()} – ${monday.plusDays(6).short()}", 20.sp)
                Arrow(Icons.forward, "Next week") { offset++ }
            }
            Card(padding = 6.dp) {
                (0..6).forEach { i ->
                    val k = plan[i]
                    val date = monday.plusDays(i.toLong())
                    val log = k?.let { done[it] }
                    val movable = k != null && log == null && offset >= 0
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 52.dp)
                            .let { if (movable) it.clickable(role = Role.Button) { moving = k } else it }
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.width(58.dp)) {
                            Text(DAYS[i], color = if (date == today) C.speed else C.text, fontSize = 16.sp)
                            Text(date.short(), color = C.muted, fontSize = 13.sp)
                        }
                        if (k != null) Tile(k.name, k.color(), C.ink, 44.dp, 34.dp, size = 18.sp) else Box(Modifier.width(44.dp))
                        HGap(12.dp)
                        Column(Modifier.weight(1f)) {
                            Text(k?.title ?: "Hands rest", color = if (k != null) C.text else C.dim, fontSize = 16.sp)
                            if (i in data.feetRest) Text("Feet off", color = C.muted, fontSize = 13.sp)
                        }
                        when {
                            log != null -> Chip(if (log.complete) "Done" else "Partial", if (log.complete) C.hybrid else C.endurance)
                            k != null && date < today && date.toEpochDay() >= data.startedOn -> Chip("Missed", C.restTile, C.endurance)
                            movable -> Text("Move", color = C.speedSoft, fontSize = 14.sp)
                        }
                    }
                }
            }
            SessionGuide()
            // Before week 1 there is nothing to lighten.
            if (offset >= 0 && monday >= data.program.start) {
                val light = data.program.isLight(monday)
                GhostButton(if (light) "Back to a normal week" else "Make it a light week", { store.update { it.withLight(monday, !light) } }, Modifier.fillMaxWidth(), color = if (light) C.textSoft else C.endurance)
                Body("Tired, a gig coming, sore forearms? A light week has the two slowest tempos and no ratings. The program goes on the week after.", color = C.muted, size = 13.sp)
            }
            if (monday.toEpochDay() in data.weekChanges && offset >= 0) {
                GhostButton("Back to the usual week", { store.update { it.copy(weekChanges = it.weekChanges - monday.toEpochDay()) } }, Modifier.fillMaxWidth())
            }
        }
        moving?.let { k ->
            Modal({ moving = null }) {
                Hud("Move ${k.title}", 26.sp)
                Body("Only for this week. If the day is taken, the two sessions swap.")
                (0..6).forEach { i ->
                    val date = monday.plusDays(i.toLong())
                    val to = WeekPlanner.move(plan, k, i)
                    val other = plan[i]
                    // A finished session stays where it is.
                    val blocked = date < today || other != null && other in done
                    if (plan[i] != k && !blocked) {
                        if (to == null) Body("${DAYS[i]}: open / close can't come right after endurance.", color = C.faint, size = 13.sp)
                        else GhostButton(DAYS[i] + (other?.let { ", swap with ${it.name}" } ?: ""), {
                            store.update { it.copy(weekChanges = it.weekChanges + (monday.toEpochDay() to WeekPlanner.encode(to))) }
                            moving = null
                        }, Modifier.fillMaxWidth())
                    }
                }
                GhostButton("Cancel", { moving = null }, Modifier.fillMaxWidth(), color = C.muted)
            }
        }
    }
}

@Composable
private fun Arrow(icon: ImageVector, label: String, onClick: () -> Unit) =
    Box(Modifier.size(48.dp).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = label, tint = C.textSoft, modifier = Modifier.size(24.dp))
    }
