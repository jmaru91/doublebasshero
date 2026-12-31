package com.handhero.engine

import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EngineTest {
    private val test = TestResult.DEFAULT
    private fun build(k: Kind, phase: Int, light: Boolean = false, t: TestResult = test, p: Progress = Progress(), bag: Bag = Bag()) =
        SessionBuilder.build(k, phase, light, t, p, bag)

    private val slowLate = listOf(0.6, 1.0, 1.2, 1.4).map { test.copy(singles = (200 * it).toInt(), leftOpenClose = (165 * it).toInt()) }

    @Test fun `every session fits in 30 minutes and uses most of it`() {
        for (t in slowLate) for (k in Kind.entries) for (phase in 1..2) {
            val m = build(k, phase, t = t).millis / 60_000.0
            assertTrue(m in 26.0..30.0, "$k$phase at ${t.singles}: $m min")
        }
    }

    @Test fun `light sessions are shorter and not rated`() {
        for (k in Kind.entries) for (phase in 1..2) {
            val p = build(k, phase, light = true)
            assertTrue(p.millis < build(k, phase).millis * 0.75, "$k$phase")
            assertTrue(p.blocks.none { it.rated })
        }
    }

    @Test fun `blocks never run over and lose at most half a minute`() {
        for (t in slowLate) for (k in Kind.entries) for (phase in 1..2) for (b in build(k, phase, t = t).blocks.filter { it.type == BlockType.TEMPO }) {
            val target = if (k == Kind.A) 240_000 else 300_000
            assertTrue(b.millis in target - 40_000L..target.toLong(), "$k$phase ${b.title} @${b.bpm}: ${b.millis / 1000}s")
            assertEquals(0, b.beats % 2, "half bars at least")
        }
    }

    @Test fun `each hand plays the same number of strokes`() {
        for (k in Kind.entries) for (phase in 1..2) for (b in build(k, phase).blocks.filter { it.type == BlockType.TEMPO }) {
            var r = 0; var l = 0
            for (s in b.segments) for (i in 0 until s.beats * s.sub.perBeat) when (s.handAt(i)) { 'R' -> r++; 'L' -> l++; else -> { r++; l++ } }
            assertEquals(r, l, "$k$phase ${b.title} @${b.bpm}")
        }
    }

    @Test fun `starting tempos match the plan`() {
        assertEquals(listOf(100, 120, 135, 150), Tempos.start(Kind.A, 1, test))
        assertEquals(listOf(140, 155, 170, 180), Tempos.start(Kind.B, 1, test))
        assertEquals(listOf(140, 155, 170, 180), Tempos.start(Kind.C, 1, test))
        assertEquals(listOf(70, 78, 85, 90), Tempos.start(Kind.C, 2, test))
        assertEquals(listOf(130, 140, 150), Tempos.start(Kind.D, 1, test))
        assertEquals(listOf(110, 120, 130), Tempos.start(Kind.D, 1, test.copy(stamina = Rating.BROKEN)))
    }

    @Test fun `gear follows the plan`() {
        fun tempos(k: Kind, ph: Int) = build(k, ph).blocks.filter { it.type == BlockType.TEMPO }.map { it.gear }
        assertEquals(List(4) { Gear.BASE }, tempos(Kind.A, 1))
        assertEquals(listOf(Gear.DEAD) + List(3) { Gear.BASE }, tempos(Kind.A, 2))
        assertEquals(listOf(Gear.HEAVY) + List(3) { Gear.BASE }, tempos(Kind.B, 1))
        assertEquals(listOf(Gear.DEAD) + List(3) { Gear.BASE }, tempos(Kind.C, 1))
        assertEquals(List(3) { Gear.BASE }, tempos(Kind.D, 1))
        assertEquals(Gear.HEAVY_DEAD, build(Kind.B, 1).blocks[0].gear)
        assertEquals(Gear.HEAVY, build(Kind.C, 1).blocks[0].gear)
        assertEquals(120, build(Kind.C, 1).blocks[1].bpm)
        assertEquals(60, build(Kind.C, 2).blocks[1].bpm)
    }

    @Test fun `missing gear is replaced and keeps its own tempo`() {
        val bag = Bag(heavy = false, rebound = false)
        val p = build(Kind.B, 1, bag = bag)
        assertTrue(p.blocks.all { it.gear == Gear.DEAD })
        assertEquals(listOf(120, 135, 150, 160), p.blocks.filter { it.type == BlockType.TEMPO }.map { it.bpm })
        val after = Progression.apply(Progress(), p, mapOf(1 to BlockResult(Rating.BROKEN)), false)
        assertEquals(115, after.bpmFor("B1-0", Gear.DEAD, 140))
        assertEquals(140, after.bpmFor("B1-0", Gear.BASE, 140))
        assertFalse(Bag(rebound = false, dead = false).valid)
    }

    @Test fun `weak doubles or paradiddles take one tempo of session C`() {
        val weak = test.copy(doubles = 150, paradiddle = 160)
        for (ph in 1..2) {
            val b = build(Kind.C, ph, t = weak).blocks.filter { it.type == BlockType.TEMPO }
            assertEquals(4, b.size)
            assertEquals(listOf("Doubles"), b.map { it.title }.filter { it == "Doubles" })
            assertEquals(130, b[1].bpm)
        }
        assertEquals("RLRRLRLL", weak.copy(doubles = 170).weakSticking)
        assertNull(test.weakSticking)
        assertEquals(5, Tempos.step("C2-DS"))
    }

    private fun rate(plan: SessionPlan, r: BlockResult) = plan.blocks.indices.filter { plan.blocks[it].rated }.associateWith { r }

    @Test fun `two clean sessions in a row raise every tempo`() {
        var p = Progress()
        val clean = BlockResult(Rating.CLEAN)
        repeat(2) { val s = build(Kind.B, 1, p = p); p = Progression.apply(p, s, rate(s, clean), false) }
        assertEquals(listOf(145, 160, 175, 185), build(Kind.B, 1, p = p).blocks.filter { it.rated }.map { it.bpm })
        val s = build(Kind.B, 1, p = p)
        p = Progression.apply(p, s, rate(s, clean), false)
        assertEquals(145, build(Kind.B, 1, p = p).blocks[1].bpm)
    }

    @Test fun `tension, a shaky tempo or pain break the streak`() {
        val clean = BlockResult(Rating.CLEAN)
        for (bad in listOf(BlockResult(Rating.CLEAN, tense = true), BlockResult(Rating.SHAKY))) {
            val s = build(Kind.D, 1)
            var p = Progression.apply(Progress(), s, rate(s, clean), false)
            p = Progression.apply(p, s, rate(s, clean) + (1 to bad), false)
            p = Progression.apply(p, s, rate(s, clean), false)
            assertEquals(130, build(Kind.D, 1, p = p).blocks[1].bpm)
        }
        val s = build(Kind.D, 1)
        var p = Progression.apply(Progress(), s, rate(s, clean), false)
        p = Progression.apply(p, s, rate(s, clean), pain = true)
        assertEquals(130, build(Kind.D, 1, p = p).blocks[1].bpm)
    }

    @Test fun `a broken tempo goes down alone, an unfinished session never raises`() {
        val s = build(Kind.B, 1)
        val p = Progression.apply(Progress(), s, rate(s, BlockResult(Rating.CLEAN)) + (4 to BlockResult(Rating.BROKEN)), false)
        assertEquals(listOf(140, 155, 170, 175), build(Kind.B, 1, p = p).blocks.filter { it.rated }.map { it.bpm })
        var q = Progress()
        repeat(3) { q = Progression.apply(q, s, mapOf(1 to BlockResult(Rating.CLEAN)), false) }
        assertEquals(140, q.bpmFor("B1-0", Gear.HEAVY, 140))
    }

    @Test fun `a light week changes nothing, a retest only raises`() {
        val d = build(Kind.B, 1, light = true)
        assertEquals(Progress(), Progression.apply(Progress(), d, mapOf(1 to BlockResult(Rating.BROKEN)), false))
        val p = Progress(mapOf("B1-0@NR" to 150, "B1-1@NR" to 150, "C1-0@ND" to 100))
        val r = Progression.retest(p, test.copy(singles = 200))
        assertEquals(mapOf("B1-0@NR" to 150, "B1-1@NR" to 155, "C1-0@ND" to 120), r.bpm)
    }

    @Test fun `the example week comes out as planned`() {
        assertEquals(mapOf(0 to Kind.D, 2 to Kind.A, 4 to Kind.B, 6 to Kind.C), WeekPlanner.recommend(setOf(0, 4)))
    }

    @Test fun `every pair of days off gives a valid week with D on a day off`() {
        for (x in 0..6) for (y in x + 1..6) {
            val w = WeekPlanner.recommend(setOf(x, y))
            assertEquals(4, w.size)
            assertTrue(WeekPlanner.isValid(w), "$x,$y $w")
            assertTrue(w.entries.first { it.value == Kind.D }.key in setOf(x, y), "$x,$y $w")
            assertEquals(w, WeekPlanner.decode(WeekPlanner.encode(w)))
        }
    }

    @Test fun `moving a session swaps, and never puts A after D`() {
        val w = WeekPlanner.recommend(setOf(0, 4))
        assertEquals(mapOf(0 to Kind.D, 2 to Kind.A, 4 to Kind.C, 6 to Kind.B), WeekPlanner.move(w, Kind.B, 6))
        assertNull(WeekPlanner.move(w, Kind.A, 1))
        assertEquals(mapOf(0 to Kind.D, 2 to Kind.A, 3 to Kind.B, 6 to Kind.C), WeekPlanner.move(w, Kind.B, 3))
    }

    @Test fun `no fixed light - harder exercises from week 4, test in week 7 and 13`() {
        val mon = LocalDate.of(2027, 1, 4)
        val p = Program(mon)
        val w = (0L..12L).map { mon.plusWeeks(it).plusDays(2) }
        assertEquals((1..13).toList(), w.map { p.week(it) })
        assertEquals(listOf(1, 1, 1) + List(10) { 2 }, w.map { p.phase(it) })
        assertEquals(listOf(7, 13), w.filter { p.isTestWeek(it) }.map { p.week(it) })
        assertTrue(w.none { p.isLight(it) })
        assertEquals(1, p.week(mon.minusDays(3)))
        assertNull(p.latestTestWeek(w[5]))
        assertEquals(mon.plusWeeks(6), p.latestTestWeek(w[8]))
    }

    @Test fun `a light week puts the program off by one`() {
        val mon = LocalDate.of(2027, 1, 4)
        val p = Program(mon, setOf(mon.plusWeeks(2), mon.plusWeeks(7)))
        val w = (0L..8L).map { mon.plusWeeks(it).plusDays(4) }
        assertEquals(listOf(1, 2, 3, 3, 4, 5, 6, 7, 7), w.map { p.week(it) })
        assertEquals(listOf(2, 7), w.indices.filter { p.isLight(w[it]) })
        assertEquals(listOf(8), w.indices.filter { p.isTestWeek(w[it]) })
    }

    @Test fun `a light week is offered after three strained sessions in a row`() {
        assertFalse(LightWeek.suggest(listOf(true, true)))
        assertFalse(LightWeek.suggest(listOf(true, true, false)))
        assertFalse(LightWeek.suggest(listOf(true, false, true, true)))
        assertTrue(LightWeek.suggest(listOf(false, true, true, true)))
        val wed = LocalDate.of(2027, 1, 6)
        assertEquals(LocalDate.of(2027, 1, 4), LightWeek.target(wed))
        assertEquals(LocalDate.of(2027, 1, 11), LightWeek.target(wed.plusDays(1)))
    }

    @Test fun `the test climbs, stops at the first miss, and goes down when the start is too fast`() {
        var t = TestRun()
        repeat(5) { t = t.answer(true) }
        assertEquals(200, t.bpm)
        t = t.answer(true).answer(false)
        assertEquals(TestItem.DOUBLES, t.item)
        assertEquals(200, t.results[TestItem.SINGLES])
        t = t.answer(false).answer(false).answer(true)
        assertEquals(100, t.results[TestItem.DOUBLES])
        while (t.item != TestItem.STAMINA) t = t.answer(false)
        assertEquals(60, t.results[TestItem.PARADIDDLE])
        assertEquals(130, assertNotNull(t.block()).bpm)
        assertNull(t.result())
        t = t.rateStamina(Rating.SHAKY)
        assertTrue(t.done)
        assertEquals(200, assertNotNull(t.result()).singles)
    }

    @Test fun `clicks land exactly on every change of subdivision`() {
        val sr = 48_000
        for (k in Kind.entries) for (ph in 1..2) for (b in build(k, ph).blocks.filter { it.hasClick }) {
            val c = ClickTrack(b.segments, b.bpm, sr, 4)
            val end = (c.framesPerBeat * (4 + b.beats + 8)).toLong()
            val clicks = (0..end step 256).flatMap { c.clicks(it, it + 256) }
            assertEquals(4, clicks.count { it.kind == ClickKind.COUNT_IN })
            assertEquals(b.beats, clicks.size - 4, "one click per beat, none after the end")
            val changes = clicks.filter { it.kind == ClickKind.CHANGE }
            assertEquals(b.segments.size, changes.size)
            changes.forEachIndexed { i, cl ->
                assertEquals(((4 + c.startBeat(i)) * 60.0 * sr / b.bpm).toLong(), cl.frame)
            }
        }
    }

    @Test fun `subdivision clicks and resume from the middle`() {
        val seg = listOf(Segment(4, Sub.EIGHTH, "RL", Motion.WRIST), Segment(4, Sub.TWELFTH, "RL", Motion.WRIST))
        val c = ClickTrack(seg, 120, 48_000, 0, subdivisions = true)
        assertEquals(4 * 2 + 4 * 3, (0L..300_000L step 256).flatMap { c.clicks(it, it + 256) }.size)
        val r = ClickTrack(seg, 120, 48_000, 4, fromBeat = 4)
        assertNull(r.position(24_000L * 3))
        assertEquals(1, r.position(24_000L * 4 + 10)?.segment)
        assertEquals(ClickKind.CHANGE, r.clicks(24_000L * 4, 24_000L * 4 + 1).single().kind)
        assertNull(c.position(24_000L * 9))
    }

    @Test fun `the voice names only what changes, and stays quiet in short groups`() {
        val r = Segment(16, Sub.EIGHTH, "R", Motion.WRIST)
        assertEquals("open close", Cues.change(r, r.copy(motion = Motion.OPEN_CLOSE)))
        assertEquals("left", Cues.change(r, r.copy(sticking = "L")))
        assertEquals("both, sixteenths", Cues.change(r, r.copy(sticking = "RL", sub = Sub.SIXTEENTH)))
        assertNull(Cues.change(r, r))
        assertNull(Cues.change(r.copy(beats = 4), r.copy(beats = 4, sticking = "L")))
    }

    @Test fun `left-handers get the mirror image`() {
        val p = SessionBuilder.build(Kind.B, 2, false, test, Progress(), Bag(), leftHanded = true)
        assertEquals("L", p.blocks[1].segments[0].sticking)
        assertEquals("LR", p.blocks[1].segments[1].sticking)
    }

    @Test fun `warm-up cues fit their time`() {
        for (k in Kind.entries) for (b in build(k, 1).blocks.filter { !it.hasClick }) {
            assertEquals(0, b.cues.first().atSec)
            assertTrue(b.cues.zipWithNext().all { (x, y) -> y.atSec - x.atSec >= 10 })
            assertTrue(b.cues.last().atSec <= b.freeSeconds - 10)
        }
    }
}
