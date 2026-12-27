package com.doublebasshero.engine

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SessionTest {
    private val l4 = Levels.byNumber(4)

    private fun plan(type: DayType = DayType.ENDURANCE, deload: Boolean = false, ratings: Map<Exercise, List<FormRating>> = emptyMap()) =
        SessionBuilder.build(l4, type, type, 112, emptyMap(), ratings, prioritizeWeak = true, deload = deload)

    @Test fun `levels map True BPM to level`() {
        assertEquals(1, Levels.forTrueBpm(60).number)
        assertEquals(4, Levels.forTrueBpm(119).number)
        assertEquals(5, Levels.forTrueBpm(120).number)
        assertEquals(10, Levels.forTrueBpm(230).number)
        assertEquals(1, Levels.forTrueBpm(40).number)
        assertEquals(120, l4.benchmarkBpm)
    }

    @Test fun `session length is sets plus 20 s and 1 min rests`() {
        // Warm-up left out. The course's long rest was ~2:50 (its totals: 2250, 2220, 2820, 1720, 2120, 2720 with a 2:20 warm-up); ours is 1:00.
        val expected = mapOf(1 to 1780, 6 to 1860, 7 to 2460, 8 to 1580, 9 to 1980, 10 to 2580)
        for ((n, sec) in expected) {
            val level = Levels.byNumber(n)
            val p = SessionBuilder.build(level, DayType.ENDURANCE, DayType.ENDURANCE, level.minBpm, emptyMap(), emptyMap(), false, false)
            val noWarmup = SessionRunner.steps(p).filterNot { SessionRunner.isWarmup(it) }.sumOf { SessionRunner.hintSeconds(p, it) }
            assertEquals(sec, noWarmup, "level $n")
        }
    }

    @Test fun `warm-up is squats, then Hand-Foot 1 and 2 in 16ths`() {
        val w = plan().warmup
        assertEquals(listOf("Squats", "Hand–Foot 1", "Hand–Foot 2"), w.map { it.title })
        assertEquals(listOf(WarmupKind.BODYWEIGHT, WarmupKind.HAND_FOOT, WarmupKind.HAND_FOOT), w.map { it.kind })
        assertEquals("R-".repeat(8), w[1].feet, "Hand–Foot 1: right foot on the beat")
        assertEquals("-L".repeat(8), w[1].snare, "left hand on the snare in between")
        assertEquals("-L".repeat(8), w[2].feet, "Hand–Foot 2: left foot in between")
        assertEquals("R-".repeat(8), w[2].snare, "right hand on the snare on the beat")
    }

    @Test fun `squats are 15 reps at 60, Hand-Foot 2 minutes at the True BPM in whole bars`() {
        val p = plan() // True BPM 112
        assertEquals(listOf(60, 112, 112), p.warmup.indices.map { p.warmupBpm(it) })
        assertEquals(listOf(15, 56, 56), p.warmup.indices.map { p.warmupBars(it) }, "one bar per squat; 2:00 at 112 = 56 bars")
        assertEquals(listOf(60, 120, 120), p.warmup.indices.map { SessionRunner.hintSeconds(p, Step.Warmup(it)) })
        val at117 = SessionBuilder.build(l4, DayType.ENDURANCE, DayType.ENDURANCE, 117, emptyMap(), emptyMap(), false, false)
        assertEquals(59, at117.warmupBars(1), "the fewest whole bars that fill 2:00")
        assertEquals(59 * 4 * 60_000L / 117, SessionRunner.stepMillis(at117, Step.Warmup(1)))
        assertEquals(60, SessionBuilder.build(Levels.byNumber(10), DayType.ENDURANCE, DayType.ENDURANCE, 220, emptyMap(), emptyMap(), false, false).warmupBpm(0), "squats: same tempo at every level")
    }

    @Test fun `the opener takes turns, about a minute each`() {
        val plans = (0..2).map { r -> SessionBuilder.build(l4, DayType.ENDURANCE, DayType.ENDURANCE, 112, emptyMap(), emptyMap(), false, false, warmupRotation = r) }
        val titles = plans.map { p -> p.warmup.filter { it.kind == WarmupKind.BODYWEIGHT }.map { it.title } }
        assertEquals(listOf(listOf("Squats"), listOf("Reverse lunges"), listOf("Jumping jacks", "Squats")), titles)
        assertEquals(listOf(60, 64, 64), plans.map { p -> p.warmup.indices.filter { p.warmup[it].kind == WarmupKind.BODYWEIGHT }.sumOf { SessionRunner.hintSeconds(p, Step.Warmup(it)) } })
        plans.forEach { p -> assertEquals(listOf("Hand–Foot 1", "Hand–Foot 2"), p.warmup.takeLast(2).map { it.title }) }
        assertEquals(
            listOf(Step.Warmup(0), Step.Warmup(1), Step.SitDown(), Step.Warmup(2), Step.Warmup(3), Step.WarmupRest()),
            SessionRunner.steps(plans[2]).take(6), "one sit-down, after the squats",
        )
        assertEquals("Squats", SessionBuilder.benchmark(l4, 120, 112, placement = false).warmup.first().title, "the boss fight keeps the squats")
    }

    @Test fun `deload weeks and no-pedals mode play the floor warm-up`() {
        for (p in listOf(plan(deload = true), SessionBuilder.build(l4, DayType.ENDURANCE, DayType.ENDURANCE, 112, emptyMap(), emptyMap(), false, false, noPedals = true))) {
            assertTrue(p.floorWarmup)
            assertEquals(listOf("Squats", "Hand–Foot 1", "Hand–Foot 2"), p.warmup.map { it.title })
            assertEquals(listOf(60, 95, 95), p.warmup.indices.map { p.warmupBpm(it) }, "Hand–Foot at 85% of 112")
            assertEquals(listOf(15, 24, 24), p.warmup.indices.map { p.warmupBars(it) }, "1:00 at 95 = 23.75 → 24 bars")
        }
        assertFalse(plan().floorWarmup)
    }

    @Test fun `warm-up steps pause after the squats to sit down`() {
        val p = plan()
        val steps = SessionRunner.steps(p)
        assertEquals(listOf(Step.Warmup(0), Step.SitDown(), Step.Warmup(1), Step.Warmup(2), Step.WarmupRest()), steps.take(5))
        assertIs<Step.Work>(steps[5])
        assertFalse(SessionRunner.isTimed(Step.SitDown()), "waits for Ready")
        assertEquals(Rests.SHORT_SEC, SessionRunner.hintSeconds(p, Step.SitDown()))
        assertEquals(0, SessionRunner.bpm(SessionRunner.start(p), Step.SitDown()))
        assertTrue(steps.take(5).all { SessionRunner.isWarmup(it) })
        val total = steps.take(5).sumOf { SessionRunner.hintSeconds(p, it) }
        assertEquals(60 + 20 + 120 + 120 + 20, total)
    }

    @Test fun `a short rest after the warm-up starts the first set by itself`() {
        var st = SessionRunner.start(plan())
        while (st.step !is Step.WarmupRest) st = SessionRunner.advance(st)
        assertFalse(SessionRunner.isTimed(st.step!!))
        assertTrue(SessionRunner.autoStarts(st))
        assertFalse(SessionRunner.waitsForAnswer(st), "nothing to rate")
        assertFalse(SessionRunner.restOver(st, 19_999))
        assertTrue(SessionRunner.restOver(st, 20_000))
        assertEquals(Step.Work(Exercise.FLOOR_HIP, 1, 3, 1, 4), SessionRunner.advance(st).step)

        val boss = SessionRunner.steps(SessionBuilder.benchmark(l4, 120, 112, placement = false))
        assertIs<Step.WarmupRest>(boss[boss.indexOfFirst { it is Step.BenchmarkTest } - 1], "the boss fight too")
    }

    @Test fun `first set starts at the True BPM and the ramp climbs from there`() {
        val p = plan()
        assertTrue(p.exercises.all { it.startBpm == 112 })
        assertEquals(116, SessionBuilder.projectedTop(p, p.exercises.first()))
        assertEquals(119, StartBpms.default(l4, 125), "never above the cap")
        assertEquals(Exercise.PEDAL_NORMAL, p.exercises.last().exercise)
    }

    @Test fun `deload halves sets and has no ramp choice`() {
        val p = plan(deload = true)
        assertTrue(p.exercises.all { it.sets == 2 })
        val rests = SessionRunner.steps(p).filterIsInstance<Step.Rest>()
        assertTrue(rests.all { it.nextSetOf == null })
    }

    @Test fun `deload sets are not rated`() {
        var st = SessionRunner.start(plan(deload = true))
        while (st.step !is Step.Rest) st = SessionRunner.advance(st)
        assertFalse(SessionRunner.asksRating(st))
        st = SessionRunner.rate(st, FormRating.BROKEN)
        assertNull(SessionRunner.pendingRating(st), "a rating sent anyway (e.g. from the notification) is ignored")

        var normal = SessionRunner.start(plan())
        while (normal.step !is Step.Rest) normal = SessionRunner.advance(normal)
        assertTrue(SessionRunner.asksRating(normal))
    }

    @Test fun `a rest that asks for a rating waits for it`() {
        var st = SessionRunner.start(plan())
        while (st.step !is Step.Rest) st = SessionRunner.advance(st)
        assertTrue(SessionRunner.waitsForAnswer(st), "no rating yet: Ready is locked")
        st = SessionRunner.rate(st, FormRating.SHAKY)
        assertFalse(SessionRunner.waitsForAnswer(st), "rated: Ready unlocks")

        var deload = SessionRunner.start(plan(deload = true))
        while (deload.step !is Step.Rest) deload = SessionRunner.advance(deload)
        assertFalse(SessionRunner.waitsForAnswer(deload), "deload rests ask nothing, so they don't wait")
    }

    @Test fun `rests are timers of 20 seconds and 1 minute`() {
        val p = plan()
        assertEquals(20, SessionRunner.hintSeconds(p, Step.Rest(RestKind.SHORT, Exercise.FLOOR_HIP, Exercise.FLOOR_HIP)))
        assertEquals(60, SessionRunner.hintSeconds(p, Step.Rest(RestKind.SWITCH_EXERCISE, Exercise.FLOOR_HIP, null)))
    }

    @Test fun `a rest starts the next set by itself when its time is up`() {
        var st = SessionRunner.start(plan())
        while (st.step !is Step.Rest) st = SessionRunner.advance(st)
        assertTrue(SessionRunner.autoStarts(st))
        st = SessionRunner.rate(st, FormRating.CLEAN)
        assertFalse(SessionRunner.restOver(st, 19_999))
        assertTrue(SessionRunner.restOver(st, 20_000))

        while ((st.step as? Step.Rest)?.kind != RestKind.SWITCH_EXERCISE) st = SessionRunner.advance(st)
        st = SessionRunner.rate(st, FormRating.CLEAN)
        assertFalse(SessionRunner.restOver(st, 59_999))
        assertTrue(SessionRunner.restOver(st, 60_000))
    }

    @Test fun `a rest past its time still waits for the rating`() {
        var st = SessionRunner.start(plan())
        while (st.step !is Step.Rest) st = SessionRunner.advance(st)
        assertFalse(SessionRunner.restOver(st, 600_000), "not rated: held at 0:00")
        assertTrue(SessionRunner.restOver(SessionRunner.rate(st, FormRating.SHAKY), 600_000), "rated: starts at once")

        var deload = SessionRunner.start(plan(deload = true))
        while (deload.step !is Step.Rest) deload = SessionRunner.advance(deload)
        assertTrue(SessionRunner.restOver(deload, 20_000), "deload rests ask nothing")
    }

    @Test fun `the last rest never moves on by itself`() {
        var st = SessionRunner.start(plan())
        while (st.index < st.steps.size - 1) st = SessionRunner.advance(st)
        assertEquals(RestKind.FINAL, (st.step as Step.Rest).kind)
        st = SessionRunner.rate(st, FormRating.CLEAN)
        assertFalse(SessionRunner.autoStarts(st))
        assertFalse(SessionRunner.restOver(st, 600_000))
    }

    @Test fun `every day type rests short between sets and long between exercises`() {
        for (type in listOf(DayType.SPEED, DayType.HYBRID, DayType.ENDURANCE)) {
            val steps = SessionRunner.steps(plan(type))
            steps.forEachIndexed { i, step ->
                if (step !is Step.Rest) return@forEachIndexed
                val next = steps.getOrNull(i + 1)
                val expected = when {
                    next == null -> RestKind.FINAL
                    next is Step.Work && next.exercise == step.ratedExercise -> RestKind.SHORT
                    else -> RestKind.SWITCH_EXERCISE
                }
                assertEquals(expected, step.kind, "$type, step $i")
            }
        }
    }

    @Test fun `weakness balancing doubles the weakest exercise`() {
        val r = mapOf(
            Exercise.FLOOR_HIP to List(8) { FormRating.CLEAN },
            Exercise.FLOOR_HEEL_UP to List(8) { if (it < 6) FormRating.CLEAN else FormRating.SHAKY },
            Exercise.FLOOR_HEEL_DOWN to List(8) { if (it < 2) FormRating.CLEAN else FormRating.BROKEN },
            Exercise.PEDAL_NORMAL to List(8) { FormRating.SHAKY },
        )
        val p = plan(ratings = r)
        val sets = p.exercises.associate { it.exercise to it.sets }
        assertEquals(6, sets[Exercise.FLOOR_HEEL_DOWN])
        assertEquals(3, sets[Exercise.PEDAL_NORMAL])
        assertEquals(12, sets.values.sum())
        assertTrue(p.exercises.first { it.exercise == Exercise.FLOOR_HEEL_DOWN }.weak)
        val hip = p.exercises.first { it.exercise == Exercise.FLOOR_HIP }
        assertEquals(1, hip.sets)
        assertTrue(hip.raisedStart)
        assertEquals(116, hip.startBpm, "one set, played where the normal 3-set ramp arrives: 112 + 2 × 2")
        val heelUp = p.exercises.first { it.exercise == Exercise.FLOOR_HEEL_UP }
        assertEquals(114, heelUp.startBpm, "2 sets start at +2, so the last lands on 116 too")
        assertEquals(116, SessionBuilder.projectedTop(p, heelUp))
        val heelDown = p.exercises.first { it.exercise == Exercise.FLOOR_HEEL_DOWN }
        assertEquals(112, heelDown.startBpm, "the weak exercise keeps its start")
        val deload = SessionBuilder.build(l4, DayType.ENDURANCE, DayType.ENDURANCE, 112, emptyMap(), r, prioritizeWeak = true, deload = true)
        assertTrue(deload.exercises.none { it.raisedStart }, "deload stays easy")
    }

    @Test fun `an exercise at the cap on this day type is never the weak spot`() {
        val r = mapOf(
            Exercise.FLOOR_HIP to List(8) { FormRating.CLEAN },
            Exercise.FLOOR_HEEL_UP to List(8) { if (it < 6) FormRating.CLEAN else FormRating.SHAKY },
            Exercise.FLOOR_HEEL_DOWN to List(8) { if (it < 2) FormRating.CLEAN else FormRating.BROKEN },
        )
        val capped = SessionBuilder.build(l4, DayType.SPEED, DayType.SPEED, 112, emptyMap(), r, prioritizeWeak = true, deload = false, atCap = setOf(Exercise.FLOOR_HEEL_DOWN))
        assertTrue(capped.exercises.all { it.sets == 3 && !it.weak }, "Heel-Down is capped on Speed and Heel-Up is too close to Hip")
        val startsAtCap = SessionBuilder.build(l4, DayType.SPEED, DayType.SPEED, 112, mapOf(StartKey(Exercise.FLOOR_HEEL_DOWN, DayType.SPEED) to l4.cap), r, prioritizeWeak = true, deload = false)
        assertTrue(startsAtCap.exercises.none { it.weak }, "a start BPM already at the cap counts as capped")

        val nextWeakest = r + (Exercise.FLOOR_HEEL_UP to List(8) { if (it < 3) FormRating.CLEAN else FormRating.SHAKY })
        val p = SessionBuilder.build(l4, DayType.SPEED, DayType.SPEED, 112, emptyMap(), nextWeakest, prioritizeWeak = true, deload = false, atCap = setOf(Exercise.FLOOR_HEEL_DOWN))
        val sets = p.exercises.associate { it.exercise to it.sets }
        assertTrue(p.exercises.first { it.exercise == Exercise.FLOOR_HEEL_UP }.weak, "the next weakest takes its place")
        assertEquals(mapOf(Exercise.FLOOR_HIP to 1, Exercise.FLOOR_HEEL_UP to 5, Exercise.FLOOR_HEEL_DOWN to 3, Exercise.PEDAL_NORMAL to 3), sets, "only stronger exercises give sets away")
        val endurance = SessionBuilder.build(l4, DayType.ENDURANCE, DayType.ENDURANCE, 112, emptyMap(), r, prioritizeWeak = true, deload = false)
        assertTrue(endurance.exercises.first { it.exercise == Exercise.FLOOR_HEEL_DOWN }.weak, "not capped on Endurance: still the weak spot there")
    }

    @Test fun `no balancing without enough data`() {
        val p = plan(ratings = mapOf(Exercise.FLOOR_HIP to List(2) { FormRating.BROKEN }))
        assertTrue(p.exercises.all { it.sets == 3 && !it.weak })
    }

    @Test fun `runner logs sets, ratings and the ramp`() {
        var s = SessionRunner.start(plan())
        repeat(5) { assertTrue(SessionRunner.isWarmup(s.step!!)); s = SessionRunner.advance(s) }
        assertEquals(112, SessionRunner.bpm(s))
        s = SessionRunner.advance(s) // set 1 done
        assertEquals(114, SessionRunner.nextBpm(s), "an unrated set counts as clean")
        s = SessionRunner.rate(s, FormRating.CLEAN)
        assertEquals(114, SessionRunner.nextBpm(s))
        s = SessionRunner.advance(s) // rest done
        assertEquals(114, SessionRunner.bpm(s))
        s = SessionRunner.advance(s) // set 2 done
        s = SessionRunner.rate(s, FormRating.SHAKY)
        assertEquals(114, SessionRunner.nextBpm(s), "shaky holds the BPM")
        s = SessionRunner.advance(s)
        val sets = s.sets.getValue(Exercise.FLOOR_HIP)
        assertEquals(listOf(112, 114), sets.map { it.bpm })
        assertEquals(listOf(2, 0), sets.map { it.rampDelta })
        assertEquals(listOf(FormRating.CLEAN, FormRating.SHAKY), sets.map { it.rating })
    }

    @Test fun `two clean sets in a row earn +4`() {
        var s = SessionRunner.start(plan())
        repeat(6) { s = SessionRunner.advance(s) } // warm-up, set 1
        s = SessionRunner.rate(s, FormRating.CLEAN)
        assertEquals(114, SessionRunner.nextBpm(s), "first clean set: +2")
        repeat(2) { s = SessionRunner.advance(s) } // set 2
        s = SessionRunner.rate(s, FormRating.CLEAN)
        assertEquals(118, SessionRunner.nextBpm(s), "second clean in a row: +4")
        s = SessionRunner.rate(s, FormRating.SHAKY)
        assertEquals(114, SessionRunner.nextBpm(s), "changing the rating changes the step")
        s = SessionRunner.rate(s, FormRating.BROKEN)
        assertEquals(114, SessionRunner.nextBpm(s), "broken holds the BPM on Endurance")
    }

    @Test fun `speed and hybrid climb faster and step back after a broken set`() {
        for ((type, steps) in listOf(DayType.SPEED to listOf(4, 8, -4), DayType.HYBRID to listOf(3, 6, -3))) {
            val (clean, strong, broken) = steps
            var s = SessionRunner.start(plan(type))
            repeat(6) { s = SessionRunner.advance(s) } // warm-up, set 1
            assertEquals(112 + clean, SessionRunner.nextBpm(s), "$type: an unrated set counts as clean")
            s = SessionRunner.rate(s, FormRating.CLEAN)
            repeat(2) { s = SessionRunner.advance(s) } // set 2
            s = SessionRunner.rate(s, FormRating.CLEAN)
            assertEquals((112 + clean + strong).coerceAtMost(l4.cap), SessionRunner.nextBpm(s), "$type: two clean sets in a row")
            s = SessionRunner.rate(s, FormRating.SHAKY)
            assertEquals(112 + clean, SessionRunner.nextBpm(s), "$type: shaky holds the BPM")
            s = SessionRunner.rate(s, FormRating.BROKEN)
            assertEquals(112 + clean + broken, SessionRunner.nextBpm(s), "$type: broken steps back")
        }
        val p = plan(DayType.SPEED)
        assertEquals(119, SessionBuilder.projectedTop(p, p.exercises.first()), "112 + 4 × 2, capped")
    }

    @Test fun `fewer sets start higher by the day type's step`() {
        val r = mapOf(
            Exercise.FLOOR_HIP to List(8) { FormRating.CLEAN },
            Exercise.FLOOR_HEEL_UP to List(8) { if (it < 6) FormRating.CLEAN else FormRating.SHAKY },
            Exercise.FLOOR_HEEL_DOWN to List(8) { if (it < 2) FormRating.CLEAN else FormRating.BROKEN },
            Exercise.PEDAL_NORMAL to List(8) { FormRating.SHAKY },
        )
        val hybrid = plan(DayType.HYBRID, ratings = r).exercises.associateBy { it.exercise }
        assertEquals(118, hybrid.getValue(Exercise.FLOOR_HIP).startBpm, "1 set on Hybrid: 112 + 3 × 2")
        assertEquals(115, hybrid.getValue(Exercise.FLOOR_HEEL_UP).startBpm, "2 sets on Hybrid: 112 + 3")
        val speed = plan(DayType.SPEED, ratings = r).exercises.associateBy { it.exercise }
        assertEquals(119, speed.getValue(Exercise.FLOOR_HIP).startBpm, "1 set on Speed: 112 + 4 × 2, capped")
        assertEquals(116, speed.getValue(Exercise.FLOOR_HEEL_UP).startBpm, "2 sets on Speed: 112 + 4")
    }

    @Test fun `ramp never goes above the cap`() {
        val p = SessionBuilder.build(l4, DayType.ENDURANCE, DayType.ENDURANCE, 119, mapOf(StartKey(Exercise.FLOOR_HIP, DayType.ENDURANCE) to 118), emptyMap(), false, false)
        var s = SessionRunner.start(p)
        repeat(6) { s = SessionRunner.advance(s) }
        s = SessionRunner.rate(s, FormRating.CLEAN)
        assertEquals(119, SessionRunner.nextBpm(s), "118 + 2 is capped at 119")
    }

    @Test fun `snapshot survives serialization and resumes with a re-warm-up`() {
        var s = SessionRunner.start(plan())
        repeat(7) { s = SessionRunner.advance(s) }
        val json = kotlinx.serialization.json.Json.encodeToString(RunnerState.serializer(), s)
        val back = kotlinx.serialization.json.Json.decodeFromString(RunnerState.serializer(), json)
        assertEquals(s, back)
        val resumed = SessionRunner.resume(back, rewarm = true)
        assertIs<Step.Warmup>(resumed.step)
        assertEquals(s.steps.size + 5, resumed.steps.size)
        assertEquals(1, resumed.setsDone)
    }

    @Test fun `resume rules for the warm-up and for rests`() {
        var s = SessionRunner.start(plan())
        s = SessionRunner.advance(s) // squats done, now sitting down
        val restarted = SessionRunner.resume(s, rewarm = true)
        assertEquals(0, restarted.index, "an interrupted warm-up starts over")
        assertEquals(s.steps.size, restarted.steps.size, "no second warm-up")
        repeat(5) { s = SessionRunner.advance(s) } // set 1 done, now resting
        assertIs<Step.Rest>(s.step)
        val r = SessionRunner.resume(s, rewarm = true)
        assertIs<Step.Rest>(r.step, "the rest comes first")
        assertIs<Step.Warmup>(r.steps[r.index + 1], "then the re-warm-up, before set 2")
    }

    @Test fun `an interrupted re-warm-up starts that re-warm-up over, not the session`() {
        var s = SessionRunner.start(plan())
        repeat(6) { s = SessionRunner.advance(s) } // warm-up and set 1 done, now resting
        s = SessionRunner.resume(s, rewarm = true)
        s = SessionRunner.advance(s) // rest done
        repeat(2) { s = SessionRunner.advance(s) } // re-warm squats and sit-down done
        assertEquals(Step.Warmup(1, rewarm = true), s.step)
        val again = SessionRunner.resume(s, rewarm = true)
        assertEquals(Step.Warmup(0, rewarm = true), again.step, "back to the start of the re-warm-up")
        assertEquals(7, again.index, "not to the session's first warm-up")
        assertEquals(s.steps, again.steps, "no third warm-up")
        assertEquals(1, again.setsDone)
    }

    @Test fun `a snapshot with an older warm-up resumes with today's`() {
        val p = plan()
        val work = SessionRunner.steps(p).filterNot { SessionRunner.isWarmup(it) }
        val oldWarmup = (0..3).map { Step.Warmup(it) } // Stickings and Solo Leg
        val old = SessionRunner.start(p).copy(steps = oldWarmup + work, index = 2)
        val inWarmup = SessionRunner.resume(old, rewarm = true)
        assertEquals(SessionRunner.steps(p), inWarmup.steps)
        assertEquals(0, inWarmup.index)
        val later = SessionRunner.resume(old.copy(index = 5), rewarm = false) // in set 1's rest
        assertEquals(SessionRunner.steps(p), later.steps)
        assertEquals(work[1], later.step)
    }

    @Test fun `boss fight is warm-up plus 4 minutes per exercise`() {
        val p = SessionBuilder.benchmark(l4, 120, 112, placement = false)
        val steps = SessionRunner.steps(p)
        assertEquals(5 + 4 * 2, steps.size, "warm-up and its rest, then a 4:00 test and its rest per exercise")
        assertEquals(Step.BenchmarkTest(120, Exercise.PEDAL_NORMAL, 4, 4), steps[steps.size - 2])
        assertEquals(1, SessionRunner.steps(SessionBuilder.benchmark(l4, 112, 112, placement = true)).size)
    }

    @Test fun `rating average thresholds`() {
        assertEquals(FormRating.CLEAN, Ratings.average(listOf(FormRating.CLEAN, FormRating.CLEAN, FormRating.SHAKY)))
        assertEquals(FormRating.SHAKY, Ratings.average(listOf(FormRating.CLEAN, FormRating.BROKEN)))
        assertEquals(FormRating.BROKEN, Ratings.average(listOf(FormRating.SHAKY, FormRating.BROKEN, FormRating.BROKEN)))
        assertNull(Ratings.average(emptyList()))
    }
}
