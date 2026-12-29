package com.doublebasshero.data

import com.doublebasshero.engine.CapRules
import com.doublebasshero.engine.Cycle
import com.doublebasshero.engine.DayType
import com.doublebasshero.engine.Exercise
import com.doublebasshero.engine.ExerciseResult
import com.doublebasshero.engine.Levels
import com.doublebasshero.engine.NotificationDay
import com.doublebasshero.engine.NotificationPrefs
import com.doublebasshero.engine.NotificationType
import com.doublebasshero.engine.Planks
import com.doublebasshero.engine.PushUps
import com.doublebasshero.engine.Ramp
import com.doublebasshero.engine.RestRoutine
import com.doublebasshero.engine.RestRoutines
import com.doublebasshero.engine.RoutineOffer
import com.doublebasshero.engine.RoutineRules
import com.doublebasshero.engine.Profile
import com.doublebasshero.engine.Recommendation
import com.doublebasshero.engine.RunnerState
import com.doublebasshero.engine.SavedSession
import com.doublebasshero.engine.SessionBuilder
import com.doublebasshero.engine.SessionPlan
import com.doublebasshero.engine.SessionResult
import com.doublebasshero.engine.SetResult
import com.doublebasshero.engine.StartKey
import com.doublebasshero.engine.StepBacks
import com.doublebasshero.engine.FormRating
import com.doublebasshero.engine.TrainingCalendar
import com.doublebasshero.engine.WeekOverrides
import com.doublebasshero.engine.WeeklyReview
import com.doublebasshero.engine.dayIndex
import com.doublebasshero.engine.weekStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.LocalTime

val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

private val setsSerializer = MapSerializer(Exercise.serializer(), ListSerializer(SetResult.serializer()))

fun encodeSets(sets: Map<Exercise, List<SetResult>>): String = json.encodeToString(setsSerializer, sets)
fun decodeSets(s: String): Map<Exercise, List<SetResult>> = runCatching { json.decodeFromString(setsSerializer, s) }.getOrDefault(emptyMap())
fun encodeRunner(r: RunnerState): String = json.encodeToString(RunnerState.serializer(), r)
fun decodeRunner(s: String): RunnerState? = runCatching { json.decodeFromString(RunnerState.serializer(), s) }.getOrNull()

/** Comeback test results on a session row: "FLOOR_HEEL_DOWN:1" passed, ":0" not passed. */
fun encodeComebacks(results: Map<Exercise, Boolean>): String = results.entries.joinToString(",") { (ex, ok) -> "${ex.name}:${if (ok) 1 else 0}" }

fun LocalDate.epoch(): Long = toEpochDay()
fun day(epoch: Long): LocalDate = LocalDate.ofEpochDay(epoch)

internal fun csvDays(s: String): Set<LocalDate> = s.split(',').filter { it.isNotBlank() }.map { day(it.toLong()) }.toSet()
private fun Set<LocalDate>.csv(): String = joinToString(",") { it.epoch().toString() }

fun ProfileEntity.toProfile() = Profile(
    trueBpm = trueBpm,
    restDays = setOf(restDay1, restDay2),
    programStart = day(programStart),
    cycleStart = day(cycleStart),
    benchmarkUnlocked = benchmarkUnlocked,
    prioritizeWeak = prioritizeWeak,
    noPedals = noPedals,
    noPedalsUntil = noPedalsUntil.takeIf { it >= 0 }?.let { day(it) },
    stepBacks = StepBacks.decode(stepBacks),
    oneFoot = oneFoot,
    movedDeload = movedDeload.takeIf { it >= 0 }?.let { day(it) },
    deloadRest = deloadRest,
    restWeeks = csvDays(restWeeks),
)

/** Stores [cycle] as the current one. */
fun ProfileEntity.withCycle(cycle: Cycle) = copy(cycleStart = cycle.start.epoch(), movedDeload = cycle.movedDeload?.epoch() ?: -1)

fun ProfileEntity.notificationPrefs() = NotificationPrefs(
    reminderTimes = reminderMinutes.split(',').map { LocalTime.of(it.trim().toInt() / 60, it.trim().toInt() % 60) },
    missedTime = LocalTime.of(missedMinutes / 60, missedMinutes % 60),
    enabled = NotificationType.entries.toSet() - disabledNotifications.split(',').mapNotNull { n -> NotificationType.entries.firstOrNull { it.name == n } }.toSet(),
    voicePrompts = voicePrompts,
)

fun SessionEntity.toResult() = SessionResult(
    date = day(date),
    dayType = DayType.valueOf(dayType),
    level = level,
    deload = deload,
    partial = status == SessionStatus.PARTIAL,
    exercises = decodeSets(setsJson).map { (ex, sets) -> ExerciseResult(ex, sets) },
    oneFoot = oneFoot,
)

fun SessionEntity.toSaved() = SavedSession(DayType.valueOf(slot), toResult())

/** Everything the screens need, recomputed whenever the database changes. */
data class AppData(
    val today: LocalDate,
    val profile: ProfileEntity,
    val calendar: TrainingCalendar,
    val startBpms: Map<StartKey, Int>,
    /** Cap stages (§3.9b), stored next to the start BPMs. */
    val capStages: Map<StartKey, Int>,
    val sessions: List<SessionEntity>,
    val inProgress: SessionEntity?,
    val override: WeekOverrideEntity?,
    val levelEvents: List<LevelEventEntity>,
    /** Rest-day routines done (§3.15), oldest first. */
    val restRoutines: List<RestRoutineEntity>,
) {
    val level get() = calendar.level

    fun routineOn(date: LocalDate): RestRoutineEntity? = restRoutines.firstOrNull { it.date == date.epoch() }

    fun routineOf(done: RestRoutineEntity): RestRoutine = RestRoutine.entries.firstOrNull { it.name == done.routine } ?: RestRoutine.A

    val nextRoutine: RestRoutine get() = RestRoutines.next(restRoutines.size)

    /** Push-ups per round for the next routine. */
    val pushUpTarget: List<Int> get() = PushUps.target(restRoutines.map { PushUps.decode(it.pushUps) })

    /** Seconds of plank per round for the next routine that has it. */
    val plankTarget: Int get() = Planks.target(restRoutines.map { PushUps.decode(it.plank) })

    /** Estimated length of the next routine on [date]. */
    fun routineMinutes(date: LocalDate): Int = RestRoutines.minutes(nextRoutine, pushUpsOn(date).isNotEmpty(), plankTarget)

    /** The same as [pushUpTarget], or empty the day after push-ups: they need a day of rest. */
    fun pushUpsOn(date: LocalDate): List<Int> = if (routineOn(date.minusDays(1))?.pushUps.isNullOrEmpty()) pushUpTarget else emptyList()

    /** How the full-body routine is offered on [date] (§3.15). [justFinished]: its session is over but maybe not stored yet. */
    fun routineOffer(date: LocalDate, justFinished: Boolean = false): RoutineOffer {
        val info = calendar.day(date)
        val done = justFinished || info.session?.result?.let { !it.partial && it.dayType != DayType.BENCHMARK } == true
        return RoutineRules(profile.routineRestDays, profile.routineAfterWorkouts)
            .offer(info.offersRoutine, done, routineOn(date) != null, routineOn(date.minusDays(1)) != null)
    }

    /** Recommendations for the ended week waiting for review, or null. */
    val review: Pair<LocalDate, List<Recommendation>>? by lazy {
        if (profile.pendingReviewWeek < 0) return@lazy null
        val week = day(profile.pendingReviewWeek)
        week to WeeklyReview.recommend(level, profile.trueBpm, startBpms, calendar.sessionsIn(week), calendar.profile.stepBacks, capStages)
    }

    fun sessionOn(date: LocalDate): SessionEntity? = sessions.lastOrNull { it.date == date.epoch() }

    /** The session planned for [date], with today's start BPMs and cap stages. */
    fun session(date: LocalDate): SessionPlan? = calendar.buildSession(date, startBpms, capStages)
}

@OptIn(ExperimentalCoroutinesApi::class)
class Repository(private val dao: TrainingDao) {
    private val todayFlow = MutableStateFlow(LocalDate.now())
    val today: StateFlow<LocalDate> = todayFlow

    /** Call on resume and around midnight. */
    fun refreshToday() {
        todayFlow.value = LocalDate.now()
    }

    val data: Flow<AppData?> = todayFlow.flatMapLatest { today ->
        combine(
            dao.profile(),
            dao.sessions(),
            dao.startBpms(),
            dao.override(today.weekStart().epoch()),
            combine(dao.inProgress(), dao.levelEvents(), dao.restRoutines()) { a, b, c -> Triple(a, b, c) },
        ) { profile, sessions, starts, override, (inProgress, events, routines) ->
            if (profile == null || !profile.onboarded) return@combine null
            buildData(today, profile, sessions, starts, override, inProgress, events, routines)
        }
    }

    val profileFlow: Flow<ProfileEntity?> = dao.profile()

    private fun buildData(
        today: LocalDate,
        profile: ProfileEntity,
        sessions: List<SessionEntity>,
        starts: List<StartBpmEntity>,
        override: WeekOverrideEntity?,
        inProgress: SessionEntity?,
        events: List<LevelEventEntity>,
        routines: List<RestRoutineEntity>,
    ): AppData {
        val ov = override?.let {
            WeekOverrides(
                weekStart = day(it.weekStart),
                skipped = csvDays(it.skipped),
                unavailable = csvDays(it.unavailable),
                makeupAccepted = when (it.makeup) { 1 -> true; 0 -> false; else -> null },
                makeupDays = csvDays(it.makeupDays).ifEmpty { null },
            )
        }
        val calendar = TrainingCalendar(today, profile.toProfile(), sessions.map { it.toSaved() }, ov)
        val startMap = starts.associate { StartKey(Exercise.valueOf(it.exercise), DayType.valueOf(it.dayType)) to it.bpm }
        val stageMap = starts.associate { StartKey(Exercise.valueOf(it.exercise), DayType.valueOf(it.dayType)) to it.capStage }
        return AppData(today, profile, calendar, startMap, stageMap, sessions, inProgress, override, events, routines)
    }

    suspend fun snapshot(): AppData? {
        val profile = dao.profileNow() ?: return null
        if (!profile.onboarded) return null
        val today = LocalDate.now()
        return buildData(
            today, profile, dao.sessionsNow(), dao.startBpmsNow(),
            dao.overrideNow(today.weekStart().epoch()), dao.inProgressNow(), emptyList(), dao.restRoutinesNow(),
        )
    }

    suspend fun profileNow(): ProfileEntity = dao.profileNow() ?: ProfileEntity()

    suspend fun updateProfile(f: (ProfileEntity) -> ProfileEntity) = dao.saveProfile(f(profileNow()))

    // ---------- onboarding, retest, level up ----------

    suspend fun completeOnboarding(trueBpm: Int, restDays: Set<Int>, reminderMinutes: List<Int>) {
        val today = LocalDate.now()
        val (a, b) = restDays.sorted()
        dao.clearStartBpms()
        updateProfile {
            it.copy(
                onboarded = true, trueBpm = trueBpm, restDay1 = a, restDay2 = b,
                programStart = today.epoch(), cycleStart = today.weekStart().epoch(), movedDeload = -1,
                lastProcessedWeek = today.weekStart().minusWeeks(1).epoch(), pendingReviewWeek = -1,
                benchmarkUnlocked = false, reminderMinutes = reminderMinutes.joinToString(","), startRule = 3,
            )
        }
    }

    /** New placement: level, start BPMs and cycle reset; history kept. */
    suspend fun retest(trueBpm: Int) {
        val today = LocalDate.now()
        dao.clearStartBpms()
        updateProfile {
            it.copy(
                trueBpm = trueBpm, cycleStart = today.weekStart().epoch(), movedDeload = -1, benchmarkUnlocked = false,
                pendingReviewWeek = -1, lastProcessedWeek = today.weekStart().minusWeeks(1).epoch(), startRule = 3,
                stepBacks = "",
            )
        }
    }

    /** [results]: the boss fight's answers per exercise played, saved as one set each (Clean or Broken). */
    suspend fun benchmarkResult(
        date: LocalDate,
        passed: Boolean,
        bpm: Int,
        slot: DayType,
        startedAt: Long,
        results: Map<Exercise, Boolean> = emptyMap(),
    ) {
        val p = profileNow()
        val before = Levels.forTrueBpm(p.trueBpm)
        dao.saveSession(
            SessionEntity(
                date = date.epoch(), slot = slot.name, dayType = DayType.BENCHMARK.name, level = before.number,
                deload = false, status = SessionStatus.COMPLETE, startedAt = startedAt, updatedAt = System.currentTimeMillis(),
                benchmarkBpm = bpm, benchmarkPassed = passed,
                setsJson = encodeSets(results.mapValues { (_, ok) -> listOf(SetResult(bpm, if (ok) FormRating.CLEAN else FormRating.BROKEN)) }),
            ),
        )
        if (passed) {
            val after = Levels.forTrueBpm(bpm)
            dao.addLevelEvent(LevelEventEntity(date = date.epoch(), fromLevel = before.number, toLevel = after.number, trueBpm = bpm))
            dao.clearStartBpms()
            dao.saveProfile(p.copy(trueBpm = bpm, benchmarkUnlocked = false, stepBacks = ""))
        } else {
            dao.saveProfile(p.copy(benchmarkUnlocked = false))
        }
    }

    // ---------- step back (§3.11c) ----------

    /** Moves [ex] back one level on its own: its start BPMs drop to that level's minimum; tests lock again. */
    suspend fun stepBack(ex: Exercise, today: LocalDate = LocalDate.now()) {
        val p = profileNow()
        val level = Levels.forTrueBpm(p.trueBpm)
        val stepBacks = StepBacks.stepBack(level, ex, StepBacks.decode(p.stepBacks), today)
        dao.saveStartBpms(StepBacks.startBpmsAfterStepBack(level, ex, stepBacks).map { (k, v) -> StartBpmEntity(k.exercise.name, k.dayType.name, v) })
        dao.saveProfile(p.copy(stepBacks = StepBacks.encode(stepBacks), benchmarkUnlocked = false))
    }

    /** Comeback tests just played: passed → up one level, starting at the test's BPM; not passed (or unanswered) → locks again. */
    suspend fun applyComebacks(results: Map<Exercise, Boolean>) {
        if (results.isEmpty()) return
        val p = profileNow()
        val level = Levels.forTrueBpm(p.trueBpm)
        val stepBacks = results.entries.fold(StepBacks.decode(p.stepBacks)) { sb, (ex, ok) -> StepBacks.afterComeback(ex, ok, sb) }
        val starts = results.filterValues { it }.keys.flatMap { ex -> StepBacks.startBpmsAfterComeback(level, ex, stepBacks).entries }
        dao.saveStartBpms(starts.map { (k, v) -> StartBpmEntity(k.exercise.name, k.dayType.name, v) })
        dao.saveProfile(p.copy(stepBacks = StepBacks.encode(stepBacks)))
    }

    // ---------- sessions ----------

    suspend fun saveInProgress(entity: SessionEntity): Long = dao.saveSession(entity)

    suspend fun deleteSession(id: Long) = dao.deleteSession(id)

    suspend fun inProgressNow(): SessionEntity? = dao.inProgressNow()

    suspend fun setNotice(text: String) = updateProfile { it.copy(notice = text) }

    // ---------- rest-day routine (§3.15) ----------

    suspend fun saveRestRoutine(date: LocalDate, routine: RestRoutine, pushUps: List<Int>, plank: List<Int>) =
        dao.saveRestRoutine(RestRoutineEntity(date.epoch(), routine.name, PushUps.encode(pushUps), PushUps.encode(plank)))

    // ---------- backup ----------

    suspend fun createBackup(): Backup = Backups.create(dao, LocalDate.now())

    /** Replaces everything, then catches up with the weeks that passed since the backup. */
    suspend fun restore(b: Backup) {
        dao.restore(b)
        rollover()
    }

    // ---------- this week ----------

    private suspend fun editOverride(today: LocalDate, f: (WeekOverrideEntity) -> WeekOverrideEntity) {
        val ws = today.weekStart().epoch()
        dao.saveOverride(f(dao.overrideNow(ws) ?: WeekOverrideEntity(ws)))
    }

    suspend fun skipDay(date: LocalDate) = editOverride(date) {
        it.copy(skipped = (csvDays(it.skipped) + date).csv(), makeup = -1)
    }

    /** Undo a skip tapped by mistake; any make-up suggestion is re-planned. */
    suspend fun unskipDay(date: LocalDate) = editOverride(date) {
        it.copy(skipped = (csvDays(it.skipped) - date).csv(), makeup = -1)
    }

    suspend fun toggleUnavailable(date: LocalDate) = editOverride(date) {
        val set = csvDays(it.unavailable)
        it.copy(unavailable = (if (date in set) set - date else set + date).csv(), makeup = -1)
    }

    /** The answer holds for [days] only: if other days are offered later, the user is asked again. */
    suspend fun setMakeup(today: LocalDate, accepted: Boolean, days: Set<LocalDate>) =
        editOverride(today) { it.copy(makeup = if (accepted) 1 else 0, makeupDays = days.csv()) }

    suspend fun resetWeek(today: LocalDate) = dao.saveOverride(WeekOverrideEntity(today.weekStart().epoch()))

    // ---------- week review and rollover ----------

    /**
     * Processes every week that ended since the last call: restarts the cycle
     * after a short hard week, records the deload weeks of full rest, queues the review of the latest real hard week,
     * and unlocks the benchmark when that week earned it.
     */
    suspend fun rollover(today: LocalDate = LocalDate.now()) {
        var p = dao.profileNow() ?: return
        if (!p.onboarded) return
        if (p.startRule < 2) {
            // Start BPMs used to sit 2 × (sets − 1) below the True BPM; they now start at it.
            // Shift saved values by the same amount, keeping any week-review adjustments.
            val level = Levels.forTrueBpm(p.trueBpm)
            val offset = 2 * (level.setsPerExercise - 1) // the old rule's +2 per set
            dao.saveStartBpms(dao.startBpmsNow().map { it.copy(bpm = (it.bpm + offset).coerceAtMost(level.cap)) })
            p = p.copy(startRule = 2)
            dao.saveProfile(p)
        }
        if (p.noPedals && p.noPedalsUntil >= 0 && today.epoch() >= p.noPedalsUntil) {
            // Back with pedals: the mode switched itself off.
            p = p.copy(noPedals = false, noPedalsUntil = -1, oneFoot = false)
            dao.saveProfile(p)
        }
        val current = today.weekStart()
        var week = day(p.lastProcessedWeek).plusWeeks(1)
        if (week >= current) return
        val sessions = dao.sessionsNow().map { it.toResult() }
        var cycle = p.toProfile().cycle
        var restWeeks = csvDays(p.restWeeks)
        var pending = p.pendingReviewWeek
        var unlocked = p.benchmarkUnlocked
        var stepBacks = StepBacks.decode(p.stepBacks)
        val level = Levels.forTrueBpm(p.trueBpm)
        while (week < current) {
            val inWeek = sessions.filter { it.date >= week && it.date < week.plusWeeks(1) && it.date >= day(p.programStart) }
            val count = inWeek.count { it.dayType.isTraining }
            pending = if (cycle.reviewApplies(week, count)) week.epoch() else -1
            if (cycle.isDeload(week)) {
                if (p.deloadRest) restWeeks = restWeeks + week
            } else {
                if (CapRules.benchmarkUnlocked(level, inWeek, stepBacks)) unlocked = true
                stepBacks = stepBacks.mapValues { (ex, sb) ->
                    if (CapRules.comebackUnlocked(level, ex, stepBacks, inWeek)) sb.copy(comebackUnlocked = true) else sb
                }
            }
            cycle = cycle.rollover(week, count)
            week = week.plusWeeks(1)
        }
        dao.saveProfile(
            p.withCycle(cycle).copy(
                pendingReviewWeek = pending, benchmarkUnlocked = unlocked, restWeeks = restWeeks.csv(),
                lastProcessedWeek = current.minusWeeks(1).epoch(), stepBacks = StepBacks.encode(stepBacks),
            ),
        )
    }

    suspend fun acceptReview(chosen: Map<StartKey, Int>) {
        val data = snapshot() ?: return
        val (_, recs) = data.review ?: return
        val stepBacks = data.calendar.profile.stepBacks
        val cap = { ex: Exercise -> StepBacks.cap(data.level, ex, stepBacks) }
        val applied = WeeklyReview.apply(data.startBpms, recs, cap, chosen)
        val stages = WeeklyReview.stages(recs, applied, cap)
        dao.saveStartBpms(applied.map { (k, v) -> StartBpmEntity(k.exercise.name, k.dayType.name, v, stages[k] ?: data.capStages[k] ?: 0) })
        updateProfile { it.copy(pendingReviewWeek = -1) }
    }

    // ---------- notifications ----------

    fun notificationDay(data: AppData, date: LocalDate): NotificationDay {
        val info = data.calendar.day(date)
        val plan = data.session(date)
        val isFirstDay = date.dayIndex() == 0
        val deloadStarts = isFirstDay && data.calendar.isDeload(date)
        val cycleStarts = isFirstDay && !deloadStarts && info.cycleWeek == 1 && date > data.calendar.profile.programStart
        return NotificationDay(
            date = date,
            type = if (info.inProgram) info.type else DayType.REST,
            estimatedMinutes = plan?.let { (SessionBuilder.estimatedDurationSec(it) + 30) / 60 } ?: 0,
            pedalStartBpm = plan?.exercises?.firstOrNull { it.exercise == Exercise.PEDAL_NORMAL }?.startBpm,
            noPedals = info.noPedals,
            sessionDone = info.session != null || data.sessionOn(date) != null,
            weekReviewPending = date == data.today && data.review != null,
            reviewChanges = data.review?.second?.count { it.delta != 0 } ?: 0,
            benchmarkJustUnlockedFor = if (date == data.today && data.review != null) data.calendar.benchmarkDay else null,
            deloadStarts = deloadStarts,
            cycleStarts = cycleStarts,
            deloadRest = info.restWeek,
            hardWeeks = data.calendar.profile.cycle.hardWeeks(date),
            routineMinutes = if (data.routineOffer(date) == RoutineOffer.SUGGESTED) data.routineMinutes(date) else null,
        )
    }
}
