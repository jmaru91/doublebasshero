package com.doublebasshero.engine

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

fun LocalDate.weekStart(): LocalDate = with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

/** 0 = Monday … 6 = Sunday. */
fun LocalDate.dayIndex(): Int = dayOfWeek.value - 1

/**
 * 3 hard weeks + 1 deload week, repeating from [start] (a Monday). The deload of the
 * cycle at [start] may have been moved to another week, [movedDeload] (a Monday):
 * regular cycles follow it (§3.12).
 */
data class Cycle(val start: LocalDate, val movedDeload: LocalDate? = null) {
    private val usualDeload: LocalDate get() = start.plusWeeks(HARD_WEEKS)
    private val deload: LocalDate get() = movedDeload ?: usualDeload

    /** The cycle [date] is in, with its own first week as the start. */
    private fun at(date: LocalDate): Cycle {
        val week = date.weekStart()
        if (week <= deload) return this
        val next = deload.plusWeeks(1)
        val weeks = ChronoUnit.WEEKS.between(next, week)
        return Cycle(next.plusWeeks(weeks - weeks % (HARD_WEEKS + 1)))
    }

    /** 1 = the first week of the cycle. */
    fun weekIndex(date: LocalDate): Int =
        ChronoUnit.WEEKS.between(at(date).start, date.weekStart()).toInt().coerceAtLeast(0) + 1

    /** Hard weeks in the cycle of [date]: 3, unless its deload was moved. */
    fun hardWeeks(date: LocalDate): Int = at(date).let { ChronoUnit.WEEKS.between(it.start, it.deload).toInt() }

    fun isDeload(date: LocalDate): Boolean = date.weekStart() == deloadFor(date)

    /** The deload week (its Monday) of the cycle [date] is in. */
    fun deloadFor(date: LocalDate): LocalDate = at(date).deload

    /** Where that deload would be if it hadn't been moved. */
    fun usualDeloadFor(date: LocalDate): LocalDate = at(date).usualDeload

    /** The weeks the deload can move to: from the current one to [MAX_DELAY_WEEKS] after the usual one. */
    fun moveRange(today: LocalDate): ClosedRange<LocalDate> =
        today.weekStart()..usualDeloadFor(today).plusWeeks(MAX_DELAY_WEEKS)

    /** Moves the deload of the current cycle to the week of [to], kept within [moveRange]. */
    fun moveDeload(today: LocalDate, to: LocalDate): Cycle {
        val week = to.weekStart().coerceIn(moveRange(today))
        return Cycle(at(today).start, week.takeIf { it != usualDeloadFor(today) })
    }

    /**
     * Called once a week has ended. A hard week with fewer than 3 sessions was an
     * unplanned deload: the cycle restarts the following week, a moved deload stays
     * where the user put it. After a moved deload, a regular cycle starts.
     */
    fun rollover(endedWeekStart: LocalDate, sessionsDone: Int): Cycle = when {
        endedWeekStart == movedDeload -> Cycle(endedWeekStart.plusWeeks(1))
        !isDeload(endedWeekStart) && sessionsDone < MIN_SESSIONS -> copy(start = endedWeekStart.plusWeeks(1))
        else -> this
    }

    /** BPMs change only after a real hard week. */
    fun reviewApplies(endedWeekStart: LocalDate, sessionsDone: Int): Boolean =
        !isDeload(endedWeekStart) && sessionsDone >= MIN_SESSIONS

    companion object {
        const val HARD_WEEKS = 3L
        const val MAX_DELAY_WEEKS = 2L
        const val MIN_SESSIONS = 3
    }
}

enum class ResumeAction { RESUME, REWARM_THEN_RESUME, SAVE_PARTIAL, DROP_BENCHMARK }

object ResumePolicy {
    const val REWARM_AFTER_MIN = 15L

    /**
     * After a session was interrupted (battery, app killed): same day → resume the
     * interrupted set, with a re-warm-up after 15 minutes or on a Speed day; a later
     * day → save the finished sets as a partial session. A benchmark never resumes.
     */
    fun decide(plan: SessionPlan, interruptedAt: LocalDateTime, now: LocalDateTime): ResumeAction = when {
        plan.isBenchmark -> ResumeAction.DROP_BENCHMARK
        now.toLocalDate() != interruptedAt.toLocalDate() -> ResumeAction.SAVE_PARTIAL
        plan.dayType == DayType.SPEED -> ResumeAction.REWARM_THEN_RESUME
        ChronoUnit.MINUTES.between(interruptedAt, now) >= REWARM_AFTER_MIN -> ResumeAction.REWARM_THEN_RESUME
        else -> ResumeAction.RESUME
    }
}

object BatteryRule {
    const val LOW_PERCENT = 20

    fun warn(percent: Int, charging: Boolean): Boolean = !charging && percent < LOW_PERCENT
}
