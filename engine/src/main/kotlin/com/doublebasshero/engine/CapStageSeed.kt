package com.doublebasshero.engine

import java.time.LocalDate

/**
 * One-off (Dec 2026): cap stages arrived after the last week review had already run, so
 * the rule of §3.9b is applied once to that week. Remove once it has run on the phone.
 */
object CapStageSeed {
    /**
     * Stages earned in the latest hard week before [currentWeek] (3+ non-deload sessions at
     * this level), judged from the BPM each exercise actually started at that week.
     */
    fun seed(
        level: Level,
        trueBpm: Int,
        history: List<SessionResult>,
        stepBacks: Map<Exercise, StepBack>,
        currentWeek: LocalDate,
    ): Map<StartKey, Int> {
        val week = history
            .filter { it.date < currentWeek && !it.deload && it.level == level.number && it.dayType in DayType.PROGRESSING }
            .groupBy { it.date.weekStart() }
            .filterValues { it.size >= Cycle.MIN_SESSIONS }
            .maxByOrNull { it.key }?.value ?: return emptyMap()
        val starts = week.sortedBy { it.date }
            .flatMap { s -> s.exercises.mapNotNull { r -> r.sets.firstOrNull()?.let { StartKey(r.exercise, s.dayType) to it.bpm } } }
            .distinctBy { it.first }
            .toMap()
        val recs = WeeklyReview.recommend(level, trueBpm, starts, week, stepBacks)
        return WeeklyReview.stages(recs, starts) { StepBacks.cap(level, it, stepBacks) }.filterValues { it > 0 }
    }
}
