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
 * The program from [start] (a Monday): weeks 1–3 with the base exercises, then the harder
 * ones, and a test every six weeks. There is no fixed deload. A week made light on request,
 * listed in [light] by its Monday, doesn't count: the program goes on after it.
 */
data class Program(val start: LocalDate, val light: Set<LocalDate> = emptySet()) {
    fun isLight(date: LocalDate): Boolean = date.weekStart() in light

    /** 1 = the first week. A light week has the number of the one it puts off. */
    fun week(date: LocalDate): Int {
        val monday = date.weekStart()
        val weeks = ChronoUnit.WEEKS.between(start, monday).toInt()
        return (weeks - light.count { it >= start && it < monday }).coerceAtLeast(0) + 1
    }

    fun phase(date: LocalDate): Int = if (week(date) <= BASE_WEEKS) SessionBuilder.PHASE_ONE else SessionBuilder.PHASE_TWO

    /** Weeks 7, 13, 19… */
    fun isTestWeek(date: LocalDate): Boolean = !isLight(date) && week(date).let { it > 1 && (it - 1) % TEST_EVERY == 0 }

    /** Monday of the latest test week up to [date]. A test not done then stays due. */
    fun latestTestWeek(date: LocalDate): LocalDate? =
        generateSequence(date.weekStart()) { it.minusWeeks(1) }.takeWhile { it > start }.firstOrNull { isTestWeek(it) }

    companion object {
        const val BASE_WEEKS = 3
        const val TEST_EVERY = 6
    }
}

/** When to offer a light week: three hard sessions in a row with tension, a broken tempo or pain. */
object LightWeek {
    const val IN_A_ROW = 3

    /** [strained]: one entry per rated session, oldest first. */
    fun suggest(strained: List<Boolean>): Boolean = strained.size >= IN_A_ROW && strained.takeLast(IN_A_ROW).all { it }

    /** Up to Wednesday the current week, later the next one. */
    fun target(today: LocalDate): LocalDate = today.weekStart().plusWeeks(if (today.dayIndex() <= 2) 0 else 1)
}
