package com.doublebasshero.engine

import kotlinx.serialization.Serializable

/** What a calendar day is for. BENCHMARK is a Speed/Endurance slot used for the level test. */
@Serializable
enum class DayType(val letter: Char, val title: String) {
    SPEED('S', "Speed"),
    HYBRID('H', "Hybrid"),
    ENDURANCE('E', "Endurance"),
    REST('R', "Rest"),
    BENCHMARK('B', "Benchmark");

    val isTraining: Boolean get() = this != REST

    companion object {
        /** Day types with their own start BPMs and weekly progression. */
        val PROGRESSING = listOf(SPEED, HYBRID, ENDURANCE)
    }
}

@Serializable
enum class Exercise(val title: String, val description: String) {
    FLOOR_HIP("Floor Hip", "Trains the upper legs"),
    FLOOR_HEEL_UP("Floor Heel-Up", "Calf · the slow rotation"),
    FLOOR_HEEL_DOWN("Floor Heel-Down", "Calf and shin · the fast rotation, feet planted"),
    FLOOR_ELEVATED_TAPS("Floor Elevated Taps", "Elevated ankle rotation, off the floor"),
    PEDAL_ELEVATED_TAPS("Pedal Elevated Taps", "Elevated ankle rotation, on the pedals"),
    PEDAL_NORMAL("Pedal Normal", "Full technique in normal playing position"),
}

enum class Quest(val number: Int, val title: String) {
    PERFECT_FORM(1, "Perfect Form"),
    FLOOR_TRIO(2, "The Floor Trio"),
    ANKLE_PATH(3, "4-Stage Ankle Path"),
    ENDGAME(4, "The Endgame"),
}

data class Level(
    val number: Int,
    val minBpm: Int,
    val maxBpm: Int,
    val quest: Quest,
    val exercises: List<Exercise>,
    val setsPerExercise: Int,
    val setDurationSec: Int,
) {
    /** No set ever goes above the cap. */
    val cap: Int get() = maxBpm

    /** Passing 4:00 of non-stop 16ths at this BPM moves to the next level. */
    val benchmarkBpm: Int get() = maxBpm + 1

    val isTop: Boolean get() = number == Levels.all.last().number
}

object Levels {
    private val floorTrio = listOf(Exercise.FLOOR_HIP, Exercise.FLOOR_HEEL_UP, Exercise.FLOOR_HEEL_DOWN, Exercise.PEDAL_NORMAL)
    private val ankle = listOf(Exercise.FLOOR_ELEVATED_TAPS, Exercise.PEDAL_ELEVATED_TAPS, Exercise.PEDAL_NORMAL)
    private val pedal = listOf(Exercise.PEDAL_NORMAL)

    val all: List<Level> = listOf(
        Level(1, 60, 69, Quest.PERFECT_FORM, floorTrio, 3, 120),
        Level(2, 70, 79, Quest.PERFECT_FORM, floorTrio, 3, 120),
        Level(3, 80, 99, Quest.PERFECT_FORM, floorTrio, 3, 120),
        Level(4, 100, 119, Quest.FLOOR_TRIO, floorTrio, 3, 120),
        Level(5, 120, 139, Quest.FLOOR_TRIO, floorTrio, 3, 120),
        Level(6, 140, 159, Quest.ANKLE_PATH, ankle, 3, 180),
        Level(7, 160, 179, Quest.ANKLE_PATH, ankle, 4, 180),
        Level(8, 180, 199, Quest.ENDGAME, pedal, 8, 180),
        Level(9, 200, 209, Quest.ENDGAME, pedal, 10, 180),
        Level(10, 210, 220, Quest.ENDGAME, pedal, 10, 240),
    )

    fun forTrueBpm(bpm: Int): Level =
        all.firstOrNull { bpm in it.minBpm..it.maxBpm } ?: if (bpm < all.first().minBpm) all.first() else all.last()

    fun byNumber(number: Int): Level = all.first { it.number == number }
}

/** For periods without pedals (e.g. holidays): floor exercises only. */
object NoPedals {
    fun exercises(level: Level): List<Exercise> =
        if (level.number <= 5) listOf(Exercise.FLOOR_HIP, Exercise.FLOOR_HEEL_UP, Exercise.FLOOR_HEEL_DOWN)
        else listOf(Exercise.FLOOR_HEEL_DOWN, Exercise.FLOOR_ELEVATED_TAPS)

    /**
     * Pedal Normal's sets are spread over the floor exercises, so the session keeps
     * its length. Extra sets go to the more advanced (later) exercises.
     */
    fun baseSets(level: Level): Map<Exercise, Int> {
        val ex = exercises(level)
        val total = level.exercises.size * level.setsPerExercise
        val extra = total % ex.size
        return ex.withIndex().associate { (i, e) -> e to total / ex.size + if (i >= ex.size - extra) 1 else 0 }
    }
}

/** The foot that plays in a one-foot set (§3.13c). */
enum class Foot(val title: String) {
    LEFT("Left foot"),
    RIGHT("Right foot");

    val other: Foot get() = if (this == LEFT) RIGHT else LEFT
}

/** What one bar of the metronome pattern asks the player to do. */
enum class BarKind { SIXTEENTHS, EIGHTHS, REST }

object Patterns {
    fun forDay(type: DayType): List<BarKind> = when (type) {
        DayType.SPEED -> listOf(BarKind.SIXTEENTHS, BarKind.REST, BarKind.REST, BarKind.REST)
        DayType.HYBRID -> listOf(BarKind.EIGHTHS, BarKind.SIXTEENTHS)
        DayType.ENDURANCE, DayType.BENCHMARK -> listOf(BarKind.SIXTEENTHS)
        DayType.REST -> emptyList()
    }

    /**
     * The pattern as one entry per quarter beat, at cap [stage] (§3.9b): Speed plays
     * 1, 2 or 3 bars of 16ths before its 3 bars of rest; Hybrid switches every bar,
     * then every half bar, then plays 1 beat of 8ths and 3 of 16ths.
     */
    fun beats(type: DayType, stage: Int = 0): List<BarKind> {
        fun bars(vararg b: BarKind) = b.flatMap { bar -> List(4) { bar } }
        return when (type) {
            DayType.SPEED -> List(4 * (1 + stage.coerceIn(0, 2))) { BarKind.SIXTEENTHS } + bars(BarKind.REST, BarKind.REST, BarKind.REST)
            DayType.HYBRID -> when (stage.coerceIn(0, 2)) {
                0 -> bars(BarKind.EIGHTHS, BarKind.SIXTEENTHS)
                1 -> listOf(BarKind.EIGHTHS, BarKind.EIGHTHS, BarKind.SIXTEENTHS, BarKind.SIXTEENTHS)
                else -> listOf(BarKind.EIGHTHS, BarKind.SIXTEENTHS, BarKind.SIXTEENTHS, BarKind.SIXTEENTHS)
            }
            else -> forDay(type).flatMap { bar -> List(4) { bar } }
        }
    }

    /**
     * The accent on [beat] of looping [beats], or null for a plain click: beat 1 of every bar
     * and every change of pattern, also mid-bar (§3.9b). High for 16ths, low otherwise.
     */
    fun accentAt(beats: List<BarKind>, beat: Long): BarKind? {
        if (beats.isEmpty()) return null
        val kind = beats[(beat % beats.size).toInt()]
        val previous = beats[(beat - 1).mod(beats.size.toLong()).toInt()]
        return if (beat % 4 == 0L || kind != previous) kind else null
    }
}

/** At the cap, an exercise gets harder by stages instead of faster (§3.9b). */
object CapStages {
    /** Speed and Hybrid: 2 stages; Endurance: one per minute its sets can grow toward 4:00. */
    fun max(level: Level, type: DayType): Int = when (type) {
        DayType.SPEED, DayType.HYBRID -> 2
        DayType.ENDURANCE -> ((Benchmark.DURATION_SEC - level.setDurationSec) / 60).coerceAtLeast(0)
        else -> 0
    }

    /** Endurance stages lengthen the set by a minute each; the other day types keep the level's. */
    fun setDurationSec(level: Level, type: DayType, stage: Int): Int =
        if (type == DayType.ENDURANCE) level.setDurationSec + 60 * stage.coerceIn(0, max(level, type)) else level.setDurationSec

    /** What [stage] asks for, in a few words (Today, the week review, the Guide). */
    fun describe(level: Level, type: DayType, stage: Int): String {
        val s = stage.coerceIn(0, max(level, type))
        return when {
            s == 0 -> "normal pattern"
            type == DayType.SPEED -> "${s + 1} bars of 16ths"
            type == DayType.HYBRID -> if (s == 1) "half-bar 8ths and 16ths" else "1 beat of 8ths, 3 of 16ths"
            else -> "${setDurationSec(level, type, s) / 60}:00 sets"
        }
    }
}

@Serializable
enum class FormRating(val score: Int, val title: String) {
    CLEAN(2, "Clean"),
    SHAKY(1, "Shaky"),
    BROKEN(0, "Broken"),
}

enum class WarmupKind { BODYWEIGHT, HAND_FOOT }

/**
 * A warm-up exercise (§3.6). Hand–Foot: one bar of 16ths, repeated, one character per
 * 16th: [feet] 'R' / 'L' = which foot, [snare] 'R' / 'L' = which hand, '-' = silent.
 * It plays [tempo] × the True BPM, for at least [seconds] in whole bars. Bodyweight exercises have no
 * notes: [reps] reps, [repsPerBar] in a bar, with a cue for the first and the second half of a rep.
 */
data class WarmupExercise(
    val kind: WarmupKind,
    val title: String,
    val subtitle: String,
    val feet: String = "",
    val snare: String = "",
    val tempo: Double = 1.0,
    val seconds: Int = 0,
    val reps: Int = 0,
    val repsPerBar: Int = 1,
    val cues: Pair<String, String> = "" to "",
    val figure: Figure? = null,
)

object Warmup {
    /** Bodyweight exercises play at the same tempo at every level. */
    const val BODYWEIGHT_BPM = 60

    private fun squats(reps: Int) = WarmupExercise(
        WarmupKind.BODYWEIGHT, "Squats", "$reps reps · 2 clicks down, 2 up", reps = reps, cues = "Down" to "Up", figure = Figures.SQUAT,
    )

    // An even number: the same reps for each leg.
    private val lunges = WarmupExercise(
        WarmupKind.BODYWEIGHT, "Reverse lunges", "16 reps · step back, change leg every rep: 2 clicks down, 2 up",
        reps = 16, cues = "Down" to "Up", figure = Figures.LUNGE,
    )

    // Half a minute: more jumps would tire the calves right before the sets.
    private val jacks = WarmupExercise(
        WarmupKind.BODYWEIGHT, "Jumping jacks", "32 reps · one per click",
        reps = 32, repsPerBar = 4, cues = "Out" to "In", figure = Figures.JACK,
    )

    /** What opens the warm-up, about a minute: one of these per session, in turn (§3.6). */
    val openers: List<List<WarmupExercise>> = listOf(listOf(squats(15)), listOf(lunges), listOf(jacks, squats(8)))
    private const val LUNGES = 1
    private const val JACKS = 2

    /** Which of the [openers] a session of [type] on [date] gets. No jumping jacks on Speed days: fresh legs. */
    fun rotationFor(date: java.time.LocalDate, type: DayType): Int {
        val turn = date.toEpochDay().mod(openers.size)
        return if (type == DayType.SPEED && turn == JACKS) LUNGES else turn
    }

    /**
     * The warm-up of a session: an opener ([rotation]), then Hand–Foot 1 and 2. [floor] (deload weeks,
     * no-pedals mode): foot on the floor, 1:00 each at 85% of the True BPM instead of
     * 2:00 at the True BPM.
     */
    fun exercises(floor: Boolean, rotation: Int = 0): List<WarmupExercise> {
        val (tempo, seconds) = if (floor) 0.85 to 60 else 1.0 to 120
        val where = if (floor) "on the floor" else "on the pedal"
        val hand = if (floor) "snare or thigh" else "snare"
        return openers[rotation.mod(openers.size)] + listOf(
            WarmupExercise(
                WarmupKind.HAND_FOOT, "Hand–Foot 1", "16ths · right foot $where on the beat, left hand on the $hand",
                feet = "R-".repeat(8), snare = "-L".repeat(8), tempo = tempo, seconds = seconds,
            ),
            WarmupExercise(
                WarmupKind.HAND_FOOT, "Hand–Foot 2", "16ths · right hand on the $hand on the beat, left foot $where",
                feet = "-L".repeat(8), snare = "R-".repeat(8), tempo = tempo, seconds = seconds,
            ),
        )
    }

    /** The pause after the opener, until Ready. */
    fun sitDownTitle(floor: Boolean): String = if (floor) "Sit down" else "Sit at the kit"

    /** Metronome tempo (quarter clicks); [base] is the True BPM. */
    fun bpm(ex: WarmupExercise, base: Int): Int =
        if (ex.kind == WarmupKind.BODYWEIGHT) BODYWEIGHT_BPM else (base * ex.tempo).toInt().coerceAtLeast(MIN_BPM)

    const val MIN_BPM = 40

    /** Bodyweight: the bars its reps take. Hand–Foot: the fewest whole bars (4 clicks each) that fill its time. */
    fun bars(ex: WarmupExercise, bpm: Int): Int =
        if (ex.kind == WarmupKind.BODYWEIGHT) ex.reps / ex.repsPerBar else (ex.seconds * bpm + 239) / 240

    /** Exact length in ms (count-in excluded). */
    fun millis(ex: WarmupExercise, bpm: Int): Long = bars(ex, bpm) * 4 * 60_000L / bpm
}

/** Rest timers: when one runs out, the next set starts on its own (§3.6). */
object Rests {
    const val SHORT_SEC = 20
    const val LONG_SEC = 60

    /** After Ready on the sit-down, the warm-up goes on after this countdown. */
    const val SIT_DOWN_COUNTDOWN_SEC = 10
}

/** The benchmark: 4:00 of non-stop 16ths with clean form. */
object Benchmark {
    const val DURATION_SEC = 240
}

/**
 * BPM steps of one day type, set by the ratings. The ramp between sets and the
 * weekly progression use the same steps.
 */
data class RampSteps(
    /** After a Clean (or unrated) set; also the weekly step for an all-Clean week. */
    val clean: Int,
    /** After two Clean sets in a row: strong enough to push. */
    val strong: Int,
    /** After a Broken set (≤ 0): back one step on Speed and Hybrid. */
    val broken: Int,
)

/** Steeper on Speed and Hybrid: fatigue doesn't build up there, so the limit is pure speed. */
object Ramp {
    val ENDURANCE = RampSteps(clean = 2, strong = 4, broken = 0)
    val HYBRID = RampSteps(clean = 3, strong = 6, broken = -3)
    val SPEED = RampSteps(clean = 4, strong = 8, broken = -4)

    fun of(type: DayType): RampSteps = when (type) {
        DayType.SPEED -> SPEED
        DayType.HYBRID -> HYBRID
        else -> ENDURANCE
    }
}
