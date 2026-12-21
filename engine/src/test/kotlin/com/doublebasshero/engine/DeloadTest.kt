package com.doublebasshero.engine

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Moving the deload week and resting it completely (§3.12). */
class DeloadTest {
    private val start = LocalDate.of(2026, 10, 5) // Monday
    private fun week(n: Int): LocalDate = start.plusWeeks(n - 1L)
    private val cycle = Cycle(start)

    // ---------- moving it ----------

    @Test fun `an earlier deload shortens the cycle, and a regular one follows`() {
        val c = cycle.moveDeload(today = week(2), to = week(3))
        assertEquals(2, c.weekIndex(week(2)))
        assertEquals(2, c.hardWeeks(week(2)))
        assertFalse(c.isDeload(week(2)))
        assertTrue(c.isDeload(week(3)))
        assertEquals(1, c.weekIndex(week(4)))
        assertFalse(c.isDeload(week(4)))
        assertEquals(3, c.hardWeeks(week(4)))
        assertTrue(c.isDeload(week(7)))
    }

    @Test fun `a later deload makes the cycle longer`() {
        val c = cycle.moveDeload(today = week(4), to = week(6))
        assertFalse(c.isDeload(week(4)))
        assertEquals(5, c.weekIndex(week(5)))
        assertEquals(5, c.hardWeeks(week(5)))
        assertTrue(c.isDeload(week(6)))
        assertEquals(1, c.weekIndex(week(7)))
    }

    @Test fun `the deload moves from the current week to two weeks after the usual one`() {
        assertEquals(week(2)..week(6), cycle.moveRange(week(2).plusDays(3)))
        assertEquals(week(2), cycle.moveDeload(week(2), week(1)).deloadFor(week(2)))
        assertEquals(week(6), cycle.moveDeload(week(2), week(9)).deloadFor(week(2)))
    }

    @Test fun `moving works in a later cycle than the one saved`() {
        val c = cycle.moveDeload(today = week(10), to = week(10))
        assertTrue(c.isDeload(week(10)))
        assertEquals(2, c.weekIndex(week(10)))
        assertEquals(1, c.weekIndex(week(11)))
        assertEquals(week(12), cycle.usualDeloadFor(week(10)))
    }

    @Test fun `back on the usual week it isn't moved any more`() {
        val moved = cycle.moveDeload(week(2), week(3))
        assertEquals(week(4), moved.usualDeloadFor(week(2)))
        assertNull(moved.moveDeload(week(2), week(4)).movedDeload)
    }

    @Test fun `once the usual week is over, a later deload can't go back to it`() {
        val c = cycle.moveDeload(week(4), week(6)).moveDeload(today = week(5), to = week(4))
        assertTrue(c.isDeload(week(5)))
    }

    @Test fun `after a moved deload ends the next cycle is regular`() {
        val c = cycle.moveDeload(week(2), week(2)).rollover(week(2), sessionsDone = 0)
        assertEquals(Cycle(week(3)), c)
        assertTrue(c.isDeload(week(6)))
    }

    @Test fun `a short week restarts the cycle but keeps the moved deload`() {
        val moved = cycle.moveDeload(week(1), week(3))
        val c = moved.rollover(week(1), sessionsDone = 1)
        assertEquals(1, c.weekIndex(week(2)))
        assertEquals(1, c.hardWeeks(week(2)))
        assertTrue(c.isDeload(week(3)))
        assertTrue(moved.rollover(week(2), sessionsDone = 1).isDeload(week(3)), "even right before it")
    }

    @Test fun `the week a deload is moved to is not reviewed`() {
        assertFalse(cycle.moveDeload(week(2), week(2)).reviewApplies(week(2), sessionsDone = 5))
        assertTrue(cycle.moveDeload(week(4), week(5)).reviewApplies(week(4), sessionsDone = 5))
    }

    // ---------- full rest ----------

    private val wed = week(4).plusDays(2)
    private val l4 = Levels.byNumber(4)
    private val profile = Profile(
        trueBpm = 112, restDays = setOf(3, 6), programStart = start, cycleStart = start,
        benchmarkUnlocked = false, deloadRest = true,
    )

    private fun saved(date: LocalDate, type: DayType, deload: Boolean) = SavedSession(
        type, SessionResult(date, type, 4, deload, false, l4.exercises.map { ExerciseResult(it, listOf(SetResult(112, FormRating.CLEAN))) }),
    )

    private fun letters(c: TrainingCalendar, weekStart: LocalDate) = c.week(weekStart).joinToString("") { it.type.letter.toString() }

    @Test fun `a rested deload week has no sessions, skips or make-ups`() {
        val c = TrainingCalendar(wed, profile, emptyList(), WeekOverrides(week(4), skipped = setOf(wed), unavailable = setOf(wed.plusDays(2))))
        assertEquals("RRRRRRR", letters(c, week(4)))
        assertTrue(c.week(week(4)).all { it.state == DayState.REST && it.restWeek && it.deload && !it.canStart })
        assertFalse(c.currentWeek.makeupPending)
        assertEquals(0, c.currentWeek.sessionCount)
        assertNull(c.buildSession(wed, emptyMap()))
        assertEquals("SHEREER", letters(c, week(5)), "hard weeks don't change")
    }

    @Test fun `off, the deload week keeps its light sessions`() {
        val c = TrainingCalendar(week(4), profile.copy(deloadRest = false), emptyList(), null)
        assertEquals("SHEREER", letters(c, week(4)))
        assertFalse(c.day(week(4)).restWeek)
    }

    @Test fun `switched on mid-week, done sessions stay`() {
        val c = TrainingCalendar(wed, profile, listOf(saved(week(4), DayType.SPEED, deload = true)), null)
        assertEquals("SRRRRRR", letters(c, week(4)))
        assertEquals(DayState.DONE, c.day(week(4)).state)
        assertEquals(1, c.currentWeek.sessionCount)
    }

    @Test fun `a past week was rested only if it is recorded, whatever the switch says`() {
        val later = week(6)
        val on = TrainingCalendar(later, profile, emptyList(), null)
        assertEquals(DayState.SKIPPED, on.day(week(4)).state)
        val off = TrainingCalendar(later, profile.copy(deloadRest = false, cycleStart = later, restWeeks = setOf(week(4))), emptyList(), null)
        assertEquals(DayState.REST, off.day(week(4)).state, "even after the cycle restarted")
        assertTrue(off.day(week(4)).deload)
    }

    @Test fun `a hard session done before the week became the deload looks as played`() {
        val moved = profile.copy(cycleStart = start, movedDeload = week(2), deloadRest = false)
        val c = TrainingCalendar(week(2).plusDays(1), moved, listOf(saved(week(2), DayType.SPEED, deload = false)), null)
        assertFalse(c.day(week(2)).deload)
        assertTrue(c.day(week(2).plusDays(1)).deload)
        assertTrue(c.buildSession(week(2).plusDays(1), emptyMap())!!.deload)
    }

    @Test fun `the benchmark waits for the first training day after the rest week`() {
        val c = TrainingCalendar(week(4), profile.copy(benchmarkUnlocked = true), emptyList(), null)
        assertEquals(week(5), c.benchmarkDay)
    }

    // ---------- notifications ----------

    private val monday = NotificationDay(
        date = week(4), type = DayType.REST, estimatedMinutes = 0, pedalStartBpm = null, sessionDone = false,
        weekReviewPending = false, reviewChanges = 0, benchmarkJustUnlockedFor = null, deloadStarts = true, cycleStarts = false,
        deloadRest = true,
    )

    @Test fun `a rested deload week is announced, with nothing to start`() {
        val n = NotificationPlanner.plan(monday, NotificationPrefs()).single()
        assertEquals("Deload week: full rest, no sessions.", n.text)
        assertTrue(n.actions.isEmpty())
    }

    @Test fun `a new cycle is announced with its real length`() {
        val day = monday.copy(deloadStarts = false, cycleStarts = true, deloadRest = false, hardWeeks = 2)
        assertEquals("New cycle: week 1 of 2.", NotificationPlanner.plan(day, NotificationPrefs()).single().text)
    }
}
