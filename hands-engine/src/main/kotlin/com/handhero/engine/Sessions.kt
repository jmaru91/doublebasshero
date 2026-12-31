package com.handhero.engine

import kotlinx.serialization.Serializable
import kotlin.math.min

/** Results of the initial test (highest clean BPM), repeated in every second deload. */
@Serializable
data class TestResult(
    val singles: Int,
    val doubles: Int,
    val paradiddle: Int,
    val rightWrist: Int,
    val leftWrist: Int,
    val rightOpenClose: Int,
    val leftOpenClose: Int,
    /** Five minutes of 16ths at [Tempos.STAMINA_BPM]. */
    val stamina: Rating,
) {
    /** The sticking that needs work before the sticking workout: below 180, the slower of the two. */
    val weakSticking: String? get() = when {
        min(doubles, paradiddle) >= Tempos.STICKING_GOAL -> null
        doubles <= paradiddle -> "RRLL"
        else -> "RLRRLRLL"
    }

    companion object {
        /** Where the plan starts before any test: 200 BPM singles by wrist. */
        val DEFAULT = TestResult(200, 180, 180, 170, 170, 165, 165, Rating.CLEAN)
    }
}

object Tempos {
    const val STAMINA_BPM = 130
    const val STICKING_GOAL = 180
    const val MIN = 40
    const val MAX = 300

    /** The alternated pyramid tops at 32nds, so its click runs at half speed. */
    fun isHalf(track: String): Boolean = track.startsWith("C2") && !track.endsWith("S")

    fun step(track: String): Int = if (isHalf(track)) 3 else 5
    fun deadPadDrop(track: String): Int = if (isHalf(track)) 10 else 20

    /** Starting tempos on the normal sticks and rebound pad. Phase 1 = weeks 1–3, 2 = from week 5. */
    fun start(kind: Kind, phase: Int, t: TestResult): List<Int> {
        val scale = t.singles / 200.0
        return when (kind) {
            Kind.A -> {
                val top = round5(min(t.rightOpenClose, t.leftOpenClose) * 0.9).coerceIn(100, 180)
                listOf(top - 50, top - 30, top - 15, top)
            }
            Kind.B -> listOf(140, 155, 170, 180).map { round5(it * scale) }
            Kind.C -> if (phase == 1) listOf(140, 155, 170, 180).map { round5(it * scale) }
            else listOf(70, 78, 85, 90).map { (it * scale).toInt() }
            Kind.D -> {
                val drop = when (t.stamina) { Rating.CLEAN -> 0; Rating.SHAKY -> 10; Rating.BROKEN -> 20 }
                val top = min(150, round5(t.singles * 0.75)) - drop
                listOf(top - 20, top - 10, top)
            }
        }.map { it.coerceIn(MIN, MAX) }
    }
}

/** Current tempos per track and gear, and how many all-clean sessions in a row. */
@Serializable
data class Progress(val bpm: Map<String, Int> = emptyMap(), val streak: Map<String, Int> = emptyMap()) {
    fun key(track: String, gear: Gear) = "$track@${gear.code}"

    /** The tempo of [track] on [gear]: its own if it was played before, else derived from [start]. */
    fun bpmFor(track: String, gear: Gear, start: Int): Int =
        bpm[key(track, gear)]
            ?: (start - if (gear.pad == Pad.DEAD) Tempos.deadPadDrop(track) else 0).coerceIn(Tempos.MIN, Tempos.MAX)
}

object SessionBuilder {
    const val PHASE_ONE = 1
    const val PHASE_TWO = 2

    fun build(kind: Kind, phase: Int, deload: Boolean, test: TestResult, progress: Progress, bag: Bag, leftHanded: Boolean = false): SessionPlan {
        val starts = Tempos.start(kind, phase, test)
        val all = starts.indices.map { i -> tempoBlock(kind, phase, i, starts[i], test, progress, bag, deload) }
        val work = if (deload) all.take(2) else all
        val blocks = buildList {
            add(warmup(kind, bag))
            if (kind == Kind.A) add(Block(BlockType.FLOW, "Find the flow", bag.adapt(Gear.BASE), "No click. Slow is fine, the flow matters more than speed.", freeSeconds = 300, cues = Exercises.flow))
            work.forEachIndexed { i, b ->
                if (kind == Kind.D && i > 0) add(easy(b.gear))
                add(b)
            }
            add(cooldown(kind, bag))
        }
        val plan = SessionPlan(kind, phase, deload, blocks)
        return if (leftHanded) mirror(plan) else plan
    }

    private fun warmup(kind: Kind, bag: Bag): Block =
        if (kind == Kind.A) Block(BlockType.WARMUP, "Finger warm-up", Gear.HANDS, "No pad needed. Never push into pain.", freeSeconds = 240, cues = Exercises.fingerWarmup)
        else Block(
            BlockType.WARMUP, "Countdown warm-up", bag.adapt(if (kind == Kind.B) Gear.HEAVY_DEAD else Gear.HEAVY),
            "No click. Same number of strokes per hand, right then left, a bit faster at every stage.",
            freeSeconds = Exercises.COUNTDOWN_SEC, cues = Exercises.countdownWarmup,
        )

    private fun gearFor(kind: Kind, phase: Int, i: Int): Gear = when {
        i > 0 -> Gear.BASE
        kind == Kind.A && phase >= PHASE_TWO -> Gear.DEAD
        kind == Kind.B -> Gear.HEAVY
        kind == Kind.C -> Gear.DEAD
        else -> Gear.BASE
    }

    private fun tempoBlock(kind: Kind, phase: Int, i: Int, start: Int, test: TestResult, progress: Progress, bag: Bag, deload: Boolean): Block {
        val gear = bag.adapt(gearFor(kind, phase, i))
        val weak = test.weakSticking
        // One tempo in four of session C goes to doubles or paradiddles when they lag behind.
        if (kind == Kind.C && i == 1 && weak != null) {
            val name = if (weak == "RRLL") "Doubles" else "Paradiddles"
            val track = "C$phase-${if (weak == "RRLL") "D" else "P"}S"
            val bpm = progress.bpmFor(track, gear, round5(min(test.doubles, test.paradiddle) * 0.85).coerceAtLeast(60))
            return Block(
                BlockType.TEMPO, name, gear, "Play every stroke with the wrist, don't leave the second one to the rebound.",
                bpm, Exercises.stickingWork(Exercises.beatsFor(300, bpm), weak), track = track, rated = !deload,
            )
        }
        val track = "${kind.name}$phase-$i"
        val bpm = progress.bpmFor(track, gear, start)
        val total = Exercises.beatsFor(if (kind == Kind.A) 240 else 300, bpm)
        val (title, tip, segments) = when (kind) {
            Kind.A -> if (phase == PHASE_ONE) {
                val q = if (i < 2) Motion.OPEN_CLOSE else Motion.WRIST
                Triple(
                    "Quarters to 8ths",
                    if (i < 2) "Everything open / close, quarters too. Keep the same motion when the 8ths start."
                    else "Quarters by wrist, 8ths open / close. The wrist keeps moving as if it still played quarters.",
                    Exercises.quarterEighth(total, q),
                )
            } else Triple("Same sound", "Wrist and open / close must sound identical: same volume, same spacing, no shuffle.", Exercises.sameSound(total))
            Kind.B -> if (phase == PHASE_ONE) Triple("Starters 1 and 2", "Every longer group must feel exactly like the short one before it.", Exercises.starters(total, if (i == 3) 8 else 16))
            else Triple("Single stroke builder", "The leading hand never notices the other one coming in. The second hand lands exactly in between.", Exercises.strokeBuilder(total))
            Kind.C -> if (phase == PHASE_ONE) Triple("Pyramid", "8ths and 12ths by wrist, 16ths open / close. Land on the new speed at once.", Exercises.pyramid(total))
            else Triple("Alternated pyramid", "Wrist up to the triplets, open / close on the fastest row. Flat volume.", Exercises.alternatedPyramid(total))
            Kind.D -> if (phase == PHASE_ONE) Triple("Starter 3", "Each hand plays twice the group. Breathe, and stay relaxed when both come together.", Exercises.starterThree(total))
            else Triple("Five minutes", "If you stiffen up, drop to triplets or 8ths without stopping, breathe, and go back to 16ths.", Exercises.nonStop(total))
        }
        return Block(BlockType.TEMPO, title, gear, tip, bpm, segments, track = track, rated = !deload)
    }

    private fun easy(gear: Gear) = Block(
        BlockType.EASY, "Easy playing", gear, "Loosen shoulders, neck and grip. Big, light strokes.", 80,
        Exercises.easy(Exercises.beatsFor(120, 80), Motion.WRIST),
    )

    private fun cooldown(kind: Kind, bag: Bag) = Block(
        BlockType.COOLDOWN, "Slow ending", bag.adapt(Gear.BASE),
        "Back to the perfect motion. Never end on the fastest tempo.", 90,
        Exercises.easy(Exercises.beatsFor(180, 90), if (kind == Kind.A) Motion.OPEN_CLOSE else Motion.WRIST),
    )

    private fun mirror(p: SessionPlan): SessionPlan {
        fun swap(s: String) = s.replace("Right", "\u0001").replace("right", "\u0002").replace("Left", "Right").replace("left", "right").replace("\u0001", "Left").replace("\u0002", "left")
        return p.copy(blocks = p.blocks.map { b ->
            b.copy(segments = b.segments.map { it.mirrored() }, tip = swap(b.tip), cues = b.cues.map { Cue(it.atSec, swap(it.title), swap(it.text)) })
        })
    }
}

object Progression {
    /** All-clean sessions in a row needed to go up. */
    const val STREAK = 2

    /**
     * New tempos after a session. All tempos clean and relaxed twice in a row: all go up.
     * A broken tempo goes down. Anything else holds. With pain nothing goes up.
     */
    fun apply(p: Progress, plan: SessionPlan, results: Map<Int, BlockResult>, pain: Boolean): Progress {
        if (plan.deload) return p
        val rated = plan.blocks.withIndex().filter { it.value.rated }
        if (rated.isEmpty() || results.isEmpty()) return p
        val bpm = p.bpm.toMutableMap()
        for ((i, b) in rated) {
            val r = results[i] ?: continue
            val k = p.key(b.track!!, b.gear)
            bpm[k] = if (r.rating == Rating.BROKEN) (b.bpm - Tempos.step(b.track)).coerceAtLeast(Tempos.MIN) else b.bpm
        }
        // Same exercises, same gear: only then two sessions are "the same".
        val s = rated.joinToString("|") { p.key(it.value.track!!, it.value.gear) }
        val complete = rated.all { results[it.index] != null }
        val clean = complete && !pain && rated.all { results.getValue(it.index).let { r -> r.rating == Rating.CLEAN && !r.tense } }
        val streak = p.streak.toMutableMap()
        if (!clean) {
            if (complete || pain || results.values.any { it.rating != Rating.CLEAN || it.tense }) streak[s] = 0
        } else {
            val n = (streak[s] ?: 0) + 1
            if (n >= STREAK) {
                for ((_, b) in rated) bpm[p.key(b.track!!, b.gear)] = (b.bpm + Tempos.step(b.track)).coerceAtMost(Tempos.MAX)
                streak[s] = 0
            } else streak[s] = n
        }
        return Progress(bpm, streak)
    }

    /** After a retest: tempos below the new starting point catch up, none goes down. */
    fun retest(p: Progress, t: TestResult): Progress {
        val bpm = p.bpm.toMutableMap()
        for (kind in Kind.entries) for (phase in 1..2) Tempos.start(kind, phase, t).forEachIndexed { i, start ->
            val track = "${kind.name}$phase-$i"
            for (k in p.bpm.keys.filter { it.startsWith("$track@") }) {
                val fresh = start - if (k.endsWith("D")) Tempos.deadPadDrop(track) else 0
                bpm[k] = maxOf(p.bpm.getValue(k), fresh)
            }
        }
        return p.copy(bpm = bpm)
    }
}
