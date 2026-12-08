package com.doublebasshero.engine

import kotlinx.serialization.Serializable

@Serializable
data class PlannedExercise(
    val exercise: Exercise,
    val sets: Int,
    val startBpm: Int,
    val weak: Boolean = false,
    /**
     * Fewer sets than normal (weakness balancing took some away): the start moves up
     * so the last set still lands where the normal ramp would arrive.
     */
    val raisedStart: Boolean = false,
    /** Its own cap (a stepped-back exercise, §3.11c); 0 = the level's cap (older snapshots). */
    val cap: Int = 0,
    /** A comeback test replaces its sets today: 4:00 at this BPM. */
    val comebackBpm: Int? = null,
)

@Serializable
data class SessionPlan(
    val level: Int,
    val dayType: DayType,
    /** The week slot this session fills (before any Speed/Hybrid → Endurance conversion). */
    val slot: DayType,
    val deload: Boolean,
    val warmupBpm: Int,
    val withWarmup: Boolean,
    val exercises: List<PlannedExercise>,
    /** Only for BENCHMARK sessions. */
    val benchmarkBpm: Int? = null,
    /** Floor exercises only (no-pedals mode). */
    val noPedals: Boolean = false,
    /** Drives the warm-up tempo ramp (0 in snapshots from older versions). */
    val trueBpm: Int = 0,
    /** Gets an extra Solo Leg pass in the warm-up. */
    val weakFoot: Foot? = null,
    /** Which Solo Leg the warm-up plays today (1 or 2; 0 = both, older sessions). */
    val soloLeg: Int = 0,
) {
    val warmup: List<WarmupExercise> get() = Warmup.exercises(soloLeg)

    /** Warm-up tempo for exercise [index]; older snapshots fall back to their single tempo. */
    fun warmupBpm(index: Int): Int = if (trueBpm > 0) Warmup.bpm(trueBpm, index) else warmupBpm

    val cap: Int get() = Levels.byNumber(level).cap

    /** [ex]'s own cap: lower when it is stepped back. */
    fun capOf(ex: Exercise): Int = exercises.firstOrNull { it.exercise == ex }?.cap?.takeIf { it > 0 } ?: cap
    val setDurationSec: Int get() = Levels.byNumber(level).setDurationSec
    val isBenchmark: Boolean get() = dayType == DayType.BENCHMARK
}

object SessionBuilder {
    /**
     * A normal session: warm-up, then the level's exercises in order (Pedal Normal
     * last) played with the day type's pattern. Deload: half the sets, no ramp (the calendar makes it floor-only).
     */
    fun build(
        level: Level,
        dayType: DayType,
        slot: DayType,
        trueBpm: Int,
        startBpms: Map<StartKey, Int>,
        recentRatings: Map<Exercise, List<FormRating>>,
        prioritizeWeak: Boolean,
        deload: Boolean,
        noPedals: Boolean = false,
        weakFoot: Foot? = null,
        soloLeg: Int = 1,
        atCap: Set<Exercise> = emptySet(),
        stepBacks: Map<Exercise, StepBack> = emptyMap(),
        comebacks: Set<Exercise> = emptySet(),
    ): SessionPlan {
        require(dayType in DayType.PROGRESSING)
        val base = if (noPedals) NoPedals.baseSets(level) else level.exercises.associateWith { level.setsPerExercise }
        fun capOf(ex: Exercise) = StepBacks.cap(level, ex, stepBacks)
        fun startOf(ex: Exercise) = StartBpms.get(startBpms, level, trueBpm, ex, dayType, capOf(ex))
        // At the cap on this day type (by its latest result, or already starting there): no extra sets.
        // A comeback test replaces the exercise's sets today, so it isn't the weak spot either.
        val capped = atCap + comebacks + base.keys.filter { startOf(it) >= capOf(it) }
        val (sets, weak) = if (prioritizeWeak) WeaknessBalancer.balance(base, recentRatings, capped) else base to null
        return SessionPlan(
            level = level.number,
            dayType = dayType,
            slot = slot,
            deload = deload,
            warmupBpm = Warmup.bpm(trueBpm, 0),
            withWarmup = true,
            noPedals = noPedals,
            trueBpm = trueBpm,
            weakFoot = weakFoot,
            soloLeg = soloLeg,
            exercises = base.keys.map { ex ->
                val n = sets.getValue(ex)
                val start = startOf(ex)
                // A strong exercise that gave sets away must still be challenging: start higher so the
                // last set lands where the normal ramp would arrive, and the result is recorded at that speed.
                val missing = if (deload) 0 else (base.getValue(ex) - n).coerceAtLeast(0)
                PlannedExercise(
                    exercise = ex,
                    sets = if (deload) (n + 1) / 2 else n,
                    startBpm = (start + Ramp.of(dayType).clean * missing).coerceAtMost(capOf(ex)),
                    weak = ex == weak,
                    raisedStart = missing > 0,
                    cap = capOf(ex),
                    comebackBpm = if (ex in comebacks) StepBacks.comebackBpm(level, ex, stepBacks) else null,
                )
            },
        )
    }

    /**
     * Placement: 4:00 at [bpm] on Pedal Normal. Otherwise the boss fight (§3.11): warm-up, then
     * every exercise of the level for 4:00 at [bpm], all clean to level up.
     */
    fun benchmark(
        level: Level,
        bpm: Int,
        trueBpm: Int,
        placement: Boolean,
        slot: DayType = DayType.SPEED,
        weakFoot: Foot? = null,
        soloLeg: Int = 1,
    ) = SessionPlan(
        level = level.number,
        dayType = DayType.BENCHMARK,
        slot = slot,
        deload = false,
        warmupBpm = Warmup.bpm(trueBpm, 0),
        withWarmup = !placement,
        exercises = if (placement) emptyList() else level.exercises.map { PlannedExercise(it, sets = 1, startBpm = bpm) },
        benchmarkBpm = bpm,
        trueBpm = trueBpm,
        weakFoot = weakFoot,
        soloLeg = soloLeg,
    )

    /** Estimated length with the rest hints, in seconds. */
    fun estimatedDurationSec(plan: SessionPlan): Int = SessionRunner.steps(plan).sumOf { SessionRunner.hintSeconds(plan, it) }

    /** Highest BPM the default ramp (the day type's Clean step) reaches for an exercise. */
    fun projectedTop(plan: SessionPlan, ex: PlannedExercise): Int =
        if (plan.deload) ex.startBpm else (ex.startBpm + Ramp.of(plan.dayType).clean * (ex.sets - 1)).coerceAtMost(plan.capOf(ex.exercise))
}

@Serializable
enum class RestKind { SHORT, LONG, SWITCH_EXERCISE, FINAL }

@Serializable
sealed class Step {
    @Serializable
    data class Warmup(val index: Int, val rewarm: Boolean = false) : Step()

    @Serializable
    data class Work(val exercise: Exercise, val set: Int, val of: Int, val exerciseIndex: Int, val exerciseCount: Int) : Step()

    /**
     * Rest after a set: rate it; between sets of one exercise, also choose the next BPM.
     * [test]: after a 4:00 test, answer "clean for all 4 minutes?" instead of rating.
     */
    @Serializable
    data class Rest(val kind: RestKind, val ratedExercise: Exercise, val nextSetOf: Exercise?, val test: Boolean = false) : Step()

    /** 4:00 of non-stop 16ths. [exercise] is null for the placement test (Pedal Normal). */
    @Serializable
    data class BenchmarkTest(val bpm: Int, val exercise: Exercise? = null, val index: Int = 1, val count: Int = 1) : Step()

    /** A stepped-back exercise's 4:00 test, in place of its sets (§3.11c). */
    @Serializable
    data class ComebackTest(val exercise: Exercise, val bpm: Int, val exerciseIndex: Int, val exerciseCount: Int) : Step()
}

/** Everything needed to resume a session after the app was killed: saved after every step. */
@Serializable
data class RunnerState(
    val plan: SessionPlan,
    val steps: List<Step>,
    val index: Int,
    val bpm: Map<Exercise, Int>,
    val nextBpm: Map<Exercise, Int>,
    val sets: Map<Exercise, List<SetResult>>,
    /** Answers to the 4:00 tests (boss fight, comeback): clean for all 4 minutes? */
    val tests: Map<Exercise, Boolean> = emptyMap(),
) {
    val step: Step? get() = steps.getOrNull(index)
    val finished: Boolean get() = index >= steps.size
    val setsDone: Int get() = sets.values.sumOf { it.size }
    val setsTotal: Int get() = steps.count { it is Step.Work }
}

object SessionRunner {
    fun steps(plan: SessionPlan): List<Step> {
        val out = mutableListOf<Step>()
        if (plan.withWarmup) plan.warmup.indices.forEach { out += Step.Warmup(it) }
        val n = plan.exercises.size
        fun testRest(i: Int, ex: Exercise) = Step.Rest(if (i < n - 1) RestKind.SWITCH_EXERCISE else RestKind.FINAL, ex, null, test = true)
        if (plan.isBenchmark) {
            if (n == 0) out += Step.BenchmarkTest(plan.benchmarkBpm!!)
            plan.exercises.forEachIndexed { i, ex ->
                out += Step.BenchmarkTest(plan.benchmarkBpm!!, ex.exercise, i + 1, n)
                out += testRest(i, ex.exercise)
            }
            return out
        }
        plan.exercises.forEachIndexed { i, ex ->
            if (ex.comebackBpm != null) {
                out += Step.ComebackTest(ex.exercise, ex.comebackBpm, i + 1, n)
                out += testRest(i, ex.exercise)
                return@forEachIndexed
            }
            for (s in 1..ex.sets) {
                out += Step.Work(ex.exercise, s, ex.sets, i + 1, n)
                out += when {
                    s < ex.sets -> Step.Rest(
                        if (plan.dayType == DayType.SPEED) RestKind.LONG else RestKind.SHORT,
                        ex.exercise,
                        if (plan.deload) null else ex.exercise,
                    )
                    i < n - 1 -> Step.Rest(RestKind.SWITCH_EXERCISE, ex.exercise, null)
                    else -> Step.Rest(RestKind.FINAL, ex.exercise, null)
                }
            }
        }
        return out
    }

    fun start(plan: SessionPlan): RunnerState = RunnerState(
        plan = plan,
        steps = steps(plan),
        index = 0,
        bpm = plan.exercises.associate { it.exercise to it.startBpm },
        nextBpm = emptyMap(),
        sets = emptyMap(),
    )

    /** Exact length of a timed step in ms (warm-up: whole passes of the pattern). */
    fun stepMillis(plan: SessionPlan, step: Step): Long = when (step) {
        is Step.Warmup -> Warmup.millis(plan.warmup[step.index], plan.warmupBpm(step.index), plan.weakFoot)
        else -> hintSeconds(plan, step) * 1000L
    }

    /** Seconds a timed step lasts, or the rest hint for a rest step. */
    fun hintSeconds(plan: SessionPlan, step: Step): Int = when (step) {
        is Step.Warmup -> ((stepMillis(plan, step) + 999) / 1000).toInt()
        is Step.Work -> plan.setDurationSec
        is Step.BenchmarkTest, is Step.ComebackTest -> Benchmark.DURATION_SEC
        is Step.Rest -> when (step.kind) {
            RestKind.SHORT -> Rests.SHORT_SEC
            RestKind.LONG, RestKind.SWITCH_EXERCISE -> Rests.LONG_SEC
            RestKind.FINAL -> 0
        }
    }

    /** Rest steps wait for the user; everything else runs on the clock. */
    fun isTimed(step: Step): Boolean = step !is Step.Rest

    /** BPM the metronome plays during [step]. */
    fun bpm(state: RunnerState, step: Step? = state.step): Int = when (step) {
        is Step.Warmup -> state.plan.warmupBpm(step.index)
        is Step.Work -> state.bpm.getValue(step.exercise)
        is Step.BenchmarkTest -> step.bpm
        is Step.ComebackTest -> step.bpm
        else -> 0
    }

    fun pattern(state: RunnerState, step: Step? = state.step): List<BarKind> = when (step) {
        is Step.Warmup -> state.plan.warmup[step.index].bars.map { BarKind.EIGHTHS }
        is Step.Work -> Patterns.forDay(state.plan.dayType)
        is Step.BenchmarkTest, is Step.ComebackTest -> Patterns.forDay(DayType.BENCHMARK)
        else -> emptyList()
    }

    /** Moves past the current step: logs a finished set, applies the chosen ramp. */
    fun advance(state: RunnerState): RunnerState {
        val step = state.step ?: return state
        var sets = state.sets
        var bpm = state.bpm
        var next = state.nextBpm
        when (step) {
            is Step.Work -> {
                sets = sets + (step.exercise to (sets[step.exercise].orEmpty() + SetResult(bpm.getValue(step.exercise))))
            }
            is Step.Rest -> step.nextSetOf?.let { ex ->
                val chosen = next[ex] ?: defaultNext(state, ex, null)
                val log = sets.getValue(ex)
                sets = sets + (ex to log.dropLast(1) + log.last().copy(rampDelta = chosen - bpm.getValue(ex)))
                bpm = bpm + (ex to chosen)
                next = next - ex
            }
            else -> Unit
        }
        // Boss fight: all or nothing, so it ends at the first exercise not answered clean.
        val lost = step is Step.Rest && step.test && state.plan.isBenchmark && state.tests[step.ratedExercise] != true
        return state.copy(index = if (lost) state.steps.size else state.index + 1, sets = sets, bpm = bpm, nextBpm = next)
    }

    /** "Clean for all 4 minutes?" on the rest after a 4:00 test. */
    fun answerTest(state: RunnerState, passed: Boolean): RunnerState {
        val step = state.step as? Step.Rest ?: return state
        if (!step.test) return state
        return state.copy(tests = state.tests + (step.ratedExercise to passed))
    }

    /**
     * Comeback tests already played (the 4:00 is over), with their answer; unanswered → not passed.
     * A test stopped midway, or not reached yet, doesn't count.
     */
    fun comebackResults(state: RunnerState): Map<Exercise, Boolean> =
        state.steps.take(state.index).filterIsInstance<Step.ComebackTest>().associate { it.exercise to (state.tests[it.exercise] == true) }

    /** Every exercise of the boss fight answered clean. */
    fun bossWon(state: RunnerState): Boolean =
        state.plan.isBenchmark && state.plan.exercises.isNotEmpty() && state.plan.exercises.all { state.tests[it.exercise] == true }

    /** Rates the set just played; on a between-sets rest the rating sets the next BPM. */
    fun rate(state: RunnerState, rating: FormRating): RunnerState {
        val step = state.step as? Step.Rest ?: return state
        val ex = step.ratedExercise
        val log = state.sets[ex] ?: return state
        val sets = state.sets + (ex to log.dropLast(1) + log.last().copy(rating = rating))
        val next = step.nextSetOf?.let { state.nextBpm + (it to defaultNext(state, it, rating)) } ?: state.nextBpm
        return state.copy(sets = sets, nextBpm = next)
    }

    /**
     * Steps by day type (Endurance / Hybrid / Speed): Clean (or not rated) → +2 / +3 / +4;
     * Clean after a Clean set of the same exercise → +4 / +6 / +8; Shaky → +0;
     * Broken → +0 / −3 / −4. Capped. The user doesn't choose.
     */
    fun defaultNext(state: RunnerState, ex: Exercise, rating: FormRating?): Int {
        val steps = Ramp.of(state.plan.dayType)
        val previous = state.sets[ex].orEmpty().dropLast(1).lastOrNull()?.rating
        val step = when {
            rating == FormRating.CLEAN && previous == FormRating.CLEAN -> steps.strong
            rating == null || rating == FormRating.CLEAN -> steps.clean
            rating == FormRating.BROKEN -> steps.broken
            else -> 0
        }
        return (state.bpm.getValue(ex) + step).coerceIn(30, state.plan.capOf(ex))
    }

    fun nextBpm(state: RunnerState): Int? {
        val ex = (state.step as? Step.Rest)?.nextSetOf ?: return null
        return state.nextBpm[ex] ?: defaultNext(state, ex, null)
    }

    /** Rating of the set the current rest step is about. */
    fun pendingRating(state: RunnerState): FormRating? {
        val step = state.step as? Step.Rest ?: return null
        return state.sets[step.ratedExercise]?.lastOrNull()?.rating
    }

    /**
     * Resumes after an interruption: the interrupted set was never logged, so the
     * runner restarts the current step. With [rewarm] the warm-up is played again
     * right before the next set (after a rest that was in progress). If the
     * interruption hit the warm-up itself, the warm-up simply starts over.
     */
    fun resume(state: RunnerState, rewarm: Boolean): RunnerState {
        if (state.step is Step.Warmup) {
            val first = state.steps.indexOfFirst { it is Step.Warmup }
            return state.copy(index = first)
        }
        if (!rewarm) return state
        val at = (state.index until state.steps.size).firstOrNull { state.steps[it] !is Step.Rest } ?: return state
        val warm = state.plan.warmup.indices.map { Step.Warmup(it, rewarm = true) }
        return state.copy(steps = state.steps.take(at) + warm + state.steps.drop(at))
    }

    fun toResult(state: RunnerState, date: java.time.LocalDate, partial: Boolean): SessionResult = SessionResult(
        date = date,
        dayType = state.plan.dayType,
        level = state.plan.level,
        deload = state.plan.deload,
        partial = partial,
        exercises = state.plan.exercises.mapNotNull { pe -> state.sets[pe.exercise]?.let { ExerciseResult(pe.exercise, it) } },
    )
}
