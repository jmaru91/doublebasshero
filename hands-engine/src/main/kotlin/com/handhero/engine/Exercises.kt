package com.handhero.engine

/** The exercises, as segments. Right-handed; [SessionBuilder] mirrors them for left-handers. */
object Exercises {
    private const val BAR = 4
    private val W = Motion.WRIST
    private val OC = Motion.OPEN_CLOSE

    private fun s(beats: Int, sub: Sub, sticking: String, motion: Motion = W) = Segment(beats, sub, sticking, motion)

    fun beatsFor(seconds: Int, bpm: Int): Int = seconds * bpm / 60 / BAR * BAR

    private fun times(n: Int, u: List<Segment>) = List(n) { u }.flatten()

    // The ladders below are always played once, whole, and end on their longest group. At a
    // faster tempo they just take less time: nothing is added to fill the minutes. Only at
    // slow tempos, when one would pass six minutes, it stops at a shorter longest group.
    private const val LADDER_MAX_SEC = 360

    private fun ladder(bpm: Int, sizes: List<Int>, build: (Int) -> List<Segment>): List<Segment> =
        sizes.firstNotNullOfOrNull { n -> build(n).takeIf { l -> l.sumOf { it.beats } * 60 / bpm <= LADDER_MAX_SEC } } ?: build(sizes.last())

    /** Ch. 14: quarters then 8ths, one hand at a time. Groups of 1 to 8 bars. */
    fun quarterEighth(bpm: Int, quarterMotion: Motion): List<Segment> = ladder(bpm, listOf(8, 4, 2)) { longest ->
        fun u(hand: String, bars: Int) = listOf(s(bars * BAR, Sub.QUARTER, hand, quarterMotion), s(bars * BAR, Sub.EIGHTH, hand, OC))
        listOf(1, 2, 4, 8).filter { it <= longest }.flatMap { times(2, u("R", it)) + times(2, u("L", it)) }
    }

    /** Ch. 21: the same notes by wrist and open/close, then one hand each way. */
    fun sameSound(bpm: Int): List<Segment> = ladder(bpm, listOf(8, 4, 2)) { longest ->
        fun swap(sub: Sub, st: String, bars: Int) = listOf(s(bars * BAR, sub, st, W), s(bars * BAR, sub, st, OC))
        val split = listOf(s(2 * BAR, Sub.EIGHTH, "BR", Motion.SPLIT), s(2 * BAR, Sub.EIGHTH, "BL", Motion.SPLIT))
        times(if (longest > 2) 2 else 1, swap(Sub.EIGHTH, "R", 2) + swap(Sub.EIGHTH, "L", 2)) +
            (if (longest > 2) swap(Sub.EIGHTH, "R", 4) + swap(Sub.EIGHTH, "L", 4) else emptyList()) +
            times(2, swap(Sub.EIGHTH, "B", 2)) + times(if (longest > 2) 4 else 2, split) + times(2, swap(Sub.SIXTEENTH, "RL", 2)) +
            (if (longest > 2) times(2, swap(Sub.SIXTEENTH, "RL", 4)) else emptyList()) +
            (if (longest > 4) swap(Sub.SIXTEENTH, "RL", 8) else emptyList())
    }

    /** Ch. 8: short groups that double in length up to 16 bars, hands apart, then together. */
    fun starters(bpm: Int): List<Segment> = ladder(bpm, listOf(16, 8, 4)) { longest ->
        fun one(beats: Int) = listOf(s(beats, Sub.EIGHTH, "R"), s(beats, Sub.EIGHTH, "L"))
        fun two(beats: Int) = listOf(s(beats, Sub.EIGHTH, "RL"), s(beats, Sub.SIXTEENTH, "RL"))
        val long = listOf(8, 16).filter { it <= longest }
        times(4, one(2)) + times(3, one(4)) + times(2, one(8)) + times(2, one(16)) + long.flatMap { one(it * BAR) } +
            times(8, two(1)) + times(4, two(2)) + times(3, two(4)) + times(2, two(8)) + times(2, two(16)) + long.flatMap { two(it * BAR) }
    }

    /** Ch. 18: the leading hand never stops, the other joins every 4 bars. Half the time each lead. */
    fun strokeBuilder(total: Int): List<Segment> {
        fun u(lead: String, other: String) = listOf(s(4 * BAR, Sub.EIGHTH, lead), s(4 * BAR, Sub.SIXTEENTH, lead + other))
        val n = (total / (16 * BAR)).coerceAtLeast(1)
        return times(n, u("R", "L")) + times(n, u("L", "R"))
    }

    /** Ch. 15: 8ths, 12ths, 16ths, 12ths, in groups of 1 to 8 bars. Then again with the other hand leading. */
    fun pyramid(bpm: Int): List<Segment> = ladder(bpm, listOf(8, 4, 2)) { longest ->
        fun u(bars: Int, st: String) = listOf(
            s(bars * BAR, Sub.EIGHTH, st), s(bars * BAR, Sub.TWELFTH, st),
            s(bars * BAR, Sub.SIXTEENTH, st, OC), s(bars * BAR, Sub.TWELFTH, st),
        )
        fun lead(st: String) = listOf(1, 2, 4, 8).filter { it <= longest }.flatMap { times(if (it == 8) 1 else 2, u(it, st)) }
        lead("RL") + lead("LR")
    }

    /** Ch. 17: each hand alone, then together at double speed, through the subdivisions. Groups of 1, 2 and 4 bars. */
    fun alternatedPyramid(bpm: Int): List<Segment> = ladder(bpm, listOf(4, 2, 1)) { longest ->
        fun row(bars: Int, one: Sub, two: Sub, m: Motion) =
            listOf(s(bars * BAR, one, "R", m), s(bars * BAR, one, "L", m), s(bars * BAR, two, "RL", m))
        fun u(bars: Int) = row(bars, Sub.EIGHTH, Sub.SIXTEENTH, W) + row(bars, Sub.TWELFTH, Sub.TWENTY_FOURTH, W) +
            row(bars, Sub.SIXTEENTH, Sub.THIRTY_SECOND, OC) + row(bars, Sub.TWELFTH, Sub.TWENTY_FOURTH, W)
        listOf(1, 2, 4).filter { it <= longest }.flatMap { u(it) }
    }

    /** Ch. 9: hands apart, then together, so each hand plays twice the group. Up to 16 bars. */
    fun starterThree(bpm: Int): List<Segment> = ladder(bpm, listOf(16, 8, 4)) { longest ->
        fun u(beats: Int) = listOf(s(beats, Sub.EIGHTH, "R"), s(beats, Sub.EIGHTH, "L"), s(beats, Sub.SIXTEENTH, "RL"))
        times(4, u(2)) + times(4, u(4)) + times(2, u(8)) + times(2, u(16)) + listOf(8, 16).filter { it <= longest }.flatMap { u(it * BAR) }
    }

    /** Ch. 32: non-stop 16ths. */
    fun nonStop(total: Int): List<Segment> = List((total / 16).coerceAtLeast(1)) { s(16, Sub.SIXTEENTH, "RL") }

    /** Ch. 5, 6 and 25: singles in 8ths, then the sticking that lags behind in 16ths. Groups of 1 to 16 bars. */
    fun stickingWork(bpm: Int, sticking: String): List<Segment> = ladder(bpm, listOf(16, 8, 4)) { longest ->
        fun u(bars: Int) = listOf(s(bars * BAR, Sub.EIGHTH, "RL"), s(bars * BAR, Sub.SIXTEENTH, sticking))
        listOf(1 to 4, 2 to 3, 4 to 2, 8 to 2, 16 to 1).filter { it.first <= longest }.flatMap { (bars, n) -> times(n, u(bars)) }
    }

    /** Relaxed 8ths, for active rest and the slow ending: whole rounds of 4 bars right, left, both. */
    fun easy(total: Int, motion: Motion): List<Segment> {
        fun u(bars: Int) = listOf(s(bars * BAR, Sub.EIGHTH, "R", motion), s(bars * BAR, Sub.EIGHTH, "L", motion), s(bars * BAR, Sub.EIGHTH, "RL", motion))
        return times(((total + 6 * BAR) / (12 * BAR)).coerceAtLeast(1), u(4))
    }

    /** Ch. 22, no pad: finger control before open/close. */
    val fingerWarmup = listOf(
        Cue(0, "Thumb and index", "Hold the other fingers open with your free hand. Touch thumb and index, open, repeat. Change hand halfway."),
        Cue(40, "Thumb and middle", "Same movement with the middle finger. Keep a steady pace."),
        Cue(75, "Thumb and ring", "Ring finger: the one that does most of the second stroke in open / close."),
        Cue(110, "Thumb and little finger", "Small, controlled movements. The other fingers will follow a bit, that is normal."),
        Cue(140, "Whole hand", "Open and close the entire hand, both hands together."),
        Cue(170, "Thumbs", "Join your hands and roll the thumbs around each other, both directions."),
        Cue(200, "Sticks in the air", "Take your sticks. Light wrist strokes without hitting anything. Never force the end of the movement."),
    )

    /** Ch. 13, no click: find the flow. */
    val flow = listOf(
        Cue(0, "First stroke, right", "Closed hand. Throw the stick with the wrist and open the hand at impact. Keep every finger on the stick."),
        Cue(35, "First stroke, left", "Same with the left. The wrist is neutral, not bent down, when the stick lands."),
        Cue(70, "Second stroke, both hands in turn", "From the open hand, close the fingers to play. Let the rebound bring the wrist back up, in one movement."),
        Cue(110, "Right: slow, faster, slow", "Join the two strokes. Speed up little by little, slow down as soon as you lose the flow."),
        Cue(170, "Left: slow, faster, slow", "Same with the left. Straight 8ths, no shuffle, both strokes equally loud."),
        Cue(230, "Singles", "Both hands, right left. Start at a pace where it already flows. Don't think about each movement."),
    )

    /** Ch. 31, short version, no click: fewer strokes per hand, a bit faster each time. */
    val countdownWarmup: List<Cue> = buildList {
        val stages = listOf(16 to 45, 14 to 40, 12 to 40, 10 to 40, 8 to 35, 6 to 30, 4 to 25, 3 to 20, 2 to 15, 1 to 10)
        var at = 0
        for ((n, sec) in stages) {
            add(
                Cue(
                    at, if (n == 1) "Singles" else "$n per hand",
                    when (n) {
                        16 -> "Slow and easy, wrist only."
                        14, 12 -> "A little faster. Big, relaxed strokes."
                        10 -> "Fast enough to bring in open / close."
                        8, 6 -> "Faster again. Shoulders and neck loose."
                        4, 3 -> "Let the rebound do part of the work."
                        2 -> "Doubles."
                        else -> "As fast as you can stay loose, then slow down gradually."
                    },
                ),
            )
            at += sec
        }
    }
    const val COUNTDOWN_SEC = 300
}
