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

    private val fast = test.copy(singles = 230, rightOpenClose = 200, leftOpenClose = 200)
    private fun SessionPlan.tempos() = blocks.filter { it.type == BlockType.TEMPO }

    @Test fun `every session lasts about half an hour`() {
        for (t in slowLate + fast) for (k in Kind.entries) for (phase in 1..2) {
            val m = build(k, phase, t = t).millis / 60_000.0
            assertTrue(m in 21.0..33.0, "$k$phase at ${t.singles}: $m min")
        }
    }

    @Test fun `mid tempos are always there and never go up`() {
        assertEquals(listOf(140, 160, 180, 195, 205), build(Kind.B, 1, t = fast).tempos().map { it.bpm })
        assertEquals(listOf(true, false, false, false, false), build(Kind.B, 1, t = fast).tempos().map { it.steady })
        // 140 is already the lowest: no double.
        assertEquals(listOf(140, 155, 170, 180), build(Kind.B, 1).tempos().map { it.bpm })
        // Ten raises later the fast ones have moved away: one halfway comes in.
        var p = Progress()
        repeat(20) { val s = build(Kind.B, 1, p = p); p = Progression.apply(p, s, rate(s, BlockResult(Rating.CLEAN)), false) }
        val late = build(Kind.B, 1, p = p).tempos()
        assertEquals(140, late[0].bpm)
        assertEquals(listOf(true, true, false), late.take(3).map { it.steady })
        assertTrue(late[1].bpm in 155..170 && late.last().bpm > 210, late.map { it.bpm }.toString())
        for (k in Kind.entries) for (ph in 1..2) if (k != Kind.D || ph == 1) assertTrue(build(k, ph, t = fast).tempos().first().let { it.steady || it.bpm <= 150 }, "$k$ph")
    }

    @Test fun `the slowest tempo takes the special sticks or pad`() {
        assertEquals(Gear.HEAVY, build(Kind.B, 1, t = fast).tempos()[0].gear)
        assertTrue(build(Kind.B, 1, t = fast).tempos().drop(1).all { it.gear == Gear.BASE })
        assertEquals(120, build(Kind.C, 1, t = fast).tempos()[0].bpm)
        assertEquals(Gear.DEAD, build(Kind.C, 1, t = fast).tempos()[0].gear)
    }

    @Test fun `ladders are whole at every tempo and end on the longest group`() {
        val b = build(Kind.B, 1, t = fast).tempos()
        assertEquals(1, b.map { it.segments }.distinct().size)
        for (k in listOf(Kind.A, Kind.B, Kind.C, Kind.D)) for (x in build(k, 1, t = fast).tempos()) {
            assertEquals(x.segments.maxOf { it.beats }, x.segments.last().beats, "$k ${x.title}")
        }
        assertEquals(listOf(2, 4, 8, 16, 32, 64, 1, 2, 4, 8, 16, 32, 64), Phrase.of(b[0].segments).map { it.each })
    }

    @Test fun `light sessions are shorter and not rated`() {
        for (k in Kind.entries) for (phase in 1..2) {
            val p = build(k, phase, light = true)
            assertTrue(p.millis < build(k, phase).millis * 0.85, "$k$phase")
            assertTrue(p.blocks.none { it.rated })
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
        assertEquals(listOf(115, 130, 145, 155), Tempos.start(Kind.C, 1, test))
        assertEquals(listOf(58, 66, 73, 78), Tempos.start(Kind.C, 2, test))
        // Fast wrists don't make the open / close row faster.
        val real = TestResult(230, 170, 140, 200, 190, 160, 140, Rating.CLEAN)
        assertEquals(listOf(95, 110, 125, 135), Tempos.start(Kind.C, 1, real))
        assertEquals(listOf(95, 120, 125, 135), build(Kind.C, 1, t = real, bag = Bag(heavy = false, dead = false)).tempos().map { it.bpm })
        for (ph in 1..2) for (b in build(Kind.C, ph, t = real).tempos()) for (s in b.segments.filter { it.motion == Motion.OPEN_CLOSE }) {
            val perHand = s.sub.perBeat / 2.0 / (if (s.sticking.length == 2) 2 else 1)
            assertTrue(b.bpm * perHand <= 140, "${b.bpm} $s")
        }
        assertEquals(listOf(130, 140, 150), Tempos.start(Kind.D, 1, test))
        assertEquals(listOf(110, 120, 130), Tempos.start(Kind.D, 1, test.copy(stamina = Rating.BROKEN)))
    }

    @Test fun `gear follows the plan`() {
        fun tempos(k: Kind, ph: Int) = build(k, ph).blocks.filter { it.type == BlockType.TEMPO }.map { it.gear }
        assertEquals(List(4) { Gear.BASE }, tempos(Kind.A, 1))
        assertEquals(listOf(Gear.DEAD) + List(3) { Gear.BASE }, tempos(Kind.A, 2))
        assertEquals(listOf(Gear.HEAVY) + List(3) { Gear.BASE }, tempos(Kind.B, 1))
        assertEquals(listOf(Gear.DEAD) + List(3) { Gear.BASE }, tempos(Kind.C, 1))
        assertEquals(List(4) { Gear.BASE }, tempos(Kind.D, 1))
        assertEquals(Gear.HEAVY_DEAD, build(Kind.B, 1).blocks[0].gear)
        assertEquals(Gear.HEAVY, build(Kind.C, 1).blocks[0].gear)
        assertEquals(95, build(Kind.C, 1).blocks[1].bpm)
        assertEquals(48, build(Kind.C, 2).blocks[1].bpm)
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

    @Test fun `switching off the last pad or sticks brings in the other one`() {
        assertEquals(Bag(rebound = true, dead = false), Bag(rebound = false, dead = true).withDead(false))
        assertEquals(Bag(rebound = false, dead = true), Bag(rebound = true, dead = false).withRebound(false))
        assertEquals(Bag(normal = true, heavy = false), Bag(normal = false, heavy = true).withHeavy(false))
        assertEquals(Bag(normal = false, heavy = true), Bag(normal = true, heavy = false).withNormal(false))
        assertEquals(Bag(dead = false), Bag().withDead(false))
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
            p = Progression.apply(p, s, rate(s, clean) + (s.blocks.indexOfFirst { it.rated } to bad), false)
            p = Progression.apply(p, s, rate(s, clean), false)
            assertEquals(130, build(Kind.D, 1, p = p).blocks.first { it.rated }.bpm)
        }
        val s = build(Kind.D, 1)
        var p = Progression.apply(Progress(), s, rate(s, clean), false)
        p = Progression.apply(p, s, rate(s, clean), pain = true)
        assertEquals(130, build(Kind.D, 1, p = p).blocks.first { it.rated }.bpm)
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
        val p = Progress(mapOf("B1-0@NR" to 150, "B1-1@NR" to 150, "C1-0@ND" to 80))
        val r = Progression.retest(p, test.copy(singles = 200))
        assertEquals(mapOf("B1-0@NR" to 150, "B1-1@NR" to 155, "C1-0@ND" to 95), r.bpm)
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
            val at = clicks.associateBy { it.frame }
            b.segments.indices.forEach { i ->
                // One frame either way: 0.02 ms, the rounding of the same number computed in two ways.
                val f = ((4 + c.startBeat(i)) * 60.0 * sr / b.bpm).toLong()
                val c0 = at[f] ?: at[f - 1] ?: at[f + 1]
                assertTrue(c0 != null && c0.kind in setOf(ClickKind.CHANGE, ClickKind.BAR), "$k$ph group $i")
            }
        }
    }

    @Test fun `in short groups the high click marks the pattern, not every group`() {
        fun kinds(seg: List<Segment>) = ClickTrack(seg, 120, 48_000, 0).let { c -> c.clicks(0, 48_000L * 30).map { it.kind.name.take(2) } }
        fun g(b: Int, u: Sub, h: String) = Segment(b, u, h, Motion.WRIST)
        val two = List(3) { listOf(g(1, Sub.EIGHTH, "RL"), g(1, Sub.SIXTEENTH, "RL")) }.flatten()
        assertEquals("CH BA CH BA CH BA", kinds(two).joinToString(" "))
        val one = List(2) { listOf(g(2, Sub.EIGHTH, "R"), g(2, Sub.EIGHTH, "L")) }.flatten()
        assertEquals("CH BE BA BE CH BE BA BE", kinds(one).joinToString(" "))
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

    @Test fun `the voice always names what comes next, before it comes`() {
        val b = build(Kind.B, 1, t = fast).tempos()[1]
        val said = Cues.of(b.segments, b.bpm)
        assertEquals("Next, 1 bar each, right", said[0].text)
        assertTrue(said.any { it.text == "Next, 1 beat each" }, said.toString())
        assertTrue(Cues.of(build(Kind.C, 1).tempos()[1].segments, 155).any { it.text == "Next, 1 bar each, left leads" })
        for (k in Kind.entries) for (ph in 1..2) for (x in build(k, ph, t = fast).blocks.filter { it.hasClick }) for (p in Phrase.of(x.segments).filter { it.quick }.drop(1)) {
            val c = Cues.of(x.segments, x.bpm).last { it.beat < p.startBeat }
            assertTrue(c.text.length <= 30, "$k$ph: $c")
        }
        for (k in Kind.entries) for (ph in 1..2) for (x in build(k, ph, t = fast).blocks.filter { it.hasClick }) {
            val starts = x.segments.runningFold(0) { a, s -> a + s.beats }
            for (c in Cues.of(x.segments, x.bpm)) {
                // The announced hand is the one of the first group that starts after the words.
                val next = starts.indexOfFirst { it > c.beat }
                val hand = Regex("(?:^Next, |each, )(right|left)$|(?:^Next, |each, )(right|left), ").find(c.text)?.let { m -> m.groupValues.drop(1).first { it.isNotEmpty() } }
                if (hand != null && "leads" !in c.text) {
                    val phrase = "each" in c.text
                    val seg = if (phrase) Phrase.of(x.segments).first { it.startBeat > c.beat }.segments[0] else x.segments[next]
                    assertEquals(hand, seg.shortHands.substringBefore(" "), "$k$ph ${x.title}: $c")
                }
                assertTrue(c.beat >= 0)
            }
        }
    }

    @Test fun `a phrase says what repeats`() {
        val p = Phrase.of(build(Kind.B, 1).tempos()[0].segments)
        assertEquals("2 beats" to "Right → Left", p[0].length to p[0].description)
        assertEquals("1 beat" to "8ths → 16ths", p[6].length to p[6].description)
        assertTrue(p[0].quick && p[6].quick && !p[5].quick)
        val d = Phrase.of(build(Kind.D, 1).tempos()[0].segments)[0]
        assertEquals("Right 8ths → Left 8ths → Both 16ths", d.description)
        assertEquals(6, Notation.rows(build(Kind.D, 1).tempos()[0].segments)[0].beats)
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

    @Test fun `the notation shows every stroke of every block, in the right place`() {
        for (k in Kind.entries) for (ph in 1..2) for (b in build(k, ph).blocks.filter { it.hasClick }) {
            val written = Notation.rows(b.segments).joinToString("") { row -> Notation.beats(b.segments, row).joinToString("") { it.hands } }
            val played = b.segments.joinToString("") { s -> (0 until s.beats * s.sub.perBeat).map { s.handAt(it) }.joinToString("") }
            assertEquals(played, written, "$k$ph ${b.title}")
        }
    }

    @Test fun `a bar can hold two groups, notes stay inside and never overlap`() {
        val seg = listOf(Segment(2, Sub.EIGHTH, "R", Motion.WRIST), Segment(2, Sub.THIRTY_SECOND, "RL", Motion.OPEN_CLOSE), Segment(2, Sub.TWELFTH, "B", Motion.WRIST))
        val rows = listOf(RowView(0, 4), RowView(4, 2))
        assertEquals(listOf("RR", "RR", "RLRLRLRL", "RLRLRLRL"), Notation.beats(seg, rows[0]).map { it.hands })
        assertEquals(listOf(true, false, true, false), Notation.beats(seg, rows[0]).map { it.motionChanges })
        for (width in listOf(280f, 340f, 420f)) for (row in rows) {
            val heads = Notation.layout(Notation.beats(seg, row), width).filterIsInstance<Shape.Head>()
            assertTrue(heads.first().x - heads.first().w / 2 > 4f && heads.last().x + heads.last().w / 2 < width - 4f)
            assertTrue(heads.zipWithNext().all { (a, c) -> c.x - a.x > (a.w + c.w) / 2 })
        }
    }
}
