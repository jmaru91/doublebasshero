package com.doublebasshero.engine

/** One move of a rep, [atMs] into the loop: [cue] is said and shown. [effort]: the contraction, false = the way back. */
data class CadenceBeat(val atMs: Long, val cue: String, val effort: Boolean)

/**
 * The guided pace of an exercise (§3.15): its [beats] repeat every [loopMs], after a short lead-in.
 * There is one beat per pose of the figure, which moves from pose to pose with them.
 */
data class Cadence(val loopMs: Long, val beats: List<CadenceBeat>) {
    private val repsPerLoop = beats.count { it.effort }

    /** Beats started by [elapsedMs] of the exercise; 0 during the lead-in. */
    fun beatsBy(elapsedMs: Long): Int {
        val t = elapsedMs - LEAD_MS
        if (t < 0) return 0
        return (t / loopMs).toInt() * beats.size + beats.count { it.atMs <= t % loopMs }
    }

    /** The beat going on at [elapsedMs], or null during the lead-in. */
    fun beatAt(elapsedMs: Long): CadenceBeat? = beatsBy(elapsedMs).takeIf { it > 0 }?.let { beats[(it - 1) % beats.size] }

    /** 1-based rep at [elapsedMs]; 0 during the lead-in. */
    fun repAt(elapsedMs: Long): Int {
        val n = beatsBy(elapsedMs)
        return n / beats.size * repsPerLoop + beats.take(n % beats.size).count { it.effort }
    }

    fun reps(durationMs: Long): Int = ((durationMs - LEAD_MS) / loopMs).toInt() * repsPerLoop

    /** Where the figure is in its loop: it moves for a second at each beat, then holds. */
    fun phase(elapsedMs: Long): Double {
        val t = elapsedMs - LEAD_MS
        if (t < 0) return 0.0
        val inLoop = t % loopMs
        val i = beats.indexOfLast { it.atMs <= inLoop }
        val gap = (beats.getOrNull(i + 1)?.atMs ?: loopMs) - beats[i].atMs
        val moved = (inLoop - beats[i].atMs).toDouble() / minOf(MOVE_MS, gap)
        return (i + moved.coerceAtMost(1.0)) / beats.size
    }

    companion object {
        /** Time to hear the exercise's name and get in position. */
        const val LEAD_MS = 2000L
        private const val MOVE_MS = 1000L
    }
}

/** One exercise of the rest-day routine (§3.15): bodyweight, on the floor. */
data class RoutineExercise(
    val title: String,
    /** How to do it, with an easier option where it helps. */
    val how: String,
    val figure: Figure,
    /** One side for the first half, the other side for the second. */
    val switchSides: Boolean = false,
    /** When to contract and release; null = held still, or at your own pace. */
    val cadence: Cadence? = null,
)

/**
 * The optional full-body routine of a rest day (§3.15): a habit, not a gym workout, and light on
 * the legs because the next session is often Speed. Two versions take turns; the stretching is the same.
 */
enum class RestRoutine(val title: String, val strength: List<RoutineExercise>) {
    A(
        "Routine A",
        listOf(
            RestRoutines.PUSH_UPS,
            RoutineExercise("Superman", "Face down: lift chest, arms and legs a little, hold, lower. Easier: chest and arms only.", Figures.SUPERMAN, cadence = RestRoutines.SUPERMAN_PACE),
            RestRoutines.PLANK,
            RestRoutines.GLUTE_BRIDGE,
        ),
    ),
    B(
        "Routine B",
        listOf(
            RestRoutines.PUSH_UPS,
            RoutineExercise("Bird dog", "On all fours: reach the opposite arm and leg, hold, come back, change.", Figures.BIRD_DOG, cadence = RestRoutines.sides("Reach")),
            RoutineExercise("Dead bug", "On your back: lower the opposite arm and leg, lower back on the floor.", Figures.DEAD_BUG, cadence = RestRoutines.sides("Lower")),
            RestRoutines.GLUTE_BRIDGE,
        ),
    );

    val exercises: List<RoutineExercise> get() = strength + RestRoutines.STRETCHES
}

enum class RoutinePhase { READY, WORK, REST }

/**
 * A piece of the routine. [exercise]: the one being done or, in READY and REST, the next one.
 * [round]: 1 or 2 in the strength part, 0 = stretching. [durationMs] null: waits for Done (push-ups).
 */
data class RoutineStep(val phase: RoutinePhase, val exercise: RoutineExercise, val round: Int, val durationMs: Long?)

/** The routine in progress. [pushUps]: reps done per round, [plank]: seconds held; a skipped round is missing. */
data class RoutineState(
    val routine: RestRoutine,
    /** Push-ups per round; empty = a day without push-ups. */
    val target: List<Int>,
    /** Seconds of plank per round. */
    val plankSec: Int = Planks.START_SEC,
    val steps: List<RoutineStep> = RestRoutines.steps(routine, pushUps = target.isNotEmpty(), plankSec = plankSec),
    val index: Int = 0,
    val pushUps: Map<Int, Int> = emptyMap(),
    val plank: Map<Int, Int> = emptyMap(),
) {
    val step: RoutineStep? get() = steps.getOrNull(index)
    val finished: Boolean get() = index >= steps.size
    val isPushUps: Boolean get() = step?.let { it.phase == RoutinePhase.WORK && it.durationMs == null } == true
    val isPlank: Boolean get() = step?.let { it.phase == RoutinePhase.WORK && it.exercise == RestRoutines.PLANK } == true

    /** The round of push-ups just done, whose count can be corrected during this rest. */
    val justCounted: Int? get() = steps.getOrNull(index - 1)
        ?.takeIf { step?.phase == RoutinePhase.REST && it.durationMs == null }?.round?.takeIf { it in pushUps }

    /** The same for the plank. */
    val justHeld: Int? get() = steps.getOrNull(index - 1)
        ?.takeIf { step?.phase == RoutinePhase.REST && it.exercise == RestRoutines.PLANK }?.round?.takeIf { it in plank }

    /** Stopped early: from the end of the first round it can still be counted as done. */
    val canCount: Boolean get() = index > steps.indexOfLast { it.phase == RoutinePhase.WORK && it.round == 1 }

    /** The reps to store, or empty unless both rounds were counted. */
    val pushUpLog: List<Int> get() = log(pushUps)
    val plankLog: List<Int> get() = log(plank)

    private fun log(rounds: Map<Int, Int>) = if (rounds.size == RestRoutines.ROUNDS) rounds.toSortedMap().values.toList() else emptyList()
}

object RestRoutines {
    const val READY_SEC = 10
    const val WORK_SEC = 30
    const val REST_SEC = 15
    /** One stretch: 30 seconds per side, or a minute if it works both sides at once. */
    const val STRETCH_SEC = 60
    const val STRETCH_REST_SEC = 5
    const val ROUNDS = 2
    /** What a round of push-ups counts for in the estimate. */
    const val PUSH_UPS_SEC = 20

    /** Every loop fits a whole number of times in [WORK_SEC] after the lead-in. */
    val SUPERMAN_PACE = Cadence(4000, listOf(CadenceBeat(0, "Lift", true), CadenceBeat(2400, "Lower", false)))
    private val BRIDGE_PACE = Cadence(4000, listOf(CadenceBeat(0, "Up", true), CadenceBeat(2000, "Down", false)))

    /** One arm and the opposite leg, then the other two: a rep each. */
    fun sides(cue: String) = Cadence(
        7000,
        listOf(CadenceBeat(0, cue, true), CadenceBeat(2500, "Back", false), CadenceBeat(3500, cue, true), CadenceBeat(6000, "Back", false)),
    )

    val PUSH_UPS = RoutineExercise("Push-ups", "Body in one line, chest toward the floor. Stop before your form breaks.", Figures.PUSH_UP)
    val PLANK = RoutineExercise("Plank", "On your forearms, body in one line. Stop when the hips sag.", Figures.PLANK)
    val GLUTE_BRIDGE = RoutineExercise("Glute bridge", "On your back, feet flat: lift the hips, squeeze, lower slowly.", Figures.GLUTE_BRIDGE, cadence = BRIDGE_PACE)

    val STRETCHES = listOf(
        RoutineExercise("Quad stretch", "Standing, a hand on the wall: hold one foot behind you, knees close.", Figures.QUAD_STRETCH, switchSides = true),
        RoutineExercise("Hip flexor stretch", "Short lunge, a hand on the wall, back leg straight, heel up. Squeeze that glute and ease the hips forward.", Figures.HIP_FLEXOR, switchSides = true),
        RoutineExercise("Butterfly stretch", "Sitting, soles together, back tall: let the knees sink. Don't push or bounce.", Figures.BUTTERFLY),
        RoutineExercise("Calf stretch", "Hands on the wall, back leg straight, heel on the floor.", Figures.CALF_STRETCH, switchSides = true),
        RoutineExercise("Hamstring stretch", "One leg straight in front, heel down: lean from the hips, back straight.", Figures.HAMSTRING, switchSides = true),
    )

    /** A and B take turns, by how many routines were done before. */
    fun next(doneBefore: Int): RestRoutine = RestRoutine.entries[doneBefore.mod(RestRoutine.entries.size)]

    /** Get ready, two rounds of strength, then the stretching once; a rest in between, none after the last. */
    fun steps(routine: RestRoutine, pushUps: Boolean = true, plankSec: Int = Planks.START_SEC): List<RoutineStep> {
        val order = (1..ROUNDS).flatMap { r -> routine.strength.filter { pushUps || it != PUSH_UPS }.map { it to r } } + STRETCHES.map { it to 0 }
        return order.flatMapIndexed { i, (ex, round) ->
            val before = when {
                i == 0 -> RoutineStep(RoutinePhase.READY, ex, round, READY_SEC * 1000L)
                order[i - 1].second == 0 -> RoutineStep(RoutinePhase.REST, ex, round, STRETCH_REST_SEC * 1000L)
                else -> RoutineStep(RoutinePhase.REST, ex, round, REST_SEC * 1000L)
            }
            val work = when {
                ex == PUSH_UPS -> null
                ex == PLANK -> plankSec * 1000L
                round == 0 -> STRETCH_SEC * 1000L
                else -> WORK_SEC * 1000L
            }
            listOf(before, RoutineStep(RoutinePhase.WORK, ex, round, work))
        }
    }

    fun minutes(routine: RestRoutine, pushUps: Boolean = true, plankSec: Int = Planks.START_SEC): Int =
        ((steps(routine, pushUps, plankSec).sumOf { it.durationMs ?: (PUSH_UPS_SEC * 1000L) } + 30_000) / 60_000).toInt()

    /**
     * Next step. Done on push-ups counts the target reps, to correct during the rest; [skip] counts nothing.
     * A plank counts its whole time, or [heldSec] if it was stopped before.
     */
    fun advance(state: RoutineState, skip: Boolean = false, heldSec: Int? = null): RoutineState {
        val step = state.step ?: return state
        val counted = if (state.isPushUps && !skip) state.pushUps + (step.round to state.target[step.round - 1]) else state.pushUps
        val held = if (state.isPlank && !skip) state.plank + (step.round to (heldSec ?: state.plankSec).coerceIn(0, state.plankSec)) else state.plank
        return state.copy(index = state.index + 1, pushUps = counted, plank = held)
    }

    /** Corrects the reps of a round already counted. */
    fun correct(state: RoutineState, round: Int, reps: Int): RoutineState =
        if (round !in state.pushUps) state else state.copy(pushUps = state.pushUps + (round to reps.coerceIn(0, 99)))

    /** Corrects the seconds of a plank already counted. */
    fun correctPlank(state: RoutineState, round: Int, sec: Int): RoutineState =
        if (round !in state.plank) state else state.copy(plank = state.plank + (round to sec.coerceIn(0, state.plankSec)))

    /** Past the middle of a stretch done one side at a time. */
    fun onSecondSide(step: RoutineStep, elapsedMs: Long): Boolean =
        step.phase == RoutinePhase.WORK && step.exercise.switchSides && step.durationMs != null && elapsedMs >= step.durationMs / 2
}

/** How the app offers the routine on a day (§3.15). */
enum class RoutineOffer {
    /** Not offered. */
    NONE,
    /** Proposed: on Today, after the session, in the reminder. */
    SUGGESTED,
    /** Done yesterday: today is for recovery, but it can be started by hand from Today. */
    RECOVERY,
    DONE,
}

/** When to offer the routine, from the two switches in Settings: at most every other day. */
data class RoutineRules(val restDays: Boolean = true, val afterWorkouts: Boolean = true) {
    /** [restDay]: a rest day of the plan. [workoutDone]: a complete session that day, boss fight excluded. */
    fun offer(restDay: Boolean, workoutDone: Boolean, doneToday: Boolean, doneYesterday: Boolean): RoutineOffer = when {
        doneToday -> RoutineOffer.DONE
        !(restDay && restDays || workoutDone && afterWorkouts) -> RoutineOffer.NONE
        doneYesterday -> RoutineOffer.RECOVERY
        else -> RoutineOffer.SUGGESTED
    }
}

/** The plank grows by 5 seconds at a time (§3.15). */
object Planks {
    const val START_SEC = 30
    const val STEP_SEC = 5
    const val MIN_SEC = 15
    /** Longer holds train patience more than the core. */
    const val MAX_SEC = 60

    /**
     * Today's seconds per round, from the [history] of the routines done, oldest first. Both rounds
     * held: 5 seconds more. Not held: the same again; twice in a row: 5 less. Entries without both rounds don't count.
     */
    fun target(history: List<List<Int>>): Int {
        var sec = START_SEC
        var misses = 0
        for (held in history.filter { it.size == RestRoutines.ROUNDS }) {
            when {
                held.all { it >= sec } -> { sec += STEP_SEC; misses = 0 }
                ++misses == 2 -> { sec -= STEP_SEC; misses = 0 }
            }
            sec = sec.coerceIn(MIN_SEC, MAX_SEC)
        }
        return sec
    }
}

/** Push-ups grow by one rep at a time (§3.15). */
object PushUps {
    /** 3 + 3 to start. */
    const val START_TOTAL = 6
    const val MIN_TOTAL = 2
    const val MAX_TOTAL = 40

    fun split(total: Int): List<Int> = listOf((total + 1) / 2, total / 2)

    /**
     * Today's reps for the two rounds, from the [history] of the routines done, oldest first.
     * Both rounds reached: one rep more in all (two if both were beaten). Missed: the same again;
     * missed twice in a row: one less. Entries without both rounds don't count.
     */
    fun target(history: List<List<Int>>): List<Int> {
        var total = START_TOTAL
        var misses = 0
        for (done in history.filter { it.size == RestRoutines.ROUNDS }) {
            val target = split(total)
            when {
                done.zip(target).all { (d, t) -> d > t } -> { total += 2; misses = 0 }
                done.zip(target).all { (d, t) -> d >= t } -> { total += 1; misses = 0 }
                ++misses == 2 -> { total -= 1; misses = 0 }
            }
            total = total.coerceIn(MIN_TOTAL, MAX_TOTAL)
        }
        return split(total)
    }

    fun encode(reps: List<Int>): String = reps.joinToString(",")
    fun decode(s: String): List<Int> = s.split(',').mapNotNull { it.trim().toIntOrNull() }
}
