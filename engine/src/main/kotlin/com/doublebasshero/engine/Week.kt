package com.doublebasshero.engine

/** Days of a week are indexed 0 = Monday … 6 = Sunday. */
object WeekPlanner {
    /** Every week: 1 Speed, 1 Hybrid, 3 Endurance, in this order. */
    val SEQUENCE = listOf(DayType.SPEED, DayType.HYBRID, DayType.ENDURANCE, DayType.ENDURANCE, DayType.ENDURANCE)

    /**
     * When a week can't hold everything: extra Endurance days go first, then Speed,
     * then Hybrid; one Endurance day is kept to the end.
     * 5 → S H E E E, 4 → S H E E, 3 → S H E, 2 → H E, 1 → E.
     */
    private fun dropOne(needed: MutableList<DayType>) {
        val drop = when {
            needed.count { it == DayType.ENDURANCE } > 1 -> DayType.ENDURANCE
            DayType.SPEED in needed -> DayType.SPEED
            DayType.HYBRID in needed -> DayType.HYBRID
            else -> DayType.ENDURANCE
        }
        needed.removeAt(needed.lastIndexOf(drop))
    }

    /**
     * Recommends the default week from the user's two usual days off:
     * Speed right after a rest day, then Speed → Hybrid → first Endurance on
     * consecutive days, the remaining Endurance days on the other training days.
     */
    fun recommend(restDays: Set<Int>): List<DayType> {
        require(restDays.size == 2 && restDays.all { it in 0..6 }) { "Exactly two rest days in 0..6" }
        val training = (0..6).filter { it !in restDays }
        var best: List<Int>? = null
        var bestOk = false
        for (r in restDays.sorted()) {
            val start = (r + 1) % 7
            if (start in restDays) continue
            val order = (0..6).map { (start + it) % 7 }.filter { it in training }
            val ok = (order[1] - order[0] + 7) % 7 == 1 && (order[2] - order[1] + 7) % 7 == 1
            if (best == null || (ok && !bestOk)) {
                best = order
                bestOk = ok
            }
        }
        val week = MutableList(7) { DayType.REST }
        (best ?: training).forEachIndexed { i, d -> week[d] = SEQUENCE[i] }
        return week
    }

    /**
     * Re-plans the current week around what already happened.
     *
     * - Days before [todayIndex] without a session were missed: they count as rest.
     * - [skipped] and [unavailable] days count as rest too.
     * - If a usual day off could replace a lost session (keeping at least 2 rest
     *   days), it is offered as a make-up day: among the days off, the ones that
     *   best keep Speed after a rest day and Speed → Hybrid → Endurance on
     *   consecutive days (ties: the earliest). [makeupAccepted] null = still to be
     *   decided (shown tentatively), true = included, false = declined. The answer
     *   holds for the days in [makeupAnsweredFor]: if other days are offered now,
     *   the user is asked again (null = an answer from before days were stored: it holds).
     * - [restBefore]: the day before this week (last Sunday) was not a training day.
     * - If the week still can't hold every session, sessions are dropped by
     *   priority (see [dropOne]).
     *
     * [done] maps a day to the week slot its session used (the planned type
     * before any Speed/Hybrid → Endurance conversion). Days before
     * [firstDayIndex] are before the program started: plain rest.
     */
    fun replan(
        base: List<DayType>,
        todayIndex: Int,
        done: Map<Int, DayType>,
        skipped: Set<Int> = emptySet(),
        unavailable: Set<Int> = emptySet(),
        makeupAccepted: Boolean? = null,
        firstDayIndex: Int = 0,
        restBefore: Boolean = base[6] == DayType.REST,
        makeupAnsweredFor: Set<Int>? = null,
    ): WeekPlan {
        require(base.size == 7)
        val days = arrayOfNulls<PlannedDay>(7)
        val doneSlots = mutableListOf<DayType>()
        var restCount = 0
        for (i in 0..6) {
            days[i] = when {
                i in done -> PlannedDay(done.getValue(i), DayState.DONE).also { doneSlots += done.getValue(i) }
                i < firstDayIndex -> PlannedDay(DayType.REST, DayState.REST).also { restCount++ }
                i in skipped -> PlannedDay(DayType.REST, DayState.SKIPPED).also { restCount++ }
                i < todayIndex && base[i] == DayType.REST -> PlannedDay(DayType.REST, DayState.REST).also { restCount++ }
                i < todayIndex -> PlannedDay(DayType.REST, DayState.SKIPPED).also { restCount++ }
                i in unavailable -> PlannedDay(DayType.REST, DayState.UNAVAILABLE).also { restCount++ }
                else -> null
            }
        }
        val needed = SEQUENCE.toMutableList()
        for (slot in doneSlots) {
            val j = needed.indexOf(if (slot == DayType.BENCHMARK) DayType.SPEED else slot)
            if (j >= 0) needed.removeAt(j) else needed.lastIndexOf(DayType.ENDURANCE).takeIf { it >= 0 }?.let { needed.removeAt(it) }
        }
        val free = (0..6).filter { days[it] == null }
        val trainingFree = free.filter { base[it] != DayType.REST }
        val offFree = free.filter { base[it] == DayType.REST }
        val extraAllowed = maxOf(0, restCount + offFree.size - 2)
        val short = maxOf(0, needed.size - trainingFree.size)
        val fixed = days.map { it?.type }
        // maxBy keeps the first of equal scores: combinations come earliest first.
        val candidates = combinations(offFree, minOf(extraAllowed, short, offFree.size))
            .maxBy { order(fill(fixed, trainingFree + it, needed), restBefore) }
        val answer = makeupAccepted.takeIf { makeupAnsweredFor == null || makeupAnsweredFor == candidates.toSet() }
        val makeup = if (answer == false) emptyList() else candidates
        val planned = fill(fixed, trainingFree + makeup, needed)
        for (i in free) {
            days[i] = when {
                planned[i] == DayType.REST -> PlannedDay(DayType.REST, DayState.REST)
                i in makeup -> PlannedDay(planned[i], DayState.MAKEUP)
                else -> PlannedDay(planned[i], DayState.PLANNED)
            }
        }
        val list = days.map { it!! }
        return WeekPlan(
            days = list,
            makeupCandidates = candidates,
            makeupPending = candidates.isNotEmpty() && answer == null,
            sessionCount = list.count { it.type.isTraining },
        )
    }

    /** A deload week of full rest (§3.12): only the sessions already done, no skips and no make-ups. */
    fun restWeek(done: Map<Int, DayType>): WeekPlan = WeekPlan(
        days = (0..6).map { i -> done[i]?.let { PlannedDay(it, DayState.DONE) } ?: PlannedDay(DayType.REST, DayState.REST) },
        makeupCandidates = emptyList(),
        makeupPending = false,
        sessionCount = done.size,
    )

    /** The week with the [needed] sessions on [slots] (dropped by priority if they don't fit); other free days rest. */
    private fun fill(fixed: List<DayType?>, slots: List<Int>, needed: List<DayType>): List<DayType> {
        val left = needed.toMutableList()
        val sorted = slots.sorted()
        while (left.size > sorted.size) dropOne(left)
        val week = fixed.map { it ?: DayType.REST }.toMutableList()
        sorted.forEachIndexed { j, d -> week[d] = left[j] }
        return week
    }

    /** How well a week keeps the order: Speed after a rest day, then Hybrid, then Endurance, on consecutive days. */
    private fun order(week: List<DayType>, restBefore: Boolean): Int {
        val s = week.indexOfFirst { it == DayType.SPEED || it == DayType.BENCHMARK }
        val h = week.indexOf(DayType.HYBRID)
        var score = 0
        if (s >= 0 && (if (s == 0) restBefore else !week[s - 1].isTraining)) score++
        if (s >= 0 && h == s + 1) score++
        if (h >= 0 && week.getOrNull(h + 1) == DayType.ENDURANCE) score++
        return score
    }

    /** Every way to pick [k] of [items], in order (earliest first). */
    private fun combinations(items: List<Int>, k: Int): List<List<Int>> =
        if (k == 0) listOf(emptyList())
        else items.indices.flatMap { i -> combinations(items.drop(i + 1), k - 1).map { listOf(items[i]) + it } }
}

enum class DayState { DONE, SKIPPED, UNAVAILABLE, REST, PLANNED, MAKEUP }

data class PlannedDay(val type: DayType, val state: DayState)

data class WeekPlan(
    val days: List<PlannedDay>,
    /** Usual days off that could make up for lost sessions. */
    val makeupCandidates: List<Int>,
    /** The make-up suggestion still needs an answer. */
    val makeupPending: Boolean,
    /** Sessions done + still planned. Fewer than 3 = the week becomes a deload. */
    val sessionCount: Int,
)
