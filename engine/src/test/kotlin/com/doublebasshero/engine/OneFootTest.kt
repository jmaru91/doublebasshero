package com.doublebasshero.engine

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** One foot at a time (§3.13c). */
class OneFootTest {
    private val l4 = Levels.byNumber(4)
    private val mon = LocalDate.of(2026, 10, 19)

    private fun plan(type: DayType, bpm: Int = 100, deload: Boolean = false, ratings: Map<Exercise, List<FormRating>> = emptyMap()) =
        SessionBuilder.build(l4, type, type, bpm, emptyMap(), ratings, prioritizeWeak = true, deload = deload, noPedals = true, oneFoot = true)

    /** The runner standing at set [set] of the first exercise. */
    private fun at(p: SessionPlan, set: Int): RunnerState {
        val s = SessionRunner.start(p)
        return s.copy(index = s.steps.indexOfFirst { it is Step.Work && it.set == set })
    }

    @Test fun `endurance switches at half the set and alternates the first foot`() {
        val p = plan(DayType.ENDURANCE)
        val first = at(p, 1)
        // 100 BPM: a bar is 2.4 s, so the switch falls exactly on 1:00 (bar 25).
        assertEquals(Foot.LEFT, SessionRunner.foot(first, 0))
        assertEquals(Foot.LEFT, SessionRunner.foot(first, 59_900))
        assertEquals(Foot.RIGHT, SessionRunner.foot(first, 60_100))
        assertEquals(Foot.RIGHT, SessionRunner.foot(at(p, 2), 0))
        assertEquals(Foot.LEFT, SessionRunner.foot(at(p, 2), 60_100))
        assertEquals(Foot.LEFT, SessionRunner.footToAnnounce(first, 57_000))
        assertEquals(Foot.RIGHT, SessionRunner.footToAnnounce(first, 57_700), "one bar of warning")
    }

    @Test fun `the last set is for both feet`() {
        val p = plan(DayType.ENDURANCE)
        val last = at(p, 4)
        assertEquals(4, (last.step as Step.Work).of)
        assertFalse(SessionRunner.isOneFoot(p, last.step))
        assertNull(SessionRunner.foot(last, 0))
        assertNull(SessionRunner.footToAnnounce(last, 60_000))
    }

    @Test fun `speed takes turns burst by burst`() {
        val s = at(plan(DayType.SPEED), 1)
        // 16 beats at 100 BPM = 9.6 s; the burst is the first 2.4 s.
        assertEquals(Foot.LEFT, SessionRunner.foot(s, 1_000))
        assertEquals(Foot.RIGHT, SessionRunner.footToAnnounce(s, 2_500), "named as the rest begins")
        assertEquals(Foot.RIGHT, SessionRunner.foot(s, 9_700))
        assertEquals(Foot.LEFT, SessionRunner.foot(s, 12_100))
        // 2:00 holds 12.5 patterns: the 13th burst (left, at 115.2 s) is the last, nothing follows it.
        assertEquals(Foot.LEFT, SessionRunner.foot(s, 119_000))
    }

    @Test fun `hybrid switches between patterns`() {
        // 100 BPM: the 8-beat pattern is 4.8 s, half the set is 12.5 patterns → the switch is at 62.4 s.
        val s = at(plan(DayType.HYBRID), 1)
        assertEquals(Foot.LEFT, SessionRunner.foot(s, 62_300))
        assertEquals(Foot.RIGHT, SessionRunner.foot(s, 62_500))
    }

    @Test fun `speed after a pause restarts with the foot whose turn it was`() {
        val s = at(plan(DayType.SPEED), 1)
        // Paused 1 s into the right foot's burst: the burst starts over with the right foot.
        val burst = SessionRunner.footOnResume(s, 10_600)
        assertEquals(Foot.RIGHT, burst)
        assertEquals(Foot.RIGHT, SessionRunner.foot(s, 12_900, 10_600, burst))
        assertEquals(Foot.LEFT, SessionRunner.foot(s, 13_100, 10_600, burst))
        // Paused in the rest after the left foot's burst: the right foot, already named, plays next.
        val rest = SessionRunner.footOnResume(s, 5_000)
        assertEquals(Foot.RIGHT, rest)
        assertEquals(Foot.RIGHT, SessionRunner.footToAnnounce(s, 2_500, 5_000, rest), "still counting in")
        assertEquals(Foot.RIGHT, SessionRunner.foot(s, 5_000, 5_000, rest))
        assertEquals(Foot.LEFT, SessionRunner.foot(s, 7_500, 5_000, rest))
        // Paused again 1 s into the next burst (left, at 14.6 s).
        assertEquals(Foot.LEFT, SessionRunner.footOnResume(s, 15_600, 5_000, rest))
        // The rest after the last burst names nobody, but resuming there plays one more.
        assertEquals(Foot.LEFT, SessionRunner.foot(s, 119_000))
        assertEquals(Foot.RIGHT, SessionRunner.footOnResume(s, 119_000))
    }

    @Test fun `endurance after a pause switches with the restarted pattern`() {
        val s = at(plan(DayType.ENDURANCE), 1)
        assertEquals(Foot.RIGHT, SessionRunner.foot(s, 70_000, patternFromMs = 70_000))
        assertEquals(Foot.LEFT, SessionRunner.foot(s, 50_000, patternFromMs = 50_000))
        assertEquals(Foot.RIGHT, SessionRunner.foot(s, 61_500, patternFromMs = 50_000))
    }

    @Test fun `resuming around half the set never names the wrong foot while counting in`() {
        val s = at(plan(DayType.ENDURANCE), 1)
        for (from in listOf(59_000L, 60_050L)) {
            // The clock restarts one count-in bar (plus the metronome's lead) before the pattern.
            for (t in from - 2_520..from step 50) {
                assertEquals(Foot.RIGHT, SessionRunner.footToAnnounce(s, t, patternFromMs = from), "paused at $from, clock at $t")
            }
        }
        // The switch is still a bar away: the foot is named one bar before it, not earlier.
        assertEquals(Foot.LEFT, SessionRunner.footToAnnounce(s, 56_900, patternFromMs = 57_000))
        assertEquals(Foot.RIGHT, SessionRunner.footToAnnounce(s, 57_010, patternFromMs = 57_000))
    }

    @Test fun `no ramp and no balancing, sets still rated`() {
        val ratings = mapOf(Exercise.FLOOR_HIP to List(8) { FormRating.BROKEN }) +
            listOf(Exercise.FLOOR_HEEL_UP, Exercise.FLOOR_HEEL_DOWN).associateWith { List(8) { FormRating.CLEAN } }
        val p = plan(DayType.ENDURANCE, ratings = ratings)
        assertEquals(listOf(4, 4, 4), p.exercises.map { it.sets })
        p.exercises.forEach { assertEquals(it.startBpm, SessionBuilder.projectedTop(p, it)) }
        var s = SessionRunner.advance(at(p, 1))
        assertTrue(SessionRunner.waitsForAnswer(s))
        s = SessionRunner.advance(SessionRunner.rate(s, FormRating.CLEAN))
        assertEquals(2, (s.step as Step.Work).set)
        assertEquals(100, SessionRunner.bpm(s))
        assertTrue(SessionRunner.toResult(s, mon, partial = true).oneFoot)
    }

    private fun result(type: DayType, bpm: Int, oneFoot: Boolean, exercises: List<Exercise> = l4.exercises, day: Long = 0) = SessionResult(
        mon.plusDays(day), type, 4, false, false,
        exercises.map { ExerciseResult(it, listOf(SetResult(bpm, FormRating.CLEAN), SetResult(bpm, FormRating.CLEAN))) }, oneFoot,
    )

    @Test fun `the review holds the start BPMs`() {
        val floor = NoPedals.exercises(l4)
        val week = listOf(result(DayType.ENDURANCE, 112, true, floor))
        val recs = WeeklyReview.recommend(l4, 112, emptyMap(), week).filter { it.dayType == DayType.ENDURANCE }.associateBy { it.exercise }
        floor.forEach {
            assertEquals(0, recs.getValue(it).delta)
            assertEquals(ReviewReason.OneFoot, recs.getValue(it).reason)
        }
        assertEquals(ReviewReason.NoSession, recs.getValue(Exercise.PEDAL_NORMAL).reason)
        // A two-foot session in the same week is reviewed as usual.
        val mixed = WeeklyReview.recommend(l4, 112, emptyMap(), week + result(DayType.ENDURANCE, 112, false, day = 4))
        assertEquals(2, mixed.first { it.exercise == Exercise.FLOOR_HIP && it.dayType == DayType.ENDURANCE }.delta)
    }

    @Test fun `one-foot results don't reach the cap rules`() {
        assertEquals(l4.exercises.toSet(), CapRules.atCap(l4, DayType.SPEED, listOf(result(DayType.SPEED, 119, false))))
        assertEquals(emptySet(), CapRules.atCap(l4, DayType.SPEED, listOf(result(DayType.SPEED, 119, true))))
        assertFalse(CapRules.benchmarkUnlocked(l4, listOf(result(DayType.ENDURANCE, 119, true))))
    }

    @Test fun `the option follows no-pedals mode and its return date`() {
        val today = LocalDate.of(2026, 10, 21)
        val back = LocalDate.of(2026, 10, 26)
        val profile = Profile(
            trueBpm = 112, restDays = setOf(3, 6), programStart = LocalDate.of(2026, 10, 5), cycleStart = LocalDate.of(2026, 10, 12),
            benchmarkUnlocked = false, noPedals = true, noPedalsUntil = back, oneFoot = true,
        )
        fun cal(p: Profile) = TrainingCalendar(today, p, emptyList(), WeekOverrides(today.weekStart(), makeupAccepted = false))
        assertTrue(assertNotNull(cal(profile).buildSession(today, emptyMap())).oneFoot)
        assertFalse(profile.oneFootOn(back))
        assertFalse(assertNotNull(cal(profile.copy(noPedals = false)).buildSession(today, emptyMap())).oneFoot)
        val stepped = profile.copy(noPedalsUntil = null, stepBacks = mapOf(Exercise.FLOOR_HIP to StepBack(1, LocalDate.of(2026, 10, 5), true)))
        assertNull(cal(stepped).comebackDay(Exercise.FLOOR_HIP))
        assertNotNull(cal(stepped.copy(oneFoot = false)).comebackDay(Exercise.FLOOR_HIP))
    }
}
