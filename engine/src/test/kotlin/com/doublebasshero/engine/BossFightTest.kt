package com.doublebasshero.engine

import com.doublebasshero.engine.RestKind.FINAL
import com.doublebasshero.engine.RestKind.SWITCH_EXERCISE
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BossFightTest {
    private val l4 = Levels.byNumber(4)
    private val day = LocalDate.of(2026, 11, 27)
    private val hd = Exercise.FLOOR_HEEL_DOWN

    /** Advances until the current step matches [pred] (the current step itself is skipped first). */
    private fun playTo(state: RunnerState, pred: (Step) -> Boolean = { it is Step.Rest }): RunnerState {
        var s = SessionRunner.advance(state)
        while (!s.finished && !pred(s.step!!)) s = SessionRunner.advance(s)
        return s
    }

    private fun boss(level: Level = l4) = SessionBuilder.benchmark(level, level.benchmarkBpm, level.minBpm, placement = false)

    @Test fun `boss fight plays every exercise for 4 minutes`() {
        val steps = SessionRunner.steps(boss())
        val tests = steps.filterIsInstance<Step.BenchmarkTest>()
        assertEquals(l4.exercises, tests.map { it.exercise })
        assertTrue(tests.all { it.bpm == 120 })
        assertEquals(listOf(1, 2, 3, 4), tests.map { it.index })
        val rests = steps.filterIsInstance<Step.Rest>()
        assertEquals(listOf(SWITCH_EXERCISE, SWITCH_EXERCISE, SWITCH_EXERCISE, FINAL), rests.map { it.kind })
        assertTrue(rests.all { it.test })
        assertEquals(1, SessionRunner.steps(boss(Levels.byNumber(8))).count { it is Step.BenchmarkTest }, "level 8: Pedal Normal only")
    }

    @Test fun `placement test is unchanged`() {
        val steps = SessionRunner.steps(SessionBuilder.benchmark(l4, 112, 112, placement = true))
        assertEquals(listOf<Step>(Step.BenchmarkTest(112)), steps)
    }

    @Test fun `boss fight ends at the first failed exercise`() {
        var s = SessionRunner.start(boss())
        s = playTo(s) // rest after Floor Hip
        assertTrue(SessionRunner.waitsForAnswer(s), "the boss fight waits for the answer")
        assertFalse(SessionRunner.waitsForAnswer(SessionRunner.answerTest(s, true)))
        s = SessionRunner.advance(SessionRunner.answerTest(s, true))
        s = playTo(s) // rest after Floor Heel-Up
        assertTrue(SessionRunner.restOver(SessionRunner.answerTest(s, true), Rests.LONG_SEC * 1000L), "clean: the next exercise starts by itself")
        assertFalse(SessionRunner.restOver(SessionRunner.answerTest(s, false), 600_000), "lost: no next exercise, wait for See result")
        s = SessionRunner.advance(SessionRunner.answerTest(s, false))
        assertTrue(s.finished)
        assertFalse(SessionRunner.bossWon(s))
        assertEquals(mapOf(Exercise.FLOOR_HIP to true, Exercise.FLOOR_HEEL_UP to false), s.tests)
    }

    @Test fun `boss fight unanswered counts as lost`() {
        var s = playTo(SessionRunner.start(boss()))
        s = SessionRunner.advance(s)
        assertTrue(s.finished)
        assertFalse(SessionRunner.bossWon(s))
    }

    @Test fun `boss fight won when every exercise is clean`() {
        var s = SessionRunner.start(boss())
        repeat(4) {
            s = playTo(s)
            s = SessionRunner.answerTest(s, true)
        }
        s = SessionRunner.advance(s)
        assertTrue(s.finished)
        assertTrue(SessionRunner.bossWon(s))
    }

    @Test fun `answering only works on a test rest`() {
        val s = SessionRunner.start(boss())
        assertEquals(s, SessionRunner.answerTest(s, true))
    }

    @Test fun `comeback test replaces the exercise's sets`() {
        val sb = mapOf(hd to StepBack(1, day, true))
        val plan = SessionBuilder.build(l4, DayType.SPEED, DayType.SPEED, 112, emptyMap(), emptyMap(), false, false, stepBacks = sb, comebacks = setOf(hd))
        val steps = SessionRunner.steps(plan)
        assertEquals(listOf(Step.ComebackTest(hd, 100, 3, 4)), steps.filterIsInstance<Step.ComebackTest>())
        assertTrue(steps.none { it is Step.Work && it.exercise == hd })
        val i = steps.indexOfFirst { it is Step.ComebackTest }
        assertEquals(Step.Rest(SWITCH_EXERCISE, Exercise.FLOOR_HEEL_UP, null), steps[i - 1], "long rest before")
        assertEquals(Step.Rest(SWITCH_EXERCISE, hd, null, test = true), steps[i + 1], "long rest after, with the question")
        assertEquals(Benchmark.DURATION_SEC, SessionRunner.hintSeconds(plan, steps[i]))
        assertEquals(Patterns.forDay(DayType.BENCHMARK), SessionRunner.pattern(SessionRunner.start(plan).copy(index = i)))
        assertEquals(100, SessionRunner.bpm(SessionRunner.start(plan).copy(index = i)))
        assertEquals(9, SessionRunner.start(plan).setsTotal, "the test isn't a set")
    }

    @Test fun `comeback test answered or not`() {
        val sb = mapOf(hd to StepBack(1, day, true))
        val plan = SessionBuilder.build(l4, DayType.SPEED, DayType.SPEED, 112, emptyMap(), emptyMap(), false, false, stepBacks = sb, comebacks = setOf(hd))
        val atRest = playTo(SessionRunner.start(plan)) { it is Step.Rest && it.test }
        assertTrue(SessionRunner.waitsForAnswer(atRest), "the comeback test waits for its answer")
        assertFalse(SessionRunner.waitsForAnswer(SessionRunner.answerTest(atRest, false)), "No is an answer too")
        val unanswered = SessionRunner.advance(atRest)
        assertNull(unanswered.tests[hd])
        assertFalse(unanswered.finished, "a comeback test never ends the session")
        assertEquals(true, SessionRunner.answerTest(atRest, true).tests[hd])
        assertNull(SessionRunner.advance(atRest).sets[hd], "nothing logged as a set")
    }

    @Test fun `stepped-back exercise ramps up to its own cap`() {
        val plan = SessionBuilder.build(l4, DayType.SPEED, DayType.SPEED, 112, emptyMap(), emptyMap(), false, false, stepBacks = mapOf(hd to StepBack(1, day)))
        assertEquals(99, plan.capOf(hd))
        assertEquals(119, plan.capOf(Exercise.FLOOR_HIP))
        assertEquals(99, plan.exercises.first { it.exercise == hd }.startBpm, "112 coerced to 99")
        assertEquals(99, SessionBuilder.projectedTop(plan, plan.exercises.first { it.exercise == hd }))
        var s = playTo(SessionRunner.start(plan)) { it is Step.Rest && it.ratedExercise == hd }
        s = SessionRunner.rate(s, FormRating.CLEAN)
        assertEquals(99, SessionRunner.nextBpm(s))
    }

    @Test fun `comeback exercise is never the weak spot that day`() {
        val sb = mapOf(hd to StepBack(1, day, true))
        val ratings = l4.exercises.associateWith { if (it == hd) List(6) { FormRating.BROKEN } else List(6) { FormRating.CLEAN } }
        val plan = SessionBuilder.build(l4, DayType.ENDURANCE, DayType.ENDURANCE, 112, emptyMap(), ratings, true, false, stepBacks = sb, comebacks = setOf(hd))
        assertFalse(plan.exercises.first { it.exercise == hd }.weak)
    }

    @Test fun `old snapshot without the new fields still decodes`() {
        val old = """{"plan":{"level":4,"dayType":"BENCHMARK","slot":"SPEED","deload":false,"warmupBpm":72,"withWarmup":true,"exercises":[],"benchmarkBpm":120},
            "steps":[{"type":"com.doublebasshero.engine.Step.BenchmarkTest","bpm":120}],"index":0,"bpm":{},"nextBpm":{},"sets":{}}"""
        val r = Json { ignoreUnknownKeys = true }.decodeFromString(RunnerState.serializer(), old)
        assertEquals(Step.BenchmarkTest(120), r.step)
        val now = LocalDateTime.of(2026, 11, 27, 18, 0)
        assertEquals(ResumeAction.DROP_BENCHMARK, ResumePolicy.decide(r.plan, now, now))
        val oldNormal = """{"plan":{"level":4,"dayType":"ENDURANCE","slot":"ENDURANCE","deload":false,"warmupBpm":72,"withWarmup":true,
            "exercises":[{"exercise":"FLOOR_HIP","sets":3,"startBpm":112}]},
            "steps":[{"type":"com.doublebasshero.engine.Step.Rest","kind":"SHORT","ratedExercise":"FLOOR_HIP","nextSetOf":"FLOOR_HIP"}],
            "index":0,"bpm":{"FLOOR_HIP":112},"nextBpm":{},"sets":{"FLOOR_HIP":[{"bpm":112}]}}"""
        val n = Json { ignoreUnknownKeys = true }.decodeFromString(RunnerState.serializer(), oldNormal)
        assertEquals(119, n.plan.capOf(Exercise.FLOOR_HIP), "no saved cap: the level's")
    }

    @Test fun `boss fight interrupted is dropped`() {
        val now = LocalDateTime.of(2026, 11, 27, 18, 0)
        assertEquals(ResumeAction.DROP_BENCHMARK, ResumePolicy.decide(boss(), now, now))
    }

    @Test fun `comeback results count only tests that were played`() {
        val sb = mapOf(hd to StepBack(1, day, true))
        val plan = SessionBuilder.build(l4, DayType.SPEED, DayType.SPEED, 112, emptyMap(), emptyMap(), false, false, stepBacks = sb, comebacks = setOf(hd))
        val start = SessionRunner.start(plan)
        assertEquals(emptyMap(), SessionRunner.comebackResults(start), "not reached yet")
        val playing = playTo(start) { it is Step.ComebackTest }
        assertEquals(emptyMap(), SessionRunner.comebackResults(playing), "stopped during the test: doesn't count")
        val atRest = SessionRunner.advance(playing)
        assertEquals(mapOf(hd to false), SessionRunner.comebackResults(atRest), "played, not answered: not passed")
        assertEquals(mapOf(hd to true), SessionRunner.comebackResults(SessionRunner.answerTest(atRest, true)))
    }
}
