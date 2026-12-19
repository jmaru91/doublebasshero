package com.doublebasshero.engine

import kotlinx.serialization.Serializable
import java.time.LocalDate

/** One finished set: its BPM, the user's rating, and the ramp step chosen after it. */
@Serializable
data class SetResult(val bpm: Int, val rating: FormRating? = null, val rampDelta: Int? = null)

data class ExerciseResult(val exercise: Exercise, val sets: List<SetResult>) {
    val rating: FormRating? get() = Ratings.average(sets.mapNotNull { it.rating })
    val topBpm: Int get() = sets.maxOfOrNull { it.bpm } ?: 0
}

/** A saved session, as the rules see it. [dayType] is what was actually played. */
data class SessionResult(
    val date: LocalDate,
    val dayType: DayType,
    val level: Int,
    val deload: Boolean,
    val partial: Boolean,
    val exercises: List<ExerciseResult>,
    /** Played one foot at a time (§3.13c): counts for the cycle, not for reviews, caps or form. */
    val oneFoot: Boolean = false,
) {
    fun of(exercise: Exercise): ExerciseResult? = exercises.firstOrNull { it.exercise == exercise }
}

object Ratings {
    /** Average of set ratings (Clean 2, Shaky 1, Broken 0): ≥1.5 Clean, ≥0.75 Shaky, else Broken. */
    fun average(ratings: List<FormRating>): FormRating? {
        if (ratings.isEmpty()) return null
        val avg = ratings.sumOf { it.score }.toDouble() / ratings.size
        return when {
            avg >= 1.5 -> FormRating.CLEAN
            avg >= 0.75 -> FormRating.SHAKY
            else -> FormRating.BROKEN
        }
    }

    /** Share of clean-equivalent score, 0..1, used to find the weakest exercise. */
    fun formScore(ratings: List<FormRating>): Double? =
        if (ratings.isEmpty()) null else ratings.sumOf { it.score }.toDouble() / (2.0 * ratings.size)
}

/** Start BPMs are kept per exercise and per progressing day type. */
@Serializable
data class StartKey(val exercise: Exercise, val dayType: DayType)

object StartBpms {
    /** Placement default: the first set starts at the True BPM; the ramp climbs from there, up to the cap. */
    fun default(level: Level, trueBpm: Int): Int = trueBpm.coerceIn(30, level.cap)

    fun defaults(level: Level, trueBpm: Int): Map<StartKey, Int> {
        val start = default(level, trueBpm)
        return level.exercises.flatMap { ex -> DayType.PROGRESSING.map { StartKey(ex, it) to start } }.toMap()
    }

    /** Works for any exercise, including the floor ones played in no-pedals mode at levels 6–10. */
    /** [cap]: the exercise's own cap when it is stepped back (§3.11c). */
    fun get(map: Map<StartKey, Int>, level: Level, trueBpm: Int, exercise: Exercise, dayType: DayType, cap: Int = level.cap): Int {
        val type = if (dayType in DayType.PROGRESSING) dayType else DayType.ENDURANCE
        return (map[StartKey(exercise, type)] ?: default(level, trueBpm)).coerceAtMost(cap)
    }

    /**
     * Whether [result] (from a session on [date]) counts for [ex]'s cap and review. A stepped-back
     * exercise counts only what was played on or after the step back, at or below its own cap.
     */
    fun counts(level: Level, ex: Exercise, stepBacks: Map<Exercise, StepBack>, date: LocalDate, result: ExerciseResult): Boolean {
        val sb = stepBacks[ex] ?: return true
        return date >= sb.since && result.topBpm <= StepBacks.cap(level, ex, stepBacks)
    }
}

sealed interface ReviewReason {
    data object NoSession : ReviewReason
    /** Only one-foot sessions (§3.13c): the start BPM is held. */
    data object OneFoot : ReviewReason
    data class Broken(val date: LocalDate) : ReviewReason
    data class Shaky(val date: LocalDate) : ReviewReason
    data class HeldBack(val date: LocalDate) : ReviewReason
    data class AllClean(val sessions: Int) : ReviewReason
    data class AllCleanStrong(val strongSteps: Int, val sessions: Int) : ReviewReason
}

data class Recommendation(
    val exercise: Exercise,
    val dayType: DayType,
    val from: Int,
    val delta: Int,
    val reason: ReviewReason,
    /** Cap stage this week and next week's (§3.9b); 0 below the cap. */
    val stageFrom: Int = 0,
    val stageTo: Int = 0,
) {
    fun to(cap: Int, chosenDelta: Int = delta): Int = (from + chosenDelta).coerceAtMost(cap)
}

object WeeklyReview {
    /**
     * Recommends next week's start BPMs from one week of sessions:
     * any Broken → minus the Clean step; any Shaky, or a Shaky/Broken set before the last → 0;
     * all Clean with the double ramp step in most sessions → the double step; all Clean → the Clean step.
     * Steps by day type (§3.7): Endurance −2/0/+2/+4, Hybrid −3/0/+3/+6, Speed −4/0/+4/+8.
     * At the cap the stage moves instead (§3.9b): all Clean → +1, Broken → −1 with the BPM kept.
     */
    fun recommend(
        level: Level,
        trueBpm: Int,
        startBpms: Map<StartKey, Int>,
        week: List<SessionResult>,
        stepBacks: Map<Exercise, StepBack> = emptyMap(),
        capStages: Map<StartKey, Int> = emptyMap(),
    ): List<Recommendation> =
        DayType.PROGRESSING.flatMap { type ->
            val steps = Ramp.of(type)
            val played = week.filter { it.dayType == type && !it.deload && it.level == level.number }.sortedBy { it.date }
            val (oneFoot, sessions) = played.partition { it.oneFoot }
            // The level's exercises plus any floor exercise played in no-pedals mode.
            val exercises = (level.exercises + played.flatMap { s -> s.exercises.map { it.exercise } }).distinct().sortedBy { it.ordinal }
            exercises.map { ex ->
                val cap = StepBacks.cap(level, ex, stepBacks)
                val from = StartBpms.get(startBpms, level, trueBpm, ex, type, cap)
                val stage = if (from >= cap) (capStages[StartKey(ex, type)] ?: 0).coerceIn(0, CapStages.max(level, type)) else 0
                val results = sessions.mapNotNull { s ->
                    s.of(ex)?.takeIf { it.sets.isNotEmpty() && StartBpms.counts(level, ex, stepBacks, s.date, it) }?.let { s to it }
                }
                if (results.isEmpty()) return@map Recommendation(ex, type, from, 0, if (oneFoot.any { it.of(ex) != null }) ReviewReason.OneFoot else ReviewReason.NoSession, stage, stage)
                val broken = results.firstOrNull { it.second.rating == FormRating.BROKEN }
                val shaky = results.firstOrNull { it.second.rating == FormRating.SHAKY }
                // A non-clean set before the last one stopped the ramp: hold the start BPM.
                val heldBack = results.firstOrNull { (_, r) -> r.sets.dropLast(1).any { it.rating != null && it.rating != FormRating.CLEAN } }
                val strongSteps = results.count { (_, r) -> r.sets.any { it.rampDelta == steps.strong } }
                val rec = when {
                    broken != null -> Recommendation(ex, type, from, -steps.clean, ReviewReason.Broken(broken.first.date))
                    shaky != null -> Recommendation(ex, type, from, 0, ReviewReason.Shaky(shaky.first.date))
                    heldBack != null -> Recommendation(ex, type, from, 0, ReviewReason.HeldBack(heldBack.first.date))
                    strongSteps * 2 > results.size -> Recommendation(ex, type, from, steps.strong, ReviewReason.AllCleanStrong(strongSteps, results.size))
                    else -> Recommendation(ex, type, from, steps.clean, ReviewReason.AllClean(results.size))
                }
                when {
                    from < cap -> rec
                    // A Broken week gives the stage back first; the BPM drops only at stage 0.
                    rec.reason is ReviewReason.Broken -> if (stage > 0) rec.copy(delta = 0, stageFrom = stage, stageTo = stage - 1) else rec
                    rec.delta > 0 -> rec.copy(stageFrom = stage, stageTo = (stage + 1).coerceAtMost(CapStages.max(level, type)))
                    else -> rec.copy(stageFrom = stage, stageTo = stage)
                }
            }
        }

    /** Next week's cap stages: each recommendation's, or 0 where the [applied] start is below the cap. */
    fun stages(recommendations: List<Recommendation>, applied: Map<StartKey, Int>, cap: (Exercise) -> Int): Map<StartKey, Int> =
        recommendations.associate { r ->
            val key = StartKey(r.exercise, r.dayType)
            key to if ((applied[key] ?: 0) >= cap(r.exercise)) r.stageTo else 0
        }

    /** Applies the chosen deltas (defaults to the recommendations). */
    fun apply(
        startBpms: Map<StartKey, Int>,
        recommendations: List<Recommendation>,
        cap: Int,
        chosen: Map<StartKey, Int> = emptyMap(),
    ): Map<StartKey, Int> = apply(startBpms, recommendations, { cap }, chosen)

    /** Same, with each exercise's own cap. */
    fun apply(
        startBpms: Map<StartKey, Int>,
        recommendations: List<Recommendation>,
        cap: (Exercise) -> Int,
        chosen: Map<StartKey, Int> = emptyMap(),
    ): Map<StartKey, Int> {
        val out = startBpms.toMutableMap()
        for (r in recommendations) {
            val key = StartKey(r.exercise, r.dayType)
            out[key] = r.to(cap(r.exercise), chosen[key] ?: r.delta).coerceAtLeast(30)
        }
        return out
    }
}

object CapRules {
    /**
     * Top BPM of [ex] in the latest session of [type] at this level in which it was
     * actually played (partial and no-pedals sessions don't hide earlier results).
     */
    fun latestTop(
        level: Level,
        type: DayType,
        ex: Exercise,
        history: List<SessionResult>,
        stepBacks: Map<Exercise, StepBack> = emptyMap(),
    ): Int? =
        history.filter { it.dayType == type && it.level == level.number && !it.deload && !it.oneFoot }
            .filter { s -> s.of(ex)?.let { it.sets.isNotEmpty() && StartBpms.counts(level, ex, stepBacks, s.date, it) } == true }
            .maxByOrNull { it.date }?.of(ex)?.topBpm

    /**
     * A Speed or Hybrid day turns into an Endurance day once every exercise of the
     * level reached the cap on that day type.
     */
    fun converts(level: Level, type: DayType, history: List<SessionResult>, stepBacks: Map<Exercise, StepBack> = emptyMap()): Boolean {
        if (type != DayType.SPEED && type != DayType.HYBRID) return false
        return atCap(level, type, history, stepBacks).size == level.exercises.size
    }

    /** The level's exercises at their cap on [type], each judged on its latest session. */
    fun atCap(level: Level, type: DayType, history: List<SessionResult>, stepBacks: Map<Exercise, StepBack> = emptyMap()): Set<Exercise> =
        level.exercises.filter { (latestTop(level, type, it, history, stepBacks) ?: 0) >= StepBacks.cap(level, it, stepBacks) }.toSet()

    /**
     * The benchmark unlocks when, in one week's Endurance sessions, every exercise
     * reached the cap and was rated Clean every time it was played.
     */
    fun benchmarkUnlocked(level: Level, week: List<SessionResult>, stepBacks: Map<Exercise, StepBack> = emptyMap()): Boolean {
        if (level.isTop || stepBacks.isNotEmpty()) return false
        return level.exercises.all { ex -> clearedOnEndurance(level, ex, emptyMap(), week) }
    }

    /** A stepped-back exercise earns its comeback test with the benchmark rule, on its own cap. */
    fun comebackUnlocked(level: Level, ex: Exercise, stepBacks: Map<Exercise, StepBack>, week: List<SessionResult>): Boolean =
        ex in stepBacks && clearedOnEndurance(level, ex, stepBacks, week)

    /** In the week's Endurance sessions [ex] reached its cap and was rated Clean every time it was played. */
    private fun clearedOnEndurance(level: Level, ex: Exercise, stepBacks: Map<Exercise, StepBack>, week: List<SessionResult>): Boolean {
        val played = week.filter { it.dayType == DayType.ENDURANCE && it.level == level.number && !it.deload && !it.oneFoot }
            .mapNotNull { s -> s.of(ex)?.takeIf { r -> r.sets.isNotEmpty() && StartBpms.counts(level, ex, stepBacks, s.date, r) } }
        return played.isNotEmpty() && played.any { it.topBpm >= StepBacks.cap(level, ex, stepBacks) } && played.all { it.rating == FormRating.CLEAN }
    }
}

object WeaknessBalancer {
    const val MIN_RATED_SETS = 6
    const val MIN_GAP = 0.15

    /**
     * Gives the weakest exercise up to 2× its sets, taken from the strongest ones
     * (never below 1), so the session keeps the same total. Pedal Normal never
     * loses sets. Needs enough rated sets to judge.
     */
    fun balance(level: Level, ratings: Map<Exercise, List<FormRating>>): Pair<Map<Exercise, Int>, Exercise?> =
        balance(level.exercises.associateWith { level.setsPerExercise }, ratings)

    /**
     * Same rule on any base plan (e.g. the no-pedals one): the weakest gets up to 2× its base sets.
     * Exercises in [capped] are already at the cap on this day type: more sets can't make them
     * faster, so they never become the weak spot (the next weakest can).
     */
    fun balance(
        base: Map<Exercise, Int>,
        ratings: Map<Exercise, List<FormRating>>,
        capped: Set<Exercise> = emptySet(),
    ): Pair<Map<Exercise, Int>, Exercise?> {
        val plan = LinkedHashMap(base)
        val candidates = base.keys.filter { it != Exercise.PEDAL_NORMAL }
        if (candidates.size < 2) return plan to null
        val scores = candidates.associateWith { ex ->
            ratings[ex]?.takeIf { it.size >= MIN_RATED_SETS }?.let { Ratings.formScore(it) }
        }
        if (scores.values.any { it == null }) return plan to null
        val sorted = candidates.sortedBy { scores.getValue(it) }
        val weak = sorted.firstOrNull { it !in capped } ?: return plan to null
        if (scores.getValue(sorted.last())!! - scores.getValue(weak)!! < MIN_GAP) return plan to null
        // Only stronger exercises give sets away.
        var need = base.getValue(weak)
        for (ex in sorted.drop(sorted.indexOf(weak) + 1).reversed()) {
            if (need == 0) break
            val give = minOf(plan.getValue(ex) - 1, need)
            plan[ex] = plan.getValue(ex) - give
            plan[weak] = plan.getValue(weak) + give
            need -= give
        }
        return plan to weak
    }
}

object Retest {
    /**
     * Redoing the True BPM test: anything up to the current cap can be typed in;
     * a higher value is accepted only after passing the test in the app.
     */
    fun accepts(newTrueBpm: Int, currentLevel: Level, verifiedBpm: Int?): Boolean =
        newTrueBpm <= currentLevel.cap || verifiedBpm == newTrueBpm
}
