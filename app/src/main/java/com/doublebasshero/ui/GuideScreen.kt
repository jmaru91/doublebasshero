package com.doublebasshero.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.doublebasshero.engine.CapStages
import com.doublebasshero.engine.DayType
import com.doublebasshero.engine.Levels
import com.doublebasshero.engine.Quest
import com.doublebasshero.engine.Ramp

/**
 * The rules of the game, one collapsible section per topic, each with a fixed example.
 * Source of truth: docs/DESIGN.md. The level table and the ramp steps are read from the
 * engine so they can't drift from the rules the app plays by.
 */
@Composable
fun GuideScreen(vm: AppViewModel) {
    var open by rememberSaveable { mutableStateOf(-1) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ScreenHeader("Guide", "How the game works") { vm.go(Screen.Today) }
        Body("Tap a rule to read it. Every rule comes with an example.", color = C.muted, size = 13.sp)
        guideSections.forEachIndexed { i, s ->
            GuideSection(i + 1, s, open == i) { open = if (open == i) -1 else i }
        }
    }
}

private class Section(val title: String, val color: Color, val content: @Composable ColumnScope.() -> Unit)

@Composable
private fun GuideSection(number: Int, s: Section, expanded: Boolean, onToggle: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(C.surface)
            .border(1.dp, if (expanded) s.color else C.line, shape),
    ) {
        Row(
            Modifier.fillMaxWidth()
                .clickable(role = Role.Button, onClick = onToggle)
                .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Tile("$number", if (expanded) s.color else C.restTile, if (expanded) C.ink else s.color, 40.dp, 32.dp, size = 18.sp)
            HGap(12.dp)
            Hud(s.title, 19.sp, modifier = Modifier.weight(1f))
            Icon(Icons.forward, null, tint = C.dim, modifier = Modifier.rotate(if (expanded) 90f else 0f))
        }
        if (expanded) {
            Column(
                Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = s.content,
            )
        }
    }
}

/** A worked example, set apart from the rule text. */
@Composable
private fun Example(vararg lines: String) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(C.surfaceDeep)
            .border(1.dp, C.lineStrong, RoundedCornerShape(10.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Label("Example", color = C.speedSoft)
        lines.forEach { Body(it, size = 13.sp) }
    }
}

/** Monospace lines, for week strips and patterns. */
@Composable
private fun Mono(vararg lines: String) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(C.surfaceDeep).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) { lines.forEach { Text(it, color = C.text, fontSize = 13.sp, fontFamily = FontFamily.Monospace) } }
}

/** Rows of a table, packed together (the section's spacing would spread them apart). */
@Composable
private fun Table(rows: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth(), content = rows)

@Composable
private fun TableRow(cells: List<String>, weights: List<Float>, header: Boolean = false, colors: List<Color?> = emptyList()) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        cells.forEachIndexed { i, c ->
            Text(
                c,
                color = colors.getOrNull(i) ?: if (header) C.muted else C.textSoft,
                fontSize = if (header) 11.sp else 13.sp,
                fontWeight = if (header) FontWeight.SemiBold else FontWeight.Normal,
                modifier = Modifier.weight(weights[i]),
            )
        }
    }
}

private fun signed(n: Int) = if (n >= 0) "+$n" else "$n"

private val guideSections = listOf(
    Section("Form decides", C.hybrid) {
        Body("The one rule above all: if your form doesn't hold, the BPM doesn't go up. You are the judge of your form.")
        Body("After every set you rate it:")
        Table {
            TableRow(listOf("Clean", "Relaxed, even, in control the whole set."), listOf(0.3f, 0.7f), colors = listOf(C.hybrid))
            TableRow(listOf("Shaky", "You got through, but tension or uneven notes crept in."), listOf(0.3f, 0.7f), colors = listOf(C.endurance))
            TableRow(listOf("Broken", "Notes dropped, stiff, or you couldn't keep up."), listOf(0.3f, 0.7f), colors = listOf(C.bad))
        }
        Example("Set 2 at 114: the first minute was fine, then your left foot flammed a few times → Shaky. The next set stays at 114.")
    },
    Section("True BPM and levels", C.speed) {
        Body("Your True BPM is the highest BPM at which you can play 4 minutes of non-stop 16th notes with clean form. It sets your level; the level sets which exercises you play, how many sets, and the cap: no set ever goes above the level's top BPM.")
        Table {
            TableRow(listOf("LV", "BPM", "Quest", "Sets"), listOf(0.12f, 0.26f, 0.38f, 0.24f), header = true)
            Levels.all.forEach { l ->
                TableRow(
                    listOf("${l.number}", "${l.minBpm}–${l.maxBpm}", if (l.quest == Quest.ENDGAME) l.quest.title else "Q${l.quest.number} ${l.quest.title}", "${l.setsPerExercise} × ${l.setDurationSec / 60}′"),
                    listOf(0.12f, 0.26f, 0.38f, 0.24f),
                )
            }
        }
        Body("Exercises: levels 1–5 play Floor Hip · Floor Heel-Up · Floor Heel-Down · Pedal Normal; levels 6–7 Floor Elevated Taps · Pedal Elevated Taps · Pedal Normal; levels 8–10 Pedal Normal only. Pedal Normal is always last. Sets are per exercise.", size = 13.sp)
        Example(
            "True BPM 112 → level 4 (100–119), Quest 2: The Floor Trio.",
            "Cap 119: no set goes above it. The boss fight at 120 takes you to level 5.",
        )
    },
    Section("Day types", C.endurance) {
        Body("The day type changes how you play the exercises, not which ones. The metronome always clicks quarter notes; a high accent opens a bar of 16ths, a lower one a bar of 8ths or a rest bar.")
        Table {
            TableRow(listOf("Day", "Pattern", "Rests"), listOf(0.26f, 0.44f, 0.3f), header = true)
            TableRow(listOf("Speed", "1 bar 16ths, 3 bars rest", "Short, long between exercises"), listOf(0.26f, 0.44f, 0.3f), colors = listOf(C.speed))
            TableRow(listOf("Hybrid", "1 bar 8ths, 1 bar 16ths", "Short, long between exercises"), listOf(0.26f, 0.44f, 0.3f), colors = listOf(C.hybrid))
            TableRow(listOf("Endurance", "Non-stop 16ths", "Short, long between exercises"), listOf(0.26f, 0.44f, 0.3f), colors = listOf(C.endurance))
            TableRow(listOf("Rest", "No leg workouts", "—"), listOf(0.26f, 0.44f, 0.3f), colors = listOf(C.rest))
        }
        Example("Speed day at 130: play one bar of 16ths, rest three bars while the clicks go on, repeat for the whole set. You stay fresh, so the limit is pure speed.")
    },
    Section("Your week", C.speed) {
        Body("Every week has 1 Speed, 1 Hybrid, 3 Endurance and 2 Rest days. You pick your two rest days; the app plans the rest: Speed right after a rest day, then Hybrid and the first Endurance on the next days.")
        Mono(
            "         M  T  W  T  F  S  S",
            "Thu+Sun  S  H  E  R  E  E  R",
            "Sat+Sun  S  H  E  E  E  R  R",
            "Mon+Fri  R  S  H  E  R  E  E",
        )
        Example("Rest days Thursday and Sunday: Speed on Monday (fresh after Sunday), Hybrid Tuesday, Endurance Wednesday, Friday and Saturday.")
    },
    Section("Rest days and full body", C.hybrid) {
        Body("No leg workouts, so your legs recover. Everything else is free: play songs, work on your hands, or do nothing.")
        Body("If you have time, the app offers a full-body routine of about 11 minutes, with no equipment: on rest days, with a reminder, and at the end of a complete session. Turn either off in Settings. It isn't a workout to push, and it never counts as a session.")
        Body("At most every other day: if you did it yesterday, the app doesn't propose it. You can still start it from Today, without push-ups.")
        Body("Two rounds of push-ups, a back exercise, a core exercise and glute bridges: 30 seconds of work, 15 of rest. Then five stretches, a minute each: 30 seconds per side, or both sides at once for the butterfly. Routines A and B take turns.")
        Body("Superman, glute bridge, bird dog and dead bug are guided: a high note and the voice tell you when to contract, a low note when to release. With voice prompts off you still hear the notes.")
        Body("Push-ups have no timer: tap Done, then correct the number if you did more or fewer. Reach both rounds and next time there's one rep more; miss twice in a row and it drops by one.")
        Body("The plank starts at 30 seconds. Hold both rounds and next time it is 5 seconds longer, up to a minute. If you can't, tap \"I had to stop\": the time stays the same, and after two in a row it drops by 5 seconds.")
        Example("You start at 3 + 3. Next time 4 + 3, then 4 + 4.")
    },
    Section("A session", C.hybrid) {
        Body("1. Warm-up (~5 min): about a minute of bodyweight work at 60 BPM: 15 squats, 16 reverse lunges, or 32 jumping jacks and 8 squats, in turn (no jumping jacks on Speed days). Then you sit at the kit and tap Ready: 10 seconds later the metronome goes on. Then 16ths alternating hand and foot at your True BPM: Hand–Foot 1, right foot on the beat and left hand on the snare, 2:00; Hand–Foot 2, right hand on the snare on the beat and left foot, 2:00. A bar of count-in before each, and a 20-second rest before the first exercise.")
        Body("In deload weeks and in no-pedals mode the warm-up moves to the floor: the same bodyweight work, then each Hand–Foot for 1:00 at 85% of your True BPM, the foot tapping on the floor and the hand on the snare or your thigh.")
        Body("2. The exercises of your level, in order, Pedal Normal last, each with the day's pattern and the level's sets.")
        Body("3. Rests are timers: 20 seconds between sets, 1 minute between exercises. When the time is up the next set starts by itself, so you never have to get up. Rate your set before then; Ready goes on early, Pause stops the countdown.")
        Example(
            "Level 4 Endurance day: warm-up, then Floor Hip 3 × 2′, Floor Heel-Up 3 × 2′, Floor Heel-Down 3 × 2′, Pedal Normal 3 × 2′.",
            "20 s rest between sets, 1 minute between exercises. About 35 minutes.",
        )
        Example("True BPM 117: bodyweight work at 60, then Hand–Foot 1 and 2 at 117 (59 bars each). In a deload week: Hand–Foot at 99, 25 bars each.")
    },
    Section("The ramp", C.endurance) {
        Body("Set 1 starts at that exercise's start BPM for the day type. Your rating sets the next set's BPM; you don't choose the step. Two Clean sets in a row mean you're strong enough to push: double step. Never above the cap.")
        Table {
            TableRow(listOf("Rating", "Endurance", "Hybrid", "Speed"), listOf(0.34f, 0.22f, 0.22f, 0.22f), header = true)
            listOf(
                "Clean twice" to { t: DayType -> Ramp.of(t).strong },
                "Clean" to { t: DayType -> Ramp.of(t).clean },
                "Shaky" to { _: DayType -> 0 },
                "Broken" to { t: DayType -> Ramp.of(t).broken },
            ).forEach { (label, step) ->
                TableRow(
                    listOf(label, signed(step(DayType.ENDURANCE)), signed(step(DayType.HYBRID)), signed(step(DayType.SPEED))),
                    listOf(0.34f, 0.22f, 0.22f, 0.22f),
                )
            }
        }
        Body("Rating is required: Ready unlocks once you pick Clean, Shaky or Broken.", color = C.muted, size = 13.sp)
        Example(
            "Endurance, start 112: set 1 Clean → 114, set 2 Clean again → 118, set 3 at 118.",
            "Speed, start 112: set 1 Clean → 116, set 2 Broken → set 3 back at 112.",
        )
    },
    Section("Week review", C.speed) {
        Body("At the start of a new week the app recommends each exercise's start BPMs, for each day type, from last week's sessions. You can accept them all or adjust any of them.")
        Body("Each session's rating for an exercise is the average of its sets (Clean 2, Shaky 1, Broken 0): 1.5 or more is Clean, 0.75 or more is Shaky, below is Broken.")
        Table {
            TableRow(listOf("Last week", "E", "H", "S"), listOf(0.58f, 0.14f, 0.14f, 0.14f), header = true)
            TableRow(listOf("Any session Broken", "${-Ramp.ENDURANCE.clean}", "${-Ramp.HYBRID.clean}", "${-Ramp.SPEED.clean}"), listOf(0.58f, 0.14f, 0.14f, 0.14f))
            TableRow(listOf("Any session Shaky, or a Shaky/Broken set before the last", "+0", "+0", "+0"), listOf(0.58f, 0.14f, 0.14f, 0.14f))
            TableRow(listOf("All Clean", signed(Ramp.ENDURANCE.clean), signed(Ramp.HYBRID.clean), signed(Ramp.SPEED.clean)), listOf(0.58f, 0.14f, 0.14f, 0.14f))
            TableRow(listOf("All Clean, double step in most sessions", signed(Ramp.ENDURANCE.strong), signed(Ramp.HYBRID.strong), signed(Ramp.SPEED.strong)), listOf(0.58f, 0.14f, 0.14f, 0.14f))
        }
        Example(
            "Floor Heel-Up sets Clean, Clean, Broken → average 1.33 → Shaky session.",
            "Floor Hip clean in all 3 Endurance sessions, double step in 2 of them → Endurance start 112 → 116.",
        )
    },
    Section("The cap", C.endurance) {
        Body("Every day type climbs toward the level's cap and stops there. Days never change type: Speed days stay Speed and Hybrid days stay Hybrid, even with every exercise at the cap. They get harder by stages instead (below). After a level-up the cap rises.")
        Example("Level 5, cap 139: you burst at 139 on every exercise on Speed days, but can't hold 139 non-stop yet. Speed days stay Speed, with longer bursts, while Endurance works toward the boss fight.")
    },
    Section("At the cap: harder, not faster", C.hybrid) {
        Body("An exercise that spent a whole week starting at its cap, with every session Clean, is played harder on that day type the next week, one stage at a time. The BPM stays at the cap.")
        val l4 = Levels.byNumber(4)
        Table {
            TableRow(listOf("Stage", "Speed", "Hybrid", "Endurance (lv 4)"), listOf(0.6f, 1f, 1.2f, 1f), header = true)
            (1..2).forEach { st ->
                TableRow(
                    listOf("$st") + listOf(DayType.SPEED, DayType.HYBRID, DayType.ENDURANCE).map { CapStages.describe(l4, it, st) },
                    listOf(0.6f, 1f, 1.2f, 1f),
                )
            }
        }
        Body("A Shaky week keeps the stage; a Broken week gives one stage back before the BPM drops. Stages start over at level up, retest, step back and comeback test, and are not played in deload weeks. On Hybrid stages the metronome accents every switch, also mid-bar.", size = 13.sp)
        Example("Pedal Normal starts Hybrid at 119 (the cap) and every session is Clean → next week stage 1: 2 beats of 8ths, then 2 of 16ths, every bar.")
    },
    Section("Weak spots", C.bad) {
        Body("With \"Prioritize weak spots\" on (Settings), your weakest exercise gets up to twice its sets, taken from the strongest ones, so the session keeps the same length. Pedal Normal never loses sets, and an exercise already at the cap that day is never the weak spot.")
        Body("An exercise left with fewer sets starts higher, so its last set still lands where the normal ramp would.", size = 13.sp)
        Example(
            "Level 4, Floor Heel-Down is your weakest and Floor Hip your strongest: Heel-Down 6 sets, Floor Hip 1, Floor Heel-Up 2, Pedal Normal 3. Still 12 sets.",
            "On Endurance, Floor Hip's single set is played at start + 4 (2 missing sets × 2).",
        )
    },
    Section("Boss fight", C.warm) {
        Body("To level up you beat the boss fight: every exercise of your level, 4 minutes of non-stop 16ths at the level's top + 1, with a long rest between them.")
        Body("Unlock: every exercise reaches the cap on Endurance days, rated Clean. The app then schedules it on the next fresh day (right after a rest day).")
        Body("All or nothing: after each exercise you answer \"Was your form clean for all 4 minutes?\". One No ends the fight; nothing is kept for the next one.")
        Example(
            "Level 4: Floor Hip, Floor Heel-Up, Floor Heel-Down, Pedal Normal, 4:00 each at 120.",
            "All four clean → level 5, True BPM 120. Heel-Down not clean → fight lost; back to the normal plan until it unlocks again.",
        )
    },
    Section("Step back and comeback test", C.endurance) {
        Body("If one exercise doesn't hold at your level's speed, step it back one level from the Levels map. Only that exercise moves; the others stay.")
        Body("It starts at the lower level's bottom BPM and gets that level's cap. When it reaches its cap on Endurance days, clean, a comeback test unlocks: in that day's session its sets are replaced by 4:00 of non-stop 16ths at its cap + 1. Pass it and it moves up one level, starting again from the test's BPM. The boss fight stays locked while any exercise is stepped back.")
        Example(
            "Level 4, Floor Heel-Down falls apart at 100–105. Step it back → level 3: starts at 80, cap 99.",
            "Clean at 99 on Endurance days → comeback test at 100. Passed → back at level 4: start BPMs 100, cap 119.",
        )
    },
    Section("Cycle and deload", C.rest) {
        Body("Training runs in cycles of 3 hard weeks and 1 deload week. Fatigue builds up in the muscles and the nervous system; recovering lets you push harder next cycle.")
        Body("Deload week: same days, floor exercises only (the no-pedals ones), half the sets (rounded up), every set at the start BPM, no ramp, no form rating, no week review, no boss fight. Deload sessions don't count toward your form of the last 2 weeks. In Settings you can turn deload weeks into full rest: no sessions at all.")
        Body("Need rest sooner, or busy that week? In Settings you can move the next deload: as early as this week, at most 2 weeks later than usual. After it a new cycle starts, with 3 hard weeks again.")
        Example("Level 4 deload: Floor Hip, Floor Heel-Up, Floor Heel-Down, 2 sets each, all at the start BPM. Next week is \"Week 1 of 3\" again.")
    },
    Section("Skipped days", C.muted) {
        Body("A day you don't train counts as a rest day. The app re-plans the rest of the week and, if a day off can become a training day, suggests it; you accept or not.")
        Mono(
            "Planned    S  H  E  R  E  E  R",
            "Skip Mon   R  S  H  E  E  E  R",
        )
        Body("If the week can't hold everything, Endurance goes first, then Speed, then Hybrid: 5 days S H E E E · 4 S H E E · 3 S H E · 2 H E · 1 E.", size = 13.sp)
        Body("A week with fewer than 3 sessions counts as a deload: the cycle restarts and start BPMs carry over.", size = 13.sp)
        Example("You skip Monday's Speed: Monday becomes the rest, Speed moves to Tuesday, and the app suggests training on Thursday.")
    },
    Section("No-pedals mode", C.hybrid) {
        Body("Away from your pedals (holidays, travel)? Turn on no-pedals mode in Settings, with an optional return date. Pedal Normal's sets are spread over the floor exercises, so the session keeps its length.")
        Body("Pedal Normal's start BPMs stay frozen and the boss fight waits for the pedals; the floor exercises progress as usual.", size = 13.sp)
        Body("No proper seat either? Turn on \"One foot at a time\" under it: each foot plays half of every set in 8ths, at the same BPM, while the other stays planted; on Speed days they take turns burst by burst. The voice tells you when to change. The last set of each exercise is for both feet. No ramp, and these sessions don't change your start BPMs.", size = 13.sp)
        Example("Level 4 without pedals: Floor Hip 4 sets, Floor Heel-Up 4, Floor Heel-Down 4.")
    },
    Section("Backup", C.hybrid) {
        Body("Settings → Backup saves your level, BPMs, history and settings in one file. Export it now and then and keep it off the phone. On a new phone, choose Restore a backup on the first screen.")
        Body("Import replaces everything in the app, after asking. The file is checked first: a damaged one changes nothing. A session in progress is not saved.", size = 13.sp)
    },
    Section("Interrupted sessions", C.speed) {
        Body("Every finished set is saved right away. If the phone dies or the app is closed, you lose at most the set you were playing.")
        Table {
            TableRow(listOf("Back after", "What happens"), listOf(0.3f, 0.7f), header = true)
            TableRow(listOf("< 15 min", "Resume restarts the interrupted set, same BPM."), listOf(0.3f, 0.7f))
            TableRow(listOf("≥ 15 min", "The whole warm-up again, then the set. Always on Speed days."), listOf(0.3f, 0.7f))
            TableRow(listOf("Next day", "No resume: the finished sets are saved as a partial session."), listOf(0.3f, 0.7f))
        }
        Example("Battery dies during Floor Heel-Down set 3 of 6. You plug in and reopen 30 minutes later: warm-up, then set 3 again at the same BPM.")
    },
)
