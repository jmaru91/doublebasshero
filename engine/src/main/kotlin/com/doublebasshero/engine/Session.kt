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
    /** At the cap: how much harder it is played today (§3.9b); 0 = the day type's normal pattern. */
    val capStage: Int = 0,
)

@Serializable
data class SessionPlan(
    val level: Int,
    val dayType: DayType,
    /** The week slot this session fills: differs from [dayType] for the benchmark (and for Speed/Hybrid days older versions turned into Endurance). */
    val slot: DayType,
    val deload: Boolean,
    /** The warm-up's base tempo: the True BPM (for snapshots from versions without [trueBpm]). */
    val warmupBpm: Int,
    val withWarmup: Boolean,
    val exercises: List<PlannedExercise>,
    /** Only for BENCHMARK sessions. */
    val benchmarkBpm: Int? = null,
    /** Floor exercises only (no-pedals mode). */
    val noPedals: Boolean = false,
    /** Sets the warm-up tempo (0 in snapshots from older versions). */
    val trueBpm: Int = 0,
    /** No-pedals mode, one foot at a time (§3.13c): every set but each exercise's last is split between the feet. */
    val oneFoot: Boolean = false,
    /** Which opener the warm-up plays (§3.6); 0 = squats, as in snapshots from older versions. */
    val warmupRotation: Int = 0,
) {
    /** Every set at the start BPM: deload weeks and one-foot sessions. */
    val noRamp: Boolean get() = deload || oneFoot

    /** Deload weeks and no-pedals mode warm up on the floor (§3.6). */
    val floorWarmup: Boolean get() = deload || noPedals

    val warmup: List<WarmupExercise> get() = Warmup.exercises(floorWarmup, warmupRotation)

    /** Warm-up tempo for exercise [index]; older snapshots fall back to their saved tempo. */
    fun warmupBpm(index: Int): Int = Warmup.bpm(warmup[index], if (trueBpm > 0) trueBpm else warmupBpm)

    /** Whole bars warm-up exercise [index] plays. */
    fun warmupBars(index: Int): Int = Warmup.bars(warmup[index], warmupBpm(index))

    val cap: Int get() = Levels.byNumber(level).cap

    /** [ex]'s own cap: lower when it is stepped back. */
    fun capOf(ex: Exercise): Int = exercises.firstOrNull { it.exercise == ex }?.cap?.takeIf { it > 0 } ?: cap
    val setDurationSec: Int get() = Levels.byNumber(level).setDurationSec

    /** [ex]'s cap stage today (§3.9b). */
    fun capStageOf(ex: Exercise): Int = exercises.firstOrNull { it.exercise == ex }?.capStage ?: 0

    /** Length of [ex]'s sets: longer at an Endurance cap stage. */
    fun setDurationSec(ex: Exercise): Int = CapStages.setDurationSec(Levels.byNumber(level), dayType, capStageOf(ex))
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
        atCap: Set<Exercise> = emptySet(),
        stepBacks: Map<Exercise, StepBack> = emptyMap(),
        comebacks: Set<Exercise> = emptySet(),
        capStages: Map<StartKey, Int> = emptyMap(),
        oneFoot: Boolean = false,
        warmupRotation: Int = 0,
    ): SessionPlan {
        require(dayType in DayType.PROGRESSING)
        require(!oneFoot || noPedals) { "one foot at a time is part of no-pedals mode" }
        val base = if (noPedals) NoPedals.baseSets(level) else level.exercises.associateWith { level.setsPerExercise }
        fun capOf(ex: Exercise) = StepBacks.cap(level, ex, stepBacks)
        fun startOf(ex: Exercise) = StartBpms.get(startBpms, level, trueBpm, ex, dayType, capOf(ex))
        // At the cap on this day type (by its latest result, or already starting there): no extra sets.
        // A comeback test replaces the exercise's sets today, so it isn't the weak spot either.
        val capped = atCap + comebacks + base.keys.filter { startOf(it) >= capOf(it) }
        val (sets, weak) = if (prioritizeWeak && !oneFoot) WeaknessBalancer.balance(base, recentRatings, capped) else base to null
        return SessionPlan(
            level = level.number,
            dayType = dayType,
            slot = slot,
            deload = deload,
            warmupBpm = trueBpm,
            withWarmup = true,
            noPedals = noPedals,
            trueBpm = trueBpm,
            oneFoot = oneFoot,
            warmupRotation = warmupRotation,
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
                    // The stage exists only at the cap, and never in deload weeks (§3.9b).
                    capStage = if (deload || start < capOf(ex)) 0
                    else (capStages[StartKey(ex, dayType)] ?: 0).coerceIn(0, CapStages.max(level, dayType)),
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
    ) = SessionPlan(
        level = level.number,
        dayType = DayType.BENCHMARK,
        slot = slot,
        deload = false,
        warmupBpm = trueBpm,
        withWarmup = !placement,
        exercises = if (placement) emptyList() else level.exercises.map { PlannedExercise(it, sets = 1, startBpm = bpm) },
        benchmarkBpm = bpm,
        trueBpm = trueBpm,
    )

    /** Estimated length with the rest hints, in seconds. */
    fun estimatedDurationSec(plan: SessionPlan): Int = SessionRunner.steps(plan).sumOf { SessionRunner.hintSeconds(plan, it) }

    /** Highest BPM the default ramp (the day type's Clean step) reaches for an exercise. */
    fun projectedTop(plan: SessionPlan, ex: PlannedExercise): Int =
        if (plan.noRamp) ex.startBpm else (ex.startBpm + Ramp.of(plan.dayType).clean * (ex.sets - 1)).coerceAtMost(plan.capOf(ex.exercise))
}

/** [LONG] is no longer built (rests between sets are always short); kept so saved interrupted sessions still load. */
@Serializable
enum class RestKind { SHORT, LONG, SWITCH_EXERCISE, FINAL }

@Serializable
sealed class Step {
    @Serializable
    data class Warmup(val index: Int, val rewarm: Boolean = false) : Step()

    /** After the bodyweight exercises: sit at the kit (or down, on the floor warm-up), then Ready. */
    @Serializable
    data class SitDown(val rewarm: Boolean = false) : Step()

    /** A short rest after the warm-up, before the first set: counts down and goes on by itself. */
    @Serializable
    data class WarmupRest(val rewarm: Boolean = false) : Step()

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
        if (plan.withWarmup) out += warmupSteps(plan, rewarm = false)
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
                    s < ex.sets -> Step.Rest(RestKind.SHORT, ex.exercise, if (plan.noRamp) null else ex.exercise)
                    i < n - 1 -> Step.Rest(RestKind.SWITCH_EXERCISE, ex.exercise, null)
                    else -> Step.Rest(RestKind.FINAL, ex.exercise, null)
                }
            }
        }
        return out
    }

    /** The warm-up as steps: each exercise, the sit-down pause right after the bodyweight part, and a short rest at the end. */
    fun warmupSteps(plan: SessionPlan, rewarm: Boolean): List<Step> = plan.warmup.flatMapIndexed { i, ex ->
        val lastBodyweight = ex.kind == WarmupKind.BODYWEIGHT && plan.warmup.getOrNull(i + 1)?.kind != WarmupKind.BODYWEIGHT
        listOf(Step.Warmup(i, rewarm)) + if (lastBodyweight) listOf(Step.SitDown(rewarm)) else emptyList()
    } + Step.WarmupRest(rewarm)

    fun isWarmup(step: Step): Boolean = step is Step.Warmup || step is Step.SitDown || step is Step.WarmupRest

    fun start(plan: SessionPlan): RunnerState = RunnerState(
        plan = plan,
        steps = steps(plan),
        index = 0,
        bpm = plan.exercises.associate { it.exercise to it.startBpm },
        nextBpm = emptyMap(),
        sets = emptyMap(),
    )

    /** Exact length of a timed step in ms (warm-up: whole bars). */
    fun stepMillis(plan: SessionPlan, step: Step): Long = when (step) {
        is Step.Warmup -> Warmup.millis(plan.warmup[step.index], plan.warmupBpm(step.index))
        else -> hintSeconds(plan, step) * 1000L
    }

    /** Seconds a timed step lasts, or the rest hint for a rest step. */
    fun hintSeconds(plan: SessionPlan, step: Step): Int = when (step) {
        is Step.Warmup -> ((stepMillis(plan, step) + 999) / 1000).toInt()
        is Step.SitDown, is Step.WarmupRest -> Rests.SHORT_SEC
        is Step.Work -> plan.setDurationSec(step.exercise)
        is Step.BenchmarkTest, is Step.ComebackTest -> Benchmark.DURATION_SEC
        is Step.Rest -> when (step.kind) {
            RestKind.SHORT -> Rests.SHORT_SEC
            RestKind.LONG, RestKind.SWITCH_EXERCISE -> Rests.LONG_SEC
            RestKind.FINAL -> 0
        }
    }

    /** Rests and the sit-down wait for the user; everything else runs on the clock. */
    fun isTimed(step: Step): Boolean = step !is Step.Rest && step !is Step.SitDown && step !is Step.WarmupRest

    /** BPM the metronome plays during [step]. */
    fun bpm(state: RunnerState, step: Step? = state.step): Int = when (step) {
        is Step.Warmup -> state.plan.warmupBpm(step.index)
        is Step.Work -> state.bpm.getValue(step.exercise)
        is Step.BenchmarkTest -> step.bpm
        is Step.ComebackTest -> step.bpm
        else -> 0
    }

    /** What the metronome plays during [step], one entry per quarter beat. */
    fun pattern(state: RunnerState, step: Step? = state.step): List<BarKind> = when (step) {
        // Bodyweight exercises (low accent); Hand–Foot is 16ths (high accent).
        is Step.Warmup -> List(4) { if (state.plan.warmup[step.index].kind == WarmupKind.BODYWEIGHT) BarKind.EIGHTHS else BarKind.SIXTEENTHS }
        is Step.Work -> Patterns.beats(state.plan.dayType, state.plan.capStageOf(step.exercise))
        is Step.BenchmarkTest, is Step.ComebackTest -> Patterns.beats(DayType.BENCHMARK)
        else -> emptyList()
    }

    /** [step] is split between the feet (§3.13c): every set but the exercise's last, which both feet play. */
    fun isOneFoot(plan: SessionPlan, step: Step?): Boolean = plan.oneFoot && step is Step.Work && step.set < step.of

    /**
     * The foot that plays [elapsedMs] into the current one-foot set, or null when both play.
     * Odd sets start with the left foot, even sets with the right. Speed: the feet take turns burst by
     * burst, and the rest bars already show the next one. Otherwise they switch once, at the
     * pattern's start nearest to half the set. After a pause the metronome starts the pattern over:
     * [patternFromMs] is where in the set, [patternFoot] who plays its first burst ([footOnResume]).
     */
    fun foot(state: RunnerState, elapsedMs: Long, patternFromMs: Long = 0, patternFoot: Foot? = null): Foot? {
        val step = state.step as? Step.Work ?: return null
        if (!isOneFoot(state.plan, step)) return null
        val first = if (step.set % 2 == 1) Foot.LEFT else Foot.RIGHT
        // While counting in after a pause the clock is still before the pattern's start.
        val at = maxOf(elapsedMs, patternFromMs)
        val patternMs = patternMillis(state, step)
        val total = stepMillis(state.plan, step)
        if (state.plan.dayType == DayType.SPEED) {
            val cycle = ((at - patternFromMs) / patternMs).toInt()
            val next = nextBurst(state, step, at - patternFromMs)
            // Nothing follows the set's last burst: its rest bars don't name the other foot.
            val turn = if (patternFromMs + next * patternMs >= total) cycle else next
            val start = patternFoot ?: first
            return if (turn % 2 == 0) start else start.other
        }
        val half = total / 2.0
        val switchMs = if (patternFromMs >= half) half else patternFromMs + Math.round((half - patternFromMs) / patternMs) * patternMs
        return if (at < switchMs) first else first.other
    }

    /**
     * Speed, paused at [elapsedMs]: the foot that plays the first burst after the pause. A burst cut
     * short starts over with the same foot; in the rest bars it is the next foot's turn.
     */
    fun footOnResume(state: RunnerState, elapsedMs: Long, patternFromMs: Long = 0, patternFoot: Foot? = null): Foot? {
        val step = state.step as? Step.Work ?: return null
        if (!isOneFoot(state.plan, step) || state.plan.dayType != DayType.SPEED) return null
        val start = patternFoot ?: foot(state, 0) ?: return null
        return if (nextBurst(state, step, (elapsedMs - patternFromMs).coerceAtLeast(0)) % 2 == 0) start else start.other
    }

    private fun patternMillis(state: RunnerState, step: Step.Work): Double = pattern(state, step).size * 60_000.0 / bpm(state, step)

    /** Speed, [playedMs] after the pattern started: the burst being played, or in the rest bars the one after them (from 0). */
    private fun nextBurst(state: RunnerState, step: Step.Work, playedMs: Long): Int {
        val patternMs = patternMillis(state, step)
        val burstMs = pattern(state, step).count { it != BarKind.REST } * 60_000.0 / bpm(state, step)
        val cycle = (playedMs / patternMs).toInt()
        return if (playedMs - cycle * patternMs < burstMs) cycle else cycle + 1
    }

    /**
     * The foot the voice has to name by now: one bar before the half-set switch, so there is time
     * to change; on Speed right after a burst, at the start of the rest bars.
     */
    fun footToAnnounce(state: RunnerState, elapsedMs: Long, patternFromMs: Long = 0, patternFoot: Foot? = null): Foot? {
        if (!isOneFoot(state.plan, state.step)) return null
        val lead = if (state.plan.dayType == DayType.SPEED) 0L else 4 * 60_000L / bpm(state)
        return foot(state, elapsedMs + lead, patternFromMs, patternFoot)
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

    /** The current rest asks to rate the set just played: never after a 4:00 test, nor in deload weeks (§3.12). */
    fun asksRating(state: RunnerState): Boolean {
        val step = state.step as? Step.Rest ?: return false
        return !step.test && !state.plan.deload
    }

    /**
     * The current rest can't be left yet: the set's rating is required when asked (§3.7),
     * and so is the "Clean for all 4 minutes?" answer after a boss-fight or comeback test (§3.11).
     */
    fun waitsForAnswer(state: RunnerState): Boolean {
        val step = state.step as? Step.Rest ?: return false
        if (step.test) return step.ratedExercise !in state.tests
        return asksRating(state) && pendingRating(state) == null
    }

    /**
     * The current rest runs as a countdown and moves on by itself (§3.6): every rest but the
     * last one, and not after a lost boss fight, where the session ends instead.
     */
    fun autoStarts(state: RunnerState): Boolean {
        if (state.step is Step.WarmupRest) return true
        val step = state.step as? Step.Rest ?: return false
        if (step.kind == RestKind.FINAL) return false
        return !(step.test && state.plan.isBenchmark && state.tests[step.ratedExercise] == false)
    }

    /** After [elapsedMs] of rest the next step starts now: the time is up and nothing is left to answer. */
    fun restOver(state: RunnerState, elapsedMs: Long): Boolean {
        val step = state.step?.takeIf { it is Step.Rest || it is Step.WarmupRest } ?: return false
        return autoStarts(state) && !waitsForAnswer(state) && elapsedMs >= hintSeconds(state.plan, step) * 1000L
    }

    /** Rates the set just played; on a between-sets rest the rating sets the next BPM. */
    fun rate(state: RunnerState, rating: FormRating): RunnerState {
        if (!asksRating(state)) return state
        val step = state.step as Step.Rest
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
     * interruption hit a warm-up (or a re-warm-up), that warm-up simply starts over.
     * A snapshot from an older version gets today's warm-up in place of its own.
     */
    fun resume(state: RunnerState, rewarm: Boolean): RunnerState {
        var at = state.index
        while (at > 0 && state.steps.getOrNull(at)?.let(::isWarmup) == true && isWarmup(state.steps[at - 1])) at--
        val done = refreshWarmups(state.plan, state.steps.take(at))
        val s = state.copy(steps = done + refreshWarmups(state.plan, state.steps.drop(at)), index = done.size)
        if (s.step?.let(::isWarmup) == true || !rewarm) return s
        val next = (s.index until s.steps.size).firstOrNull { s.steps[it] !is Step.Rest } ?: return s
        return s.copy(steps = s.steps.take(next) + warmupSteps(s.plan, rewarm = true) + s.steps.drop(next))
    }

    private fun rewarmOf(step: Step): Boolean = when (step) {
        is Step.Warmup -> step.rewarm
        is Step.SitDown -> step.rewarm
        is Step.WarmupRest -> step.rewarm
        else -> false
    }

    /** Every run of warm-up steps becomes the plan's current warm-up. */
    private fun refreshWarmups(plan: SessionPlan, steps: List<Step>): List<Step> = steps.flatMapIndexed { i, step ->
        when {
            !isWarmup(step) -> listOf(step)
            i > 0 && isWarmup(steps[i - 1]) -> emptyList()
            else -> warmupSteps(plan, rewarm = rewarmOf(step))
        }
    }

    fun toResult(state: RunnerState, date: java.time.LocalDate, partial: Boolean): SessionResult = SessionResult(
        date = date,
        dayType = state.plan.dayType,
        level = state.plan.level,
        deload = state.plan.deload,
        partial = partial,
        oneFoot = state.plan.oneFoot,
        exercises = state.plan.exercises.mapNotNull { pe -> state.sets[pe.exercise]?.let { ExerciseResult(pe.exercise, it) } },
    )
}
