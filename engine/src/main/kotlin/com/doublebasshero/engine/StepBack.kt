package com.doublebasshero.engine

import java.time.LocalDate

/**
 * One exercise moved back [levels] levels on its own (§3.11c). Only results played
 * on or after [since] count toward its cap. [comebackUnlocked]: the comeback test
 * waits for the next fresh day.
 */
data class StepBack(val levels: Int, val since: LocalDate, val comebackUnlocked: Boolean = false)

object StepBacks {
    /** The level an exercise is played on: the current one, or a lower one when stepped back. */
    fun levelOf(level: Level, ex: Exercise, stepBacks: Map<Exercise, StepBack>): Level =
        stepBacks[ex]?.let { Levels.byNumber((level.number - it.levels).coerceAtLeast(1)) } ?: level

    fun cap(level: Level, ex: Exercise, stepBacks: Map<Exercise, StepBack>): Int = levelOf(level, ex, stepBacks).cap

    /** 4:00 at this BPM moves a stepped-back exercise up one level; null when it isn't stepped back. */
    fun comebackBpm(level: Level, ex: Exercise, stepBacks: Map<Exercise, StepBack>): Int? =
        if (ex in stepBacks) levelOf(level, ex, stepBacks).benchmarkBpm else null

    fun canStepBack(level: Level, ex: Exercise, stepBacks: Map<Exercise, StepBack>): Boolean =
        ex in level.exercises && levelOf(level, ex, stepBacks).number > 1

    /** One more level back; a pending comeback test locks again. */
    fun stepBack(level: Level, ex: Exercise, stepBacks: Map<Exercise, StepBack>, today: LocalDate): Map<Exercise, StepBack> {
        require(canStepBack(level, ex, stepBacks)) { "${ex.name} can't step back from level ${levelOf(level, ex, stepBacks).number}" }
        return stepBacks + (ex to StepBack((stepBacks[ex]?.levels ?: 0) + 1, today))
    }

    /** After a step back ([stepBacks] already includes it), every day type starts at the lower level's minimum. */
    fun startBpmsAfterStepBack(level: Level, ex: Exercise, stepBacks: Map<Exercise, StepBack>): Map<StartKey, Int> {
        val start = levelOf(level, ex, stepBacks).minBpm
        return DayType.PROGRESSING.associate { StartKey(ex, it) to start }
    }

    /** After a passed comeback ([stepBacks] already moved up), every day type starts at the test's BPM: the new level's minimum. */
    fun startBpmsAfterComeback(level: Level, ex: Exercise, stepBacks: Map<Exercise, StepBack>): Map<StartKey, Int> =
        startBpmsAfterStepBack(level, ex, stepBacks)

    /**
     * Passed: up one level (back with the others at 0). Either way the test locks again.
     * [StepBack.since] stays: results since the step back are below the new cap and keep counting.
     */
    fun afterComeback(ex: Exercise, passed: Boolean, stepBacks: Map<Exercise, StepBack>): Map<Exercise, StepBack> {
        val sb = stepBacks[ex] ?: return stepBacks
        return when {
            !passed -> stepBacks + (ex to sb.copy(comebackUnlocked = false))
            sb.levels <= 1 -> stepBacks - ex
            else -> stepBacks + (ex to sb.copy(levels = sb.levels - 1, comebackUnlocked = false))
        }
    }

    /** "FLOOR_HEEL_DOWN:1:20784:0;…": name, levels, since (epoch day), comeback unlocked. */
    fun encode(stepBacks: Map<Exercise, StepBack>): String =
        stepBacks.entries.joinToString(";") { (ex, sb) -> "${ex.name}:${sb.levels}:${sb.since.toEpochDay()}:${if (sb.comebackUnlocked) 1 else 0}" }

    fun decode(s: String): Map<Exercise, StepBack> = s.split(';').mapNotNull { item ->
        val parts = item.split(':')
        if (parts.size != 4) return@mapNotNull null
        val ex = Exercise.entries.firstOrNull { it.name == parts[0] } ?: return@mapNotNull null
        val levels = parts[1].toIntOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
        val since = parts[2].toLongOrNull()?.let { LocalDate.ofEpochDay(it) } ?: return@mapNotNull null
        ex to StepBack(levels, since, parts[3] == "1")
    }.toMap()
}
