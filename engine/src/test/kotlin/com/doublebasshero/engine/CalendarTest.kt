package com.doublebasshero.engine

import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CalendarTest {
    private val today = LocalDate.of(2026, 10, 21) // Wednesday
    private val l4 = Levels.byNumber(4)
    private val profile = Profile(
        trueBpm = 112, restDays = setOf(3, 6),
        programStart = LocalDate.of(2026, 10, 5), cycleStart = LocalDate.of(2026, 10, 5),
        benchmarkUnlocked = false,
    )

    private fun saved(date: LocalDate, type: DayType, top: Int = 112) = SavedSession(
        slot = type,
        result = SessionResult(date, type, 4, false, false, l4.exercises.map { ExerciseResult(it, listOf(SetResult(top - 2, FormRating.CLEAN, 2), SetResult(top, FormRating.CLEAN))) }),
    )

    private val thisWeek = listOf(saved(LocalDate.of(2026, 10, 19), DayType.SPEED), saved(LocalDate.of(2026, 10, 20), DayType.HYBRID))

    private fun cal(sessions: List<SavedSession> = thisWeek, p: Profile = profile, ov: WeekOverrides? = null) =
        TrainingCalendar(today, p, sessions, ov)

    @Test fun `current week shows done days and today's Endurance`() {
        val c = cal()
        val week = c.week(today.weekStart())
        assertEquals("SHEREER", week.map { it.type.letter }.joinToString(""))
        assertEquals(DayState.DONE, week[0].state)
        assertTrue(c.day(today).canStart)
        assertEquals(3, c.day(today).cycleWeek)
    }

    @Test fun `past training days without a session are skipped`() {
        val c = cal(sessions = emptyList())
        assertEquals(DayState.SKIPPED, c.day(LocalDate.of(2026, 10, 13)).state)
        assertEquals(DayState.REST, c.day(LocalDate.of(2026, 10, 15)).state)
        assertEquals(DayState.REST, c.day(LocalDate.of(2026, 10, 1)).state, "before the program")
    }

    @Test fun `a make-up declined for Monday is asked again for Friday`() {
        val tue = LocalDate.of(2026, 12, 15)
        val p = profile.copy(restDays = setOf(0, 4), programStart = LocalDate.of(2026, 11, 2), cycleStart = LocalDate.of(2026, 12, 14))
        val lastSunday = saved(LocalDate.of(2026, 12, 13), DayType.ENDURANCE)
        val ov = WeekOverrides(tue.weekStart(), unavailable = setOf(tue), makeupAccepted = false, makeupDays = setOf(LocalDate.of(2026, 12, 14)))
        val week = TrainingCalendar(tue, p, listOf(lastSunday), ov).currentWeek
        assertEquals(listOf(4), week.makeupCandidates)
        assertTrue(week.makeupPending)
    }

    @Test fun `deload sessions don't count toward the two-week form`() {
        val deload = SavedSession(
            slot = DayType.ENDURANCE,
            result = SessionResult(LocalDate.of(2026, 10, 12), DayType.ENDURANCE, 4, true, false, listOf(ExerciseResult(Exercise.FLOOR_HIP, List(4) { SetResult(112, FormRating.BROKEN) }))),
        )
        val recent = cal(sessions = thisWeek + deload).recentRatings()
        assertEquals(List(4) { FormRating.CLEAN }, recent[Exercise.FLOOR_HIP])
    }

    @Test fun `next week is a deload`() {
        val c = cal()
        assertTrue(c.day(LocalDate.of(2026, 10, 28)).deload)
        val plan = c.buildSession(LocalDate.of(2026, 10, 28), emptyMap())!!
        assertTrue(plan.deload)
        assertTrue(plan.noPedals, "deload weeks are floor-only")
        assertEquals(NoPedals.exercises(l4), plan.exercises.map { it.exercise })
        assertTrue(plan.exercises.all { it.sets == 2 })
        assertTrue(c.day(LocalDate.of(2026, 10, 28)).noPedals.not(), "no-pedals mode itself stays off")
    }

    @Test fun `maxed Speed days stay Speed days`() {
        val c = cal(sessions = listOf(saved(LocalDate.of(2026, 10, 19), DayType.SPEED, top = 119), saved(LocalDate.of(2026, 10, 20), DayType.HYBRID)))
        val nextMonday = c.day(LocalDate.of(2026, 10, 26))
        assertEquals(DayType.SPEED, nextMonday.slot)
        assertEquals(DayType.SPEED, nextMonday.type)
        assertEquals(DayType.SPEED, c.buildSession(LocalDate.of(2026, 10, 26), emptyMap())!!.dayType)
        assertNotNull(c.balancedSets(DayType.SPEED, emptyMap()))
    }

    @Test fun `a Speed slot played as Endurance gives Speed back to the rest of the week`() {
        val monday = saved(LocalDate.of(2026, 10, 19), DayType.ENDURANCE).copy(slot = DayType.ENDURANCE)
        val week = cal(sessions = listOf(monday, saved(LocalDate.of(2026, 10, 20), DayType.HYBRID))).week(today.weekStart())
        assertEquals(1, week.count { it.type == DayType.SPEED && it.date >= today })
        assertEquals(3, week.count { it.type == DayType.ENDURANCE })
    }

    @Test fun `unlocked benchmark goes on the next fresh day`() {
        val c = cal(p = profile.copy(benchmarkUnlocked = true))
        assertEquals(LocalDate.of(2026, 10, 23), c.benchmarkDay)
        assertEquals(DayType.BENCHMARK, c.day(LocalDate.of(2026, 10, 23)).type)
        assertNull(cal().benchmarkDay)
    }

    @Test fun `skipping today suggests Thursday`() {
        val ov = WeekOverrides(today.weekStart(), skipped = setOf(today))
        val c = cal(ov = ov)
        assertTrue(c.currentWeek.makeupPending)
        assertEquals(DayState.MAKEUP, c.day(LocalDate.of(2026, 10, 22)).state)
        assertEquals(DayType.ENDURANCE, c.day(LocalDate.of(2026, 10, 22)).type)
    }

    @Test fun `notifications merge into one morning message plus the evening check`() {
        val day = NotificationDay(
            date = LocalDate.of(2026, 10, 26), type = DayType.SPEED, estimatedMinutes = 38, pedalStartBpm = 110,
            sessionDone = false, weekReviewPending = true, reviewChanges = 3, benchmarkJustUnlockedFor = null,
            deloadStarts = true, cycleStarts = false,
        )
        val prefs = NotificationPrefs(reminderTimes = List(7) { if (it >= 5) LocalTime.of(9, 0) else LocalTime.of(18, 0) })
        val n = NotificationPlanner.plan(day, prefs)
        assertEquals(2, n.size)
        assertEquals("Week review ready · Speed day · ~38 min", n[0].title)
        assertEquals(LocalTime.of(18, 0), n[0].time)
        assertEquals(LocalTime.of(21, 0), n[1].time)
        val sat = NotificationPlanner.plan(day.copy(date = LocalDate.of(2026, 10, 31), weekReviewPending = false, deloadStarts = false), prefs)
        assertEquals(LocalTime.of(9, 0), sat[0].time)
        val rest = NotificationPlanner.plan(day.copy(type = DayType.REST, weekReviewPending = false, deloadStarts = false), prefs)
        assertTrue(rest.isEmpty(), "no reminder on a rest day without the routine")
        val done = NotificationPlanner.plan(day.copy(sessionDone = true, weekReviewPending = false, deloadStarts = false), prefs)
        assertTrue(done.isEmpty())
    }

    private val hd = Exercise.FLOOR_HEEL_DOWN
    private val stepped = LocalDate.of(2026, 10, 12)

    @Test fun `comeback test on the next fresh day`() {
        val sb = mapOf(hd to StepBack(1, stepped, true))
        val c = cal(p = profile.copy(stepBacks = sb))
        val day = c.comebackDay(hd)
        assertEquals(LocalDate.of(2026, 10, 23), day, "Friday, after the Thursday rest")
        assertEquals(setOf(hd), c.comebacksOn(day!!))
        assertEquals(emptySet(), c.comebacksOn(today))
        val steps = SessionRunner.steps(c.buildSession(day, emptyMap())!!)
        assertEquals(Step.ComebackTest(hd, 100, 3, 4), steps.filterIsInstance<Step.ComebackTest>().single())
        assertTrue(SessionRunner.steps(c.buildSession(today, emptyMap())!!).none { it is Step.ComebackTest })
        assertNull(cal(p = profile.copy(stepBacks = sb.mapValues { it.value.copy(comebackUnlocked = false) })).comebackDay(hd))
        assertNull(cal().comebackDay(hd), "not stepped back")
    }

    @Test fun `pedal comeback waits for pedals, floor comeback doesn't`() {
        val p = profile.copy(
            noPedals = true,
            stepBacks = mapOf(Exercise.PEDAL_NORMAL to StepBack(1, stepped, true), hd to StepBack(1, stepped, true)),
        )
        val c = cal(p = p)
        assertNull(c.comebackDay(Exercise.PEDAL_NORMAL))
        assertEquals(LocalDate.of(2026, 10, 23), c.comebackDay(hd))
    }

    @Test fun `Speed at every exercise's own cap stays Speed`() {
        val monday = LocalDate.of(2026, 10, 19)
        val speed = SavedSession(
            slot = DayType.SPEED,
            result = SessionResult(monday, DayType.SPEED, 4, false, false, l4.exercises.map {
                val top = if (it == hd) 99 else 119
                ExerciseResult(it, listOf(SetResult(top - 4, FormRating.CLEAN, 4), SetResult(top, FormRating.CLEAN)))
            }),
        )
        val sessions = listOf(speed, saved(LocalDate.of(2026, 10, 20), DayType.HYBRID))
        val c = cal(sessions = sessions, p = profile.copy(stepBacks = mapOf(hd to StepBack(1, stepped))))
        assertEquals(DayType.SPEED, c.day(LocalDate.of(2026, 10, 26)).type)
        val plan = c.buildSession(today, emptyMap())!!
        assertEquals(99, plan.capOf(hd))
        assertEquals(99, plan.exercises.first { it.exercise == hd }.startBpm)
    }
}
