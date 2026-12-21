package com.doublebasshero.engine

import java.time.LocalDate

/** A session already saved, with the week slot it used. */
data class SavedSession(val slot: DayType, val result: SessionResult)

/** Changes to the current week only. */
data class WeekOverrides(
    val weekStart: LocalDate,
    val skipped: Set<LocalDate> = emptySet(),
    val unavailable: Set<LocalDate> = emptySet(),
    val makeupAccepted: Boolean? = null,
    /** The make-up days [makeupAccepted] answered; null = not stored (older answers). */
    val makeupDays: Set<LocalDate>? = null,
)

data class Profile(
    val trueBpm: Int,
    val restDays: Set<Int>,
    val programStart: LocalDate,
    val cycleStart: LocalDate,
    val benchmarkUnlocked: Boolean,
    val prioritizeWeak: Boolean = true,
    val noPedals: Boolean = false,
    /** Back with pedals from this day on (the mode switches itself off); null = until turned off. */
    val noPedalsUntil: LocalDate? = null,
    /** In no-pedals mode, one foot at a time (§3.13c). */
    val oneFoot: Boolean = false,
    /** Exercises moved back on their own (§3.11c). */
    val stepBacks: Map<Exercise, StepBack> = emptyMap(),
    /** The current cycle's deload week (its Monday), if the user moved it (§3.12). */
    val movedDeload: LocalDate? = null,
    /** Deload weeks are full rest instead of light sessions. */
    val deloadRest: Boolean = false,
    /** Past deload weeks (their Mondays) that were full rest. */
    val restWeeks: Set<LocalDate> = emptySet(),
) {
    val cycle: Cycle get() = Cycle(cycleStart, movedDeload)

    val level: Level get() = Levels.forTrueBpm(trueBpm)

    fun noPedalsOn(date: LocalDate): Boolean = noPedals && (noPedalsUntil == null || date < noPedalsUntil)

    fun oneFootOn(date: LocalDate): Boolean = oneFoot && noPedalsOn(date)
}

data class DayInfo(
    val date: LocalDate,
    /** The week slot (S/H/E/R) before conversion. */
    val slot: DayType,
    /** What is actually played that day. */
    val type: DayType,
    val state: DayState,
    val inProgram: Boolean,
    val deload: Boolean,
    val cycleWeek: Int,
    /** A Speed/Hybrid slot played as Endurance because every exercise hit the cap. */
    val converted: Boolean,
    val session: SavedSession?,
    /** No-pedals mode is on for this day. */
    val noPedals: Boolean = false,
    /** A deload week of full rest (§3.12). */
    val restWeek: Boolean = false,
) {
    val canStart: Boolean get() = type.isTraining && (state == DayState.PLANNED || state == DayState.MAKEUP)
}

/**
 * Combines profile, saved sessions and this week's overrides into the calendar the
 * screens show: what each day is, what was done, deload weeks, Speed/Hybrid days
 * turned into Endurance, and the benchmark day.
 */
class TrainingCalendar(
    val today: LocalDate,
    val profile: Profile,
    sessions: List<SavedSession>,
    val overrides: WeekOverrides?,
) {
    private val byDate: Map<LocalDate, SavedSession> = sessions.associateBy { it.result.date }
    val history: List<SessionResult> = sessions.map { it.result }
    val basePlan: List<DayType> = WeekPlanner.recommend(profile.restDays)
    val level: Level = profile.level
    private val thisWeek: LocalDate = today.weekStart()

    val currentWeek: WeekPlan by lazy { planFor(thisWeek) }

    private fun planFor(weekStart: LocalDate): WeekPlan {
        val ov = overrides?.takeIf { it.weekStart == weekStart }
        val done = (0..6).mapNotNull { i -> byDate[weekStart.plusDays(i.toLong())]?.let { i to it.slot } }.toMap()
        if (isRestWeek(weekStart)) return WeekPlanner.restWeek(done)
        val todayIndex = if (weekStart == thisWeek) today.dayIndex() else if (weekStart < thisWeek) 7 else 0
        val first = if (profile.programStart.weekStart() == weekStart) profile.programStart.dayIndex() else if (profile.programStart > weekStart) 7 else 0
        return WeekPlanner.replan(
            base = basePlan,
            todayIndex = todayIndex,
            done = done,
            skipped = ov?.skipped.orEmpty().map { it.dayIndex() }.toSet(),
            unavailable = ov?.unavailable.orEmpty().map { it.dayIndex() }.toSet(),
            // The first, partial week keeps the usual days off: no make-up offers.
            makeupAccepted = ov?.makeupAccepted ?: if (weekStart == profile.programStart.weekStart()) false else null,
            firstDayIndex = first,
            // Last Sunday is known once it's past: rest unless a session was saved.
            restBefore = if (weekStart <= thisWeek) weekStart.minusDays(1) !in byDate else basePlan[6] == DayType.REST,
            makeupAnsweredFor = ov?.makeupDays?.map { it.dayIndex() }?.toSet(),
        )
    }

    private val weekCache = HashMap<LocalDate, WeekPlan>()

    private fun weekPlan(weekStart: LocalDate): WeekPlan =
        if (weekStart == thisWeek) currentWeek else weekCache.getOrPut(weekStart) { planFor(weekStart) }

    /** Day info without the benchmark-day override. */
    fun rawDay(date: LocalDate): DayInfo {
        val inProgram = date >= profile.programStart
        val planned = weekPlan(date.weekStart()).days[date.dayIndex()]
        val restWeek = isRestWeek(date)
        val saved = byDate[date]
        var type = saved?.result?.dayType ?: planned.type
        var converted = false
        if (saved == null && date >= today && CapRules.converts(level, planned.type, history, profile.stepBacks)) {
            type = DayType.ENDURANCE
            converted = true
        }
        return DayInfo(
            date = date,
            slot = planned.type,
            type = if (inProgram) type else DayType.REST,
            state = if (inProgram) planned.state else DayState.REST,
            inProgram = inProgram,
            // A done day keeps what was played, even if its week became (or stopped being) the deload later.
            deload = saved?.result?.deload ?: (restWeek || isDeload(date)),
            cycleWeek = profile.cycle.weekIndex(date),
            converted = converted,
            session = saved,
            noPedals = profile.noPedalsOn(date),
            restWeek = restWeek,
        )
    }

    /**
     * The first fresh training day (right after a rest day, not in a deload week)
     * once unlocked. The benchmark is played on pedals: never on a no-pedals day.
     */
    val benchmarkDay: LocalDate? by lazy {
        if (!profile.benchmarkUnlocked || level.isTop) return@lazy null
        nextFreshDay { !it.noPedals }
    }

    /**
     * A stepped-back exercise's comeback test (§3.11c), once unlocked: the first fresh day,
     * not on a no-pedals day if the exercise needs pedals, and never on a one-foot day.
     */
    fun comebackDay(ex: Exercise): LocalDate? {
        if (profile.stepBacks[ex]?.comebackUnlocked != true) return null
        return nextFreshDay { info -> (!info.noPedals || ex in NoPedals.exercises(level)) && !profile.oneFootOn(info.date) && info.date != benchmarkDay }
    }

    fun comebacksOn(date: LocalDate): Set<Exercise> = profile.stepBacks.keys.filter { comebackDay(it) == date }.toSet()

    /** The first training day after a rest day, not in a deload week, within four weeks. */
    private fun nextFreshDay(also: (DayInfo) -> Boolean): LocalDate? =
        (0L until 28L).map { today.plusDays(it) }.firstOrNull { d ->
            val info = rawDay(d)
            info.canStart && !info.deload && !rawDay(d.minusDays(1)).type.isTraining && also(info)
        }

    fun day(date: LocalDate): DayInfo {
        val raw = rawDay(date)
        return if (date == benchmarkDay) raw.copy(type = DayType.BENCHMARK, converted = false) else raw
    }

    fun week(weekStart: LocalDate): List<DayInfo> = (0..6).map { day(weekStart.plusDays(it.toLong())) }

    fun isDeload(date: LocalDate): Boolean = profile.cycle.isDeload(date)

    /** A deload week of full rest: past ones as recorded, the others by the current setting. */
    fun isRestWeek(date: LocalDate): Boolean {
        val week = date.weekStart()
        return if (week < thisWeek) week in profile.restWeeks else profile.deloadRest && isDeload(week)
    }

    fun sessionsIn(weekStart: LocalDate): List<SessionResult> =
        history.filter { it.date >= weekStart && it.date < weekStart.plusWeeks(1) }

    /** Ratings of the last two weeks, per exercise, for weakness balancing. Deload (§3.12) and one-foot (§3.13c) sessions don't count. */
    fun recentRatings(): Map<Exercise, List<FormRating>> =
        history.filter { it.date >= today.minusDays(14) && it.level == level.number && !it.deload && !it.oneFoot }
            .flatMap { it.exercises }
            .groupBy({ it.exercise }, { r -> r.sets.mapNotNull { it.rating } })
            .mapValues { (_, v) -> v.flatten() }

    /**
     * Sets per exercise that weakness balancing gives a normal session of [type] right now
     * (pedals, no deload), and the weak spot if any. Null when [type] has turned into Endurance.
     */
    fun balancedSets(type: DayType, startBpms: Map<StartKey, Int>): Pair<Map<Exercise, Int>, Exercise?>? {
        if (CapRules.converts(level, type, history, profile.stepBacks)) return null
        val plan = SessionBuilder.build(
            level, type, type, profile.trueBpm, startBpms, recentRatings(), prioritizeWeak = true, deload = false,
            atCap = CapRules.atCap(level, type, history, profile.stepBacks),
            stepBacks = profile.stepBacks,
        )
        return plan.exercises.associate { it.exercise to it.sets } to plan.exercises.firstOrNull { it.weak }?.exercise
    }

    fun buildSession(date: LocalDate, startBpms: Map<StartKey, Int>, capStages: Map<StartKey, Int> = emptyMap()): SessionPlan? {
        val info = day(date)
        return when {
            info.type == DayType.BENCHMARK -> SessionBuilder.benchmark(
                level, level.benchmarkBpm, profile.trueBpm, placement = false, slot = info.slot,
            )
            info.type in DayType.PROGRESSING -> SessionBuilder.build(
                level, info.type, info.slot, profile.trueBpm, startBpms, recentRatings(), profile.prioritizeWeak, info.deload,
                // Deload weeks are floor-only, like no-pedals mode (§3.12).
                noPedals = info.noPedals || info.deload,
                atCap = CapRules.atCap(level, info.type, history, profile.stepBacks),
                stepBacks = profile.stepBacks,
                comebacks = if (info.deload) emptySet() else comebacksOn(date),
                capStages = capStages,
                oneFoot = profile.oneFootOn(date),
            )
            else -> null
        }
    }
}
