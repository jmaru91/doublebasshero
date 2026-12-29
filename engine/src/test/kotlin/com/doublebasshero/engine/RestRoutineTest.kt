package com.doublebasshero.engine

import org.junit.Test
import java.time.LocalDate
import kotlin.math.hypot
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RestRoutineTest {
    private val monday = LocalDate.of(2026, 10, 19)
    private val profile = Profile(
        trueBpm = 112, restDays = setOf(3, 6), programStart = monday.minusWeeks(1), cycleStart = monday.minusWeeks(1), benchmarkUnlocked = false,
    )

    @Test fun `about 11 minutes, two rounds and then the stretching`() {
        for (r in RestRoutine.entries) {
            val s = RestRoutines.steps(r)
            assertEquals(11, RestRoutines.minutes(r))
            assertEquals(RoutinePhase.READY, s.first().phase)
            assertEquals(RoutinePhase.WORK, s.last().phase, "no rest after the last exercise")
            assertEquals(r.strength + r.strength + RestRoutines.STRETCHES, s.filter { it.phase == RoutinePhase.WORK }.map { it.exercise })
            assertEquals(2, s.count { it.durationMs == null }, "only the push-ups wait for Done")
        }
        assertEquals(listOf(RestRoutine.A, RestRoutine.B, RestRoutine.A), (0..2).map { RestRoutines.next(it) })
    }

    @Test fun `push-ups grow a rep at a time and step back after two misses`() {
        assertEquals(listOf(3, 3), PushUps.target(emptyList()))
        assertEquals(listOf(4, 3), PushUps.target(listOf(listOf(3, 3))))
        assertEquals(listOf(4, 4), PushUps.target(listOf(listOf(3, 3), listOf(4, 3))))
        assertEquals(listOf(4, 4), PushUps.target(listOf(listOf(5, 4))), "both beaten: two reps more")
        assertEquals(listOf(4, 3), PushUps.target(listOf(listOf(5, 3))), "one beaten: one more")
        assertEquals(listOf(3, 3), PushUps.target(listOf(listOf(3, 2))), "missed once: the same again")
        assertEquals(listOf(3, 2), PushUps.target(listOf(listOf(3, 2), listOf(2, 2))))
        assertEquals(listOf(4, 3), PushUps.target(listOf(listOf(3, 2), listOf(3, 3), listOf(4, 2))), "not in a row")
        assertEquals(listOf(3, 3), PushUps.target(listOf(emptyList(), listOf(3))), "incomplete entries don't count")
        assertEquals(listOf(1, 1), PushUps.target(List(30) { listOf(0, 0) }))
        assertEquals(listOf(20, 20), PushUps.target(List(60) { listOf(99, 99) }))
        assertEquals(listOf(4, 3), PushUps.decode(PushUps.encode(listOf(4, 3))))
        assertEquals(emptyList(), PushUps.decode(""))
    }

    @Test fun `the plank grows 5 seconds at a time up to a minute`() {
        assertEquals(30, Planks.target(emptyList()))
        assertEquals(35, Planks.target(listOf(listOf(30, 30))))
        assertEquals(30, Planks.target(listOf(listOf(30, 22))), "missed once: the same again")
        assertEquals(25, Planks.target(listOf(listOf(30, 22), listOf(25, 20))))
        assertEquals(35, Planks.target(listOf(listOf(30, 22), listOf(30, 30))))
        assertEquals(30, Planks.target(listOf(emptyList(), listOf(30))), "routine B, or incomplete")
        assertEquals(55, Planks.target((0..4).map { listOf(30 + it * 5, 30 + it * 5) }))
        assertEquals(60, Planks.target(List(20) { listOf(60, 60) }))
        assertEquals(15, Planks.target(List(20) { listOf(0, 0) }))
    }

    @Test fun `the plank is timed, stopped and corrected`() {
        var s = RoutineState(RestRoutine.A, listOf(3, 3), plankSec = 45)
        assertEquals(listOf(45_000L, 45_000L), s.steps.filter { it.phase == RoutinePhase.WORK && it.exercise == RestRoutines.PLANK }.map { it.durationMs })
        while (!s.isPlank) s = RestRoutines.advance(s)
        val skipped = RestRoutines.advance(s, skip = true)
        assertNull(skipped.justHeld)
        s = RestRoutines.advance(s, heldSec = 31)
        assertEquals(1, s.justHeld)
        s = RestRoutines.correctPlank(s, 1, 25)
        assertEquals(emptyList(), s.plankLog)
        while (!s.isPlank) s = RestRoutines.advance(s)
        s = RestRoutines.advance(s)
        assertEquals(listOf(25, 45), s.plankLog)
        assertEquals(s, RestRoutines.correctPlank(s, 3, 10))
        assertEquals(12, RestRoutines.minutes(RestRoutine.A, plankSec = 60))
    }

    @Test fun `push-ups are counted on Done and corrected during the rest`() {
        var s = RestRoutines.advance(RoutineState(RestRoutine.A, listOf(4, 3)))
        assertTrue(s.isPushUps)
        s = RestRoutines.advance(s)
        assertEquals(1, s.justCounted)
        s = RestRoutines.correct(s, 1, 2)
        assertEquals(mapOf(1 to 2), s.pushUps)
        assertEquals(emptyList(), s.pushUpLog, "one round isn't a result yet")
        assertFalse(s.canCount)
        while (!s.isPushUps) { s = RestRoutines.advance(s); if (!s.isPushUps) assertNull(s.justCounted) }
        assertTrue(s.canCount, "the first round is over")
        val skipped = RestRoutines.advance(s, skip = true)
        assertNull(skipped.justCounted)
        assertEquals(emptyList(), skipped.pushUpLog)
        s = RestRoutines.advance(s)
        assertEquals(listOf(2, 3), s.pushUpLog)
        while (!s.finished) s = RestRoutines.advance(s)
        assertEquals(listOf(2, 3), s.pushUpLog)
        assertEquals(s, RestRoutines.advance(s))
    }

    @Test fun `guided reps fill the exercise and move the figure`() {
        val guided = RestRoutine.entries.flatMap { it.strength }.distinct().filter { it.cadence != null }
        assertEquals(mapOf("Superman" to 7, "Glute bridge" to 7, "Bird dog" to 8, "Dead bug" to 8), guided.associate { it.title to it.cadence!!.reps(30_000) })
        guided.forEach { ex ->
            val c = ex.cadence!!
            assertEquals(0, (30_000 - Cadence.LEAD_MS) % c.loopMs, "no rep is cut off")
            assertEquals(ex.figure.poses.size, c.beats.size)
            assertEquals(c.reps(30_000), c.repAt(29_999))
            c.beats.forEachIndexed { i, b ->
                val start = Cadence.LEAD_MS + b.atMs
                assertEquals(b, c.beatAt(start))
                assertEquals(ex.figure.poses[i], ex.figure.at(c.phase(start)), "${ex.title} starts beat $i from its pose")
                assertEquals(ex.figure.poses[(i + 1) % c.beats.size], ex.figure.at(c.phase(start + 1000)), "and holds the next one")
            }
        }
        val c = RestRoutines.SUPERMAN_PACE
        assertNull(c.beatAt(1_999))
        assertEquals(listOf(0, 1, 2, 3), listOf(1_999L, 2_000L, 4_400L, 6_000L).map { c.beatsBy(it) })
        assertEquals(listOf(0, 1, 1, 2), listOf(1_999L, 2_000L, 4_400L, 6_000L).map { c.repAt(it) })
    }

    @Test fun `a day without push-ups`() {
        val s = RoutineState(RestRoutine.B, emptyList())
        assertTrue(s.steps.none { it.exercise == RestRoutines.PUSH_UPS || it.durationMs == null })
        assertEquals("Bird dog", s.step?.exercise?.title)
        var end = s
        while (!end.finished) end = RestRoutines.advance(end)
        assertEquals(emptyList(), end.pushUpLog)
        assertEquals(10, RestRoutines.minutes(RestRoutine.B, pushUps = false))
    }

    @Test fun `offered on rest days and after workouts, every other day`() {
        fun offer(r: RoutineRules = RoutineRules(), rest: Boolean = false, workout: Boolean = false, today: Boolean = false, yesterday: Boolean = false) =
            r.offer(rest, workout, today, yesterday)
        assertEquals(RoutineOffer.SUGGESTED, offer(rest = true))
        assertEquals(RoutineOffer.SUGGESTED, offer(workout = true))
        assertEquals(RoutineOffer.NONE, offer(), "a training day before the session")
        assertEquals(RoutineOffer.RECOVERY, offer(rest = true, yesterday = true))
        assertEquals(RoutineOffer.RECOVERY, offer(workout = true, yesterday = true))
        assertEquals(RoutineOffer.DONE, offer(workout = true, today = true, yesterday = true))
        assertEquals(RoutineOffer.NONE, offer(RoutineRules(restDays = false), rest = true))
        assertEquals(RoutineOffer.SUGGESTED, offer(RoutineRules(restDays = false), workout = true))
        assertEquals(RoutineOffer.NONE, offer(RoutineRules(afterWorkouts = false), workout = true))
        assertEquals(RoutineOffer.DONE, offer(RoutineRules(false, false), rest = true, today = true))
    }

    @Test fun `stretches change side halfway`() {
        val stretch = RestRoutines.steps(RestRoutine.A).last()
        assertFalse(RestRoutines.onSecondSide(stretch, 29_999))
        assertTrue(RestRoutines.onSecondSide(stretch, 30_000))
    }

    @Test fun `offered on planned rest days only`() {
        val ov = WeekOverrides(monday, unavailable = setOf(monday.plusDays(1)), makeupAccepted = false)
        val offered = TrainingCalendar(monday, profile, emptyList(), ov).week(monday).filter { it.offersRoutine }.map { it.date.dayIndex() }
        assertEquals(listOf(3, 6), offered, "not on the unavailable Tuesday")
        assertFalse(TrainingCalendar(monday, profile, emptyList(), null).day(profile.programStart.minusDays(1)).offersRoutine, "before the program")
        val rest = TrainingCalendar(monday, profile.copy(deloadRest = true, movedDeload = monday), emptyList(), null)
        assertEquals(7, rest.week(monday).count { it.offersRoutine }, "every day of a deload week of full rest")
    }

    @Test fun `openers rotate, without jumping jacks on Speed days`() {
        val c = TrainingCalendar(monday, profile, emptyList(), null)
        val plans = (0L..41L).mapNotNull { c.buildSession(monday.plusDays(it), emptyMap()) }
        plans.zipWithNext { a, b -> assertTrue(a.warmupRotation != b.warmupRotation) }
        assertEquals(setOf(0, 1, 2), plans.map { it.warmupRotation }.toSet())
        assertTrue(plans.filter { it.dayType == DayType.SPEED }.none { p -> p.warmup.any { it.title == "Jumping jacks" } })
    }

    @Test fun `the rest-day reminder comes only with the routine`() {
        val day = NotificationDay(
            date = monday, type = DayType.REST, estimatedMinutes = 0, pedalStartBpm = null, sessionDone = false, weekReviewPending = false,
            reviewChanges = 0, benchmarkJustUnlockedFor = null, deloadStarts = false, cycleStarts = false, routineMinutes = 10,
        )
        val prefs = NotificationPrefs(enabled = NotificationType.entries.toSet())
        assertEquals("Rest day · ~10 min", NotificationPlanner.plan(day, prefs).single().title)
        assertEquals(listOf(NotificationAction.START), NotificationPlanner.plan(day, prefs).single().actions)
        assertTrue(NotificationPlanner.plan(day.copy(routineMinutes = null), prefs).isEmpty(), "done, done yesterday or switched off")
    }

    @Test fun `figures stay on the board with limbs of a steady length`() {
        val all = Warmup.openers.flatten().mapNotNull { it.figure } + RestRoutine.entries.flatMap { it.exercises }.map { it.figure }
        all.forEach { f ->
            f.poses.forEach { p ->
                val joints = listOf(p.head, p.shoulder, p.hip) + p.nearArm + p.farArm + p.nearLeg + p.farLeg
                assertTrue(joints.all { it.x in 5f..145f && it.y in 0f..Figure.FLOOR }, "$p")
                listOf(p.nearLeg, p.farLeg).forEach { leg ->
                    listOf(p.hip to leg[0], leg[0] to leg[1]).forEach { (a, b) -> assertTrue(hypot(a.x - b.x, a.y - b.y) in 15f..26f, "$a $b") }
                }
            }
            assertEquals(f.at(0.0), f.at(1.0))
        }
    }
}
