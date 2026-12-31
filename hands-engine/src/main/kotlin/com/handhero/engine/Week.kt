package com.handhero.engine

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

fun LocalDate.weekStart(): LocalDate = with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

/** 0 = Monday … 6 = Sunday. */
fun LocalDate.dayIndex(): Int = dayOfWeek.value - 1

/** Places the four hand sessions around the two days off for the feet. */
object WeekPlanner {
    /** Day index → session. */
    fun recommend(feetRest: Set<Int>): Map<Int, Kind> {
        require(feetRest.size == 2 && feetRest.all { it in 0..6 }) { "Exactly two rest days in 0..6" }
        var best: Map<Int, Kind> = emptyMap()
        var bestScore = Int.MIN_VALUE
        for (d in 0..6) for (a in 0..6) for (b in 0..6) for (c in 0..6) {
            if (setOf(a, b, c, d).size < 4) continue
            val plan = mapOf(a to Kind.A, b to Kind.B, c to Kind.C, d to Kind.D)
            if (!isValid(plan)) continue
            val score = score(plan, feetRest)
            if (score > bestScore) {
                bestScore = score
                best = plan
            }
        }
        return best.toSortedMap()
    }

    /** Session A never comes the day after D, Sunday to Monday included. */
    fun isValid(plan: Map<Int, Kind>): Boolean {
        val a = plan.entries.firstOrNull { it.value == Kind.A }?.key ?: return true
        val d = plan.entries.firstOrNull { it.value == Kind.D }?.key ?: return true
        return (d + 1) % 7 != a
    }

    private fun score(plan: Map<Int, Kind>, feetRest: Set<Int>): Int {
        var s = 0
        for ((day, kind) in plan) {
            val before = (day + 6) % 7
            if (before in plan) s -= if (kind == Kind.A) 12 else 8
            if (day in feetRest) s += when (kind) { Kind.D -> 20; Kind.B -> 3; else -> 2 }
            // The day after a day off is usually the Speed day for the feet: leave it to them.
            else if (before in feetRest) s -= 3
        }
        return s
    }

    /** Moves [kind] to [day]; a session already there takes the freed day. Null when it would put A right after D. */
    fun move(plan: Map<Int, Kind>, kind: Kind, day: Int): Map<Int, Kind>? {
        val from = plan.entries.firstOrNull { it.value == kind }?.key ?: return null
        if (from == day) return plan
        val out = plan.toMutableMap()
        out.remove(from)
        plan[day]?.let { out[from] = it }
        out[day] = kind
        return out.toSortedMap().takeIf { isValid(it) }
    }

    fun encode(plan: Map<Int, Kind>): String = plan.toSortedMap().entries.joinToString("") { "${it.value.name}${it.key}" }
    fun decode(s: String): Map<Int, Kind> = s.chunked(2).associate { it[1].digitToInt() to Kind.valueOf(it[0].toString()) }.toSortedMap()
}

/**
 * 3 hard weeks + 1 deload, repeating from [start] (a Monday). [number] counts the cycles.
 * The current cycle's deload can be moved to match the one of Double Bass Hero.
 */
data class Cycle(val start: LocalDate, val number: Int = 1, val movedDeload: LocalDate? = null) {
    val usualDeload: LocalDate get() = start.plusWeeks(HARD_WEEKS)
    val deload: LocalDate get() = movedDeload ?: usualDeload

    fun at(date: LocalDate): Cycle {
        val week = date.weekStart()
        if (week <= deload) return this
        val next = deload.plusWeeks(1)
        val n = ChronoUnit.WEEKS.between(next, week) / (HARD_WEEKS + 1)
        return Cycle(next.plusWeeks(n * (HARD_WEEKS + 1)), number + 1 + n.toInt())
    }

    fun isDeload(date: LocalDate): Boolean = at(date).deload == date.weekStart()

    /** 1 in the first cycle, 2 from then on. */
    fun phase(date: LocalDate): Int = if (at(date).number == 1) SessionBuilder.PHASE_ONE else SessionBuilder.PHASE_TWO

    /** 1 = first week of the cycle. */
    fun weekIndex(date: LocalDate): Int =
        ChronoUnit.WEEKS.between(at(date).start, date.weekStart()).toInt().coerceAtLeast(0) + 1

    fun hardWeeks(date: LocalDate): Int = at(date).let { ChronoUnit.WEEKS.between(it.start, it.deload).toInt() }

    /** The test comes back in the second deload, then in every other one. */
    fun isTestWeek(date: LocalDate): Boolean = isDeload(date) && at(date).number % 2 == 0

    fun moveRange(today: LocalDate): ClosedRange<LocalDate> = today.weekStart()..at(today).usualDeload.plusWeeks(MAX_DELAY_WEEKS)

    fun moveDeload(today: LocalDate, to: LocalDate): Cycle {
        val c = at(today)
        val week = to.weekStart().coerceIn(moveRange(today))
        return Cycle(c.start, c.number, week.takeIf { it != c.usualDeload })
    }

    companion object {
        const val HARD_WEEKS = 3L
        const val MAX_DELAY_WEEKS = 2L
    }
}
