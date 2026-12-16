package com.doublebasshero.engine

import com.doublebasshero.engine.BarKind.EIGHTHS
import com.doublebasshero.engine.BarKind.REST
import com.doublebasshero.engine.BarKind.SIXTEENTHS
import kotlin.test.Test
import kotlin.test.assertEquals

class CapStageTest {
    private val l4 = Levels.byNumber(4)
    private val l6 = Levels.byNumber(6)
    private val l10 = Levels.byNumber(10)

    private fun beats(kind: BarKind, n: Int) = List(n) { kind }

    @Test fun `stages per day type and level`() {
        assertEquals(2, CapStages.max(l4, DayType.SPEED))
        assertEquals(2, CapStages.max(l4, DayType.HYBRID))
        assertEquals(2, CapStages.max(l4, DayType.ENDURANCE), "2:00 → 3:00 → 4:00")
        assertEquals(1, CapStages.max(l6, DayType.ENDURANCE), "3:00 → 4:00")
        assertEquals(0, CapStages.max(l10, DayType.ENDURANCE), "already 4:00")
        assertEquals(2, CapStages.max(l10, DayType.SPEED))
        assertEquals(0, CapStages.max(l4, DayType.REST))
        assertEquals(0, CapStages.max(l4, DayType.BENCHMARK))
    }

    @Test fun `only Endurance stages change the set length`() {
        assertEquals(listOf(120, 180, 240), (0..2).map { CapStages.setDurationSec(l4, DayType.ENDURANCE, it) })
        assertEquals(240, CapStages.setDurationSec(l6, DayType.ENDURANCE, 1))
        assertEquals(240, CapStages.setDurationSec(l6, DayType.ENDURANCE, 2), "clamped to the last stage")
        assertEquals(120, CapStages.setDurationSec(l4, DayType.SPEED, 2))
        assertEquals(120, CapStages.setDurationSec(l4, DayType.HYBRID, 2))
    }

    @Test fun `Speed stages play longer bursts with the same rest`() {
        assertEquals(beats(SIXTEENTHS, 4) + beats(REST, 12), Patterns.beats(DayType.SPEED, 0))
        assertEquals(beats(SIXTEENTHS, 8) + beats(REST, 12), Patterns.beats(DayType.SPEED, 1))
        assertEquals(beats(SIXTEENTHS, 12) + beats(REST, 12), Patterns.beats(DayType.SPEED, 2))
    }

    @Test fun `Hybrid stages switch mid-bar`() {
        assertEquals(beats(EIGHTHS, 4) + beats(SIXTEENTHS, 4), Patterns.beats(DayType.HYBRID, 0))
        assertEquals(listOf(EIGHTHS, EIGHTHS, SIXTEENTHS, SIXTEENTHS), Patterns.beats(DayType.HYBRID, 1))
        assertEquals(listOf(EIGHTHS, SIXTEENTHS, SIXTEENTHS, SIXTEENTHS), Patterns.beats(DayType.HYBRID, 2))
    }

    @Test fun `Endurance and the benchmark stay non-stop 16ths`() {
        (0..2).forEach { assertEquals(beats(SIXTEENTHS, 4), Patterns.beats(DayType.ENDURANCE, it)) }
        assertEquals(beats(SIXTEENTHS, 4), Patterns.beats(DayType.BENCHMARK))
    }

    private val hip = Exercise.FLOOR_HIP
    private val hd = Exercise.FLOOR_HEEL_DOWN
    private val pedal = Exercise.PEDAL_NORMAL

    private fun build(
        type: DayType,
        starts: Map<StartKey, Int>,
        stages: Map<StartKey, Int>,
        slot: DayType = type,
        deload: Boolean = false,
        stepBacks: Map<Exercise, StepBack> = emptyMap(),
    ) = SessionBuilder.build(
        l4, type, slot, 112, starts, emptyMap(), prioritizeWeak = false, deload = deload,
        stepBacks = stepBacks, capStages = stages,
    )

    private fun SessionPlan.of(ex: Exercise) = exercises.first { it.exercise == ex }

    private fun workIndex(plan: SessionPlan, ex: Exercise) =
        SessionRunner.steps(plan).indexOfFirst { it is Step.Work && it.exercise == ex }

    @Test fun `an exercise at the cap plays its stage`() {
        val plan = build(
            DayType.HYBRID,
            starts = mapOf(StartKey(hip, DayType.HYBRID) to 119, StartKey(pedal, DayType.HYBRID) to 114),
            stages = mapOf(StartKey(hip, DayType.HYBRID) to 1, StartKey(pedal, DayType.HYBRID) to 1),
        )
        assertEquals(1, plan.of(hip).capStage)
        assertEquals(0, plan.of(pedal).capStage, "below the cap: no stage")
        val state = SessionRunner.start(plan)
        assertEquals(listOf(EIGHTHS, EIGHTHS, SIXTEENTHS, SIXTEENTHS), SessionRunner.pattern(state.copy(index = workIndex(plan, hip))))
        assertEquals(Patterns.beats(DayType.HYBRID), SessionRunner.pattern(state.copy(index = workIndex(plan, pedal))))
    }

    @Test fun `Endurance stages lengthen that exercise's sets only`() {
        val plan = build(DayType.ENDURANCE, mapOf(StartKey(hip, DayType.ENDURANCE) to 119), mapOf(StartKey(hip, DayType.ENDURANCE) to 2))
        val steps = SessionRunner.steps(plan)
        assertEquals(240, SessionRunner.hintSeconds(plan, steps[workIndex(plan, hip)]))
        assertEquals(120, SessionRunner.hintSeconds(plan, steps[workIndex(plan, pedal)]))
        assertEquals(240, plan.setDurationSec(hip))
    }

    @Test fun `no stage in deload weeks`() {
        val plan = build(DayType.SPEED, mapOf(StartKey(hip, DayType.SPEED) to 119), mapOf(StartKey(hip, DayType.SPEED) to 2), deload = true)
        assertEquals(0, plan.of(hip).capStage)
    }

    @Test fun `a Speed slot turned into Endurance uses the Endurance stage`() {
        val starts = DayType.PROGRESSING.associate { StartKey(hip, it) to 119 }
        val stages = mapOf(StartKey(hip, DayType.SPEED) to 2, StartKey(hip, DayType.ENDURANCE) to 1)
        val plan = build(DayType.ENDURANCE, starts, stages, slot = DayType.SPEED)
        assertEquals(1, plan.of(hip).capStage)
        assertEquals(180, plan.setDurationSec(hip))
    }

    @Test fun `a stepped-back exercise uses its own cap`() {
        val sb = mapOf(hd to StepBack(2, java.time.LocalDate.of(2026, 12, 1), false)) // level 2, cap 79
        val plan = build(DayType.HYBRID, mapOf(StartKey(hd, DayType.HYBRID) to 79), mapOf(StartKey(hd, DayType.HYBRID) to 1), stepBacks = sb)
        assertEquals(1, plan.of(hd).capStage)
    }

    @Test fun `the stage is clamped to the day type's last one`() {
        val plan = build(DayType.HYBRID, mapOf(StartKey(hip, DayType.HYBRID) to 119), mapOf(StartKey(hip, DayType.HYBRID) to 5))
        assertEquals(2, plan.of(hip).capStage)
    }

    @Test fun `a planned exercise saved without a stage loads at stage 0`() {
        val json = """{"exercise":"FLOOR_HIP","sets":3,"startBpm":119}"""
        assertEquals(0, kotlinx.serialization.json.Json.decodeFromString(PlannedExercise.serializer(), json).capStage)
    }

    private val mon = java.time.LocalDate.of(2026, 11, 30)

    private fun week(type: DayType, vararg days: Int, sets: (Exercise) -> List<SetResult>) =
        days.map { d -> SessionResult(mon.plusDays(d.toLong()), type, 4, false, false, l4.exercises.map { ExerciseResult(it, sets(it)) }) }

    private fun rated(rating: FormRating, vararg bpm: Int) = bpm.map { SetResult(it, rating, 0) }

    private fun review(type: DayType, from: Int, stage: Int, week: List<SessionResult>, stepBacks: Map<Exercise, StepBack> = emptyMap()) =
        WeeklyReview.recommend(
            l4, 112, mapOf(StartKey(hip, type) to from, StartKey(hd, type) to from), week, stepBacks,
            capStages = mapOf(StartKey(hip, type) to stage, StartKey(hd, type) to stage),
        ).first { it.exercise == hip && it.dayType == type }

    @Test fun `a clean week at the cap moves up one stage`() {
        val r = review(DayType.HYBRID, 119, 0, week(DayType.HYBRID, 1) { rated(FormRating.CLEAN, 119, 119, 119) })
        assertEquals(0, r.stageFrom)
        assertEquals(1, r.stageTo)
        assertEquals(119, r.to(119))
    }

    @Test fun `no stage past the last one`() {
        val r = review(DayType.SPEED, 119, 2, week(DayType.SPEED, 0) { rated(FormRating.CLEAN, 119, 119, 119) })
        assertEquals(2, r.stageTo)
    }

    @Test fun `a shaky week keeps the stage`() {
        assertEquals(1, review(DayType.HYBRID, 119, 1, week(DayType.HYBRID, 1) { rated(FormRating.SHAKY, 119, 119, 119) }).stageTo)
        val heldBack = week(DayType.HYBRID, 1) { listOf(SetResult(119, FormRating.SHAKY, 0), SetResult(119, FormRating.CLEAN, 0), SetResult(119, FormRating.CLEAN)) }
        val r = review(DayType.HYBRID, 119, 1, heldBack)
        assertEquals(ReviewReason.HeldBack(mon.plusDays(1)), r.reason)
        assertEquals(1, r.stageTo)
        assertEquals(0, r.delta)
    }

    @Test fun `a broken week at a stage gives the stage back, not the BPM`() {
        val broken = week(DayType.HYBRID, 1) { rated(FormRating.BROKEN, 119, 119, 119) }
        val atStage = review(DayType.HYBRID, 119, 1, broken)
        assertEquals(0, atStage.delta)
        assertEquals(0, atStage.stageTo)
        val atZero = review(DayType.HYBRID, 119, 0, broken)
        assertEquals(-3, atZero.delta)
        assertEquals(0, atZero.stageTo)
    }

    @Test fun `a week that didn't start at the cap earns no stage`() {
        val r = review(DayType.HYBRID, 116, 0, week(DayType.HYBRID, 1) { rated(FormRating.CLEAN, 116, 119, 119) })
        assertEquals(0, r.stageTo)
    }

    @Test fun `no session keeps the stage`() {
        assertEquals(2, review(DayType.ENDURANCE, 119, 2, emptyList()).stageTo)
    }

    @Test fun `the stage goes back to 0 below the cap`() {
        val r = review(DayType.HYBRID, 119, 0, week(DayType.HYBRID, 1) { rated(FormRating.CLEAN, 119, 119, 119) })
        val key = StartKey(hip, DayType.HYBRID)
        assertEquals(mapOf(key to 1), WeeklyReview.stages(listOf(r), mapOf(key to 119)) { 119 })
        assertEquals(mapOf(key to 0), WeeklyReview.stages(listOf(r), mapOf(key to 113)) { 119 }, "the user picked a lower start")
    }

    @Test fun `a stepped-back exercise moves up at its own cap`() {
        val sb = mapOf(hd to StepBack(2, mon, false)) // level 2, cap 79
        val r = WeeklyReview.recommend(
            l4, 112, mapOf(StartKey(hd, DayType.SPEED) to 79), week(DayType.SPEED, 0) { rated(FormRating.CLEAN, 79, 79, 79) }, sb,
        ).first { it.exercise == hd && it.dayType == DayType.SPEED }
        assertEquals(1, r.stageTo)
    }

    @Test fun `each stage in words`() {
        assertEquals("2 bars of 16ths", CapStages.describe(l4, DayType.SPEED, 1))
        assertEquals("3 bars of 16ths", CapStages.describe(l4, DayType.SPEED, 2))
        assertEquals("half-bar 8ths and 16ths", CapStages.describe(l4, DayType.HYBRID, 1))
        assertEquals("1 beat of 8ths, 3 of 16ths", CapStages.describe(l4, DayType.HYBRID, 2))
        assertEquals("3:00 sets", CapStages.describe(l4, DayType.ENDURANCE, 1))
        assertEquals("4:00 sets", CapStages.describe(l4, DayType.ENDURANCE, 2))
        assertEquals("4:00 sets", CapStages.describe(l6, DayType.ENDURANCE, 1))
        assertEquals("normal pattern", CapStages.describe(l4, DayType.HYBRID, 0))
    }

    @Test fun `accents on beat 1 and on every change`() {
        fun accents(beats: List<BarKind>, n: Int) = (0 until n).map { Patterns.accentAt(beats, it.toLong()) }
        assertEquals(listOf(EIGHTHS, null, SIXTEENTHS, null, EIGHTHS, null, SIXTEENTHS, null), accents(Patterns.beats(DayType.HYBRID, 1), 8))
        assertEquals(listOf(EIGHTHS, SIXTEENTHS, null, null, EIGHTHS), accents(Patterns.beats(DayType.HYBRID, 2), 5))
        assertEquals(listOf(SIXTEENTHS, null, null, null, SIXTEENTHS), accents(Patterns.beats(DayType.ENDURANCE), 5))
        val speed = accents(Patterns.beats(DayType.SPEED), 16)
        assertEquals(listOf(0 to SIXTEENTHS, 4 to REST, 8 to REST, 12 to REST), speed.withIndex().filter { it.value != null }.map { it.index to it.value })
        val hybrid = accents(Patterns.beats(DayType.HYBRID), 8)
        assertEquals(listOf(0 to EIGHTHS, 4 to SIXTEENTHS), hybrid.withIndex().filter { it.value != null }.map { it.index to it.value }, "stage 0 sounds as before")
    }

    @Test fun `stage 0 beats are the day's bars, four beats each`() {
        DayType.entries.forEach { t ->
            assertEquals(Patterns.forDay(t).flatMap { bar -> List(4) { bar } }, Patterns.beats(t), "$t")
        }
    }
}
