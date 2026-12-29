package com.doublebasshero.ui

import android.app.Application
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.BatteryManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.doublebasshero.app
import com.doublebasshero.data.AppData
import com.doublebasshero.data.Backup
import com.doublebasshero.data.BackupException
import com.doublebasshero.data.Backups
import com.doublebasshero.data.SessionStatus
import com.doublebasshero.data.decodeRunner
import com.doublebasshero.data.epoch
import com.doublebasshero.engine.BatteryRule
import com.doublebasshero.engine.DayType
import com.doublebasshero.engine.Levels
import com.doublebasshero.engine.ResumeAction
import com.doublebasshero.engine.ResumePolicy
import com.doublebasshero.engine.Retest
import com.doublebasshero.engine.RoutineOffer
import com.doublebasshero.engine.SessionBuilder
import com.doublebasshero.engine.SessionRunner
import com.doublebasshero.engine.StartKey
import com.doublebasshero.engine.WeekPlanner
import com.doublebasshero.engine.weekStart
import com.doublebasshero.notify.Reminders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId

sealed interface Screen {
    data object Onboarding : Screen
    data object Today : Screen
    data object Calendar : Screen
    data object Progress : Screen
    data object Levels : Screen
    data object Settings : Screen
    data object Guide : Screen
    data object Review : Screen
    data object EditWeek : Screen
    data object Player : Screen
    data object Routine : Screen
    data class LevelUp(val from: Int, val to: Int) : Screen
}

data class OnboardingState(
    val step: Int = 0,
    val trueBpm: Int = 100,
    /** Older pick first; a new pick replaces it. */
    val restDays: List<Int> = listOf(3, 6),
    val reminderMinutes: List<Int> = List(7) { 1080 },
    val message: String = "",
    /** Redoing the placement from the level map (only step 1 is shown). */
    val retest: Boolean = false,
    val retestCap: Int = 0,
    val verifiedBpm: Int? = null,
)

/** A start that waits for the low-battery warning. */
data class BatteryWarning(val percent: Int, val minutes: Int, val action: () -> Unit)

/** An in-progress session found after the app was killed or the phone died. */
data class Interrupted(val sessionId: Long, val action: ResumeAction, val minutesAgo: Long, val title: String, val setsDone: Int)

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val ctx = application
    private val repo = ctx.app.repository
    val controller = ctx.app.controller
    val routine = ctx.app.routine

    val data: StateFlow<AppData?> = repo.data.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val profile = ctx.app.profile
    val live = controller.state

    val screen = MutableStateFlow<Screen>(Screen.Today)
    val onboarding = MutableStateFlow(OnboardingState())
    val selectedDay = MutableStateFlow(LocalDate.now())
    val calendarMonth = MutableStateFlow(YearMonth.now())
    val calendarDay = MutableStateFlow(LocalDate.now())
    val batteryWarning = MutableStateFlow<BatteryWarning?>(null)
    val reviewPicks = MutableStateFlow<Map<StartKey, Int>>(emptyMap())
    val flash = MutableStateFlow("")
    val confirmRetest = MutableStateFlow(false)
    /** Exercise waiting for the step-back confirmation (§3.11c). */
    val confirmStepBack = MutableStateFlow<com.doublebasshero.engine.Exercise?>(null)
    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready

    init {
        viewModelScope.launch {
            val p = repo.profileNow()
            if (!p.onboarded) screen.value = Screen.Onboarding
            repo.rollover()
            handleInterrupted()
            _ready.value = true
        }
    }

    fun onResume() {
        repo.refreshToday()
        selectedDay.value = selectedDay.value.coerceAtLeast(LocalDate.now().minusDays(6))
        viewModelScope.launch {
            repo.rollover()
            handleInterrupted()
        }
        Reminders.reschedule(ctx)
    }

    fun go(s: Screen) {
        flash.value = ""
        backupMessage.value = ""
        screen.value = s
    }

    // ---------- interrupted sessions ----------

    val interrupted = MutableStateFlow<Interrupted?>(null)

    /** Applies the resume rules to an in-progress session left behind by a dead phone or a killed app. */
    private suspend fun handleInterrupted() {
        if (controller.state.value != null) return
        val e = repo.inProgressNow() ?: run { interrupted.value = null; return }
        val runner = decodeRunner(e.snapshot ?: "") ?: run { repo.deleteSession(e.id); return }
        val at = LocalDateTime.ofInstant(Instant.ofEpochMilli(e.updatedAt), ZoneId.systemDefault())
        val now = LocalDateTime.now()
        when (val action = ResumePolicy.decide(runner.plan, at, now)) {
            ResumeAction.SAVE_PARTIAL -> {
                if (runner.setsDone == 0) repo.deleteSession(e.id)
                else repo.saveInProgress(e.copy(status = SessionStatus.PARTIAL, snapshot = null))
                repo.applyComebacks(SessionRunner.comebackResults(runner))
                if (runner.setsDone > 0) {
                    repo.setNotice("${e.date.let { LocalDate.ofEpochDay(it).dayOfWeek.name.lowercase().replaceFirstChar { c -> c.uppercase() } }}'s session was interrupted: ${runner.setsDone} of ${runner.setsTotal} sets saved as a partial session.")
                }
                interrupted.value = null
            }
            ResumeAction.DROP_BENCHMARK -> {
                repo.deleteSession(e.id)
                repo.setNotice("The benchmark was interrupted, so it doesn't count. It stays available on the next fresh day.")
                interrupted.value = null
            }
            else -> {
                val step = runner.step
                val title = when (step) {
                    is com.doublebasshero.engine.Step.Work -> "${step.exercise.title}, set ${step.set}/${step.of}"
                    is com.doublebasshero.engine.Step.Warmup, is com.doublebasshero.engine.Step.SitDown, is com.doublebasshero.engine.Step.WarmupRest -> "the warm-up"
                    is com.doublebasshero.engine.Step.ComebackTest -> "the ${step.exercise.title} comeback test"
                    else -> "a rest"
                }
                interrupted.value = Interrupted(e.id, action, java.time.Duration.between(at, now).toMinutes(), title, runner.setsDone)
            }
        }
    }

    fun resumeInterrupted() = guardBattery(30) {
        viewModelScope.launch {
            val it = interrupted.value ?: return@launch
            val e = repo.inProgressNow() ?: return@launch
            val runner = decodeRunner(e.snapshot ?: "") ?: return@launch
            interrupted.value = null
            controller.resume(e, runner, rewarm = it.action == ResumeAction.REWARM_THEN_RESUME)
            screen.value = Screen.Player
        }
    }

    fun saveInterrupted() = viewModelScope.launch {
        val e = repo.inProgressNow() ?: return@launch
        val runner = decodeRunner(e.snapshot ?: "")
        if (runner == null || runner.setsDone == 0) repo.deleteSession(e.id)
        else repo.saveInProgress(e.copy(status = SessionStatus.PARTIAL, snapshot = null))
        runner?.let { repo.applyComebacks(SessionRunner.comebackResults(it)) }
        interrupted.value = null
    }

    fun discardInterrupted() = viewModelScope.launch {
        interrupted.value?.let { repo.deleteSession(it.sessionId) }
        interrupted.value = null
    }

    fun clearNotice() = viewModelScope.launch { repo.setNotice("") }

    // ---------- battery ----------

    private fun battery(): Pair<Int, Boolean> {
        val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return 100 to true
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 100)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        return level * 100 / scale to plugged
    }

    private fun guardBattery(minutes: Int, action: () -> Unit) {
        val (pct, charging) = battery()
        if (BatteryRule.warn(pct, charging)) batteryWarning.value = BatteryWarning(pct, minutes, action)
        else action()
    }

    fun batteryContinue() {
        val w = batteryWarning.value ?: return
        batteryWarning.value = null
        w.action()
    }

    // ---------- sessions ----------

    fun startDay(date: LocalDate) {
        val d = data.value ?: return
        val plan = d.session(date) ?: return
        guardBattery((SessionBuilder.estimatedDurationSec(plan) + 30) / 60) {
            controller.start(plan, date)
            screen.value = Screen.Player
        }
    }

    fun skipToday() = viewModelScope.launch {
        repo.skipDay(LocalDate.now())
        Reminders.cancelPosted(ctx)
        Reminders.reschedule(ctx)
    }

    fun unskipToday() = viewModelScope.launch {
        repo.unskipDay(LocalDate.now())
        Reminders.reschedule(ctx)
    }

    fun benchmarkResult(passed: Boolean) = viewModelScope.launch {
        val s = live.value ?: return@launch
        val plan = s.runner.plan
        val bpm = plan.benchmarkBpm ?: return@launch
        controller.dismiss()
        if (s.placement) {
            val o = onboarding.value
            onboarding.value = if (passed) {
                o.copy(trueBpm = bpm, verifiedBpm = bpm, message = "Test passed: True BPM $bpm confirmed.")
            } else {
                val lower = (bpm - 10).coerceAtLeast(40)
                o.copy(trueBpm = lower, message = "No problem: try again at $lower BPM.")
            }
            screen.value = Screen.Onboarding
            return@launch
        }
        val before = Levels.forTrueBpm(profile.value?.trueBpm ?: bpm).number
        repo.benchmarkResult(s.date, passed, bpm, plan.slot, s.startedAt, s.runner.tests)
        Reminders.reschedule(ctx)
        if (passed) {
            screen.value = Screen.LevelUp(before, Levels.forTrueBpm(bpm).number)
        } else {
            screen.value = Screen.Levels
            flash.value = "Boss fight lost. It locks again until every exercise is back at the cap on Endurance days."
        }
    }

    fun finishSummary() {
        controller.dismiss()
        screen.value = Screen.Today
        Reminders.reschedule(ctx)
    }

    // ---------- rest-day routine (§3.15) ----------

    /** From Today, or from the rest-day reminder. */
    fun startRoutine() {
        val d = data.value ?: return
        val offer = d.routineOffer(d.today)
        if (live.value != null || (offer != RoutineOffer.SUGGESTED && offer != RoutineOffer.RECOVERY)) return
        routine.start(d.nextRoutine, d.pushUpsOn(d.today), d.plankTarget, d.today)
    }

    /** From the summary of a session, on that session's day (it may have ended after midnight). */
    fun startRoutineAfter(date: LocalDate) {
        val d = data.value ?: return
        finishSummary()
        if (d.routineOn(date) == null) routine.start(d.nextRoutine, d.pushUpsOn(date), d.plankTarget, date)
    }

    /** [count]: stopped early, but it counts as done. A finished routine is already saved. */
    fun leaveRoutine(count: Boolean) {
        routine.leave(count)
        screen.value = Screen.Today
        Reminders.cancelPosted(ctx)
        Reminders.reschedule(ctx)
    }

    // ---------- onboarding / retest ----------

    fun updateOnboarding(f: (OnboardingState) -> OnboardingState) {
        onboarding.value = f(onboarding.value)
    }

    fun placementTest() {
        val o = onboarding.value
        val level = Levels.forTrueBpm(o.trueBpm)
        controller.start(SessionBuilder.benchmark(level, o.trueBpm, o.trueBpm, placement = true), LocalDate.now(), placement = true)
        screen.value = Screen.Player
    }

    fun finishOnboarding() = viewModelScope.launch {
        val o = onboarding.value
        if (o.retest) {
            if (!Retest.accepts(o.trueBpm, Levels.forTrueBpm(o.retestCap), o.verifiedBpm)) {
                onboarding.value = o.copy(message = "Above ${o.retestCap} you have to pass the test in the app. Tap \"Take the test now\".")
                return@launch
            }
            repo.retest(o.trueBpm)
        } else {
            repo.completeOnboarding(o.trueBpm, o.restDays.toSet(), o.reminderMinutes)
        }
        onboarding.value = OnboardingState()
        selectedDay.value = LocalDate.now()
        screen.value = Screen.Today
        Reminders.reschedule(ctx)
    }

    fun startRetest() {
        val p = profile.value ?: return
        confirmRetest.value = false
        onboarding.value = OnboardingState(step = 1, trueBpm = p.trueBpm, retest = true, retestCap = Levels.forTrueBpm(p.trueBpm).cap)
        screen.value = Screen.Onboarding
    }

    fun recommendedWeek(rest: Set<Int>) = WeekPlanner.recommend(rest)

    /** Moves one exercise back a level on its own; the boss fight and its comeback test lock again. */
    fun stepBack(ex: com.doublebasshero.engine.Exercise) {
        // Only from the open confirmation: a double tap must not step back twice.
        if (confirmStepBack.value != ex) return
        confirmStepBack.value = null
        viewModelScope.launch {
            repo.stepBack(ex)
            Reminders.reschedule(ctx)
        }
    }

    // ---------- week ----------

    fun acceptReview() = viewModelScope.launch {
        repo.acceptReview(reviewPicks.value)
        reviewPicks.value = emptyMap()
        screen.value = Screen.Today
        Reminders.reschedule(ctx)
    }

    fun setMakeup(accepted: Boolean) = viewModelScope.launch {
        val d = data.value ?: return@launch
        val ws = d.today.weekStart()
        repo.setMakeup(d.today, accepted, d.calendar.currentWeek.makeupCandidates.map { ws.plusDays(it.toLong()) }.toSet())
    }
    fun toggleUnavailable(date: LocalDate) = viewModelScope.launch { repo.toggleUnavailable(date); Reminders.reschedule(ctx) }
    fun resetWeek() = viewModelScope.launch { repo.resetWeek(LocalDate.now()); Reminders.reschedule(ctx) }

    // ---------- settings ----------

    fun updateSettings(f: (com.doublebasshero.data.ProfileEntity) -> com.doublebasshero.data.ProfileEntity) = viewModelScope.launch {
        repo.updateProfile(f)
        Reminders.reschedule(ctx)
    }

    // ---------- backup ----------

    /** What the last export or import did, shown next to the buttons. */
    val backupMessage = MutableStateFlow("")

    /** A file read and checked, waiting for the confirmation. */
    val pendingBackup = MutableStateFlow<Backup?>(null)

    fun exportBackup(uri: Uri) = viewModelScope.launch {
        backupMessage.value = try {
            val b = repo.createBackup()
            withContext(Dispatchers.IO) {
                // "wt": an older, longer file with the same name must not leave its tail behind.
                val out = ctx.contentResolver.openOutputStream(uri, "wt") ?: throw BackupException("The file can't be written.")
                out.use { it.write(Backups.encode(b).toByteArray()) }
            }
            "Saved: ${b.sessions.size} session${if (b.sessions.size == 1) "" else "s"}, True BPM ${b.profile.trueBpm}."
        } catch (e: BackupException) {
            e.message.orEmpty()
        } catch (e: java.io.IOException) {
            "The backup wasn't saved. Try another folder."
        } catch (e: SecurityException) {
            "The backup wasn't saved. Try another folder."
        }
    }

    fun readBackup(uri: Uri) = viewModelScope.launch {
        backupMessage.value = ""
        try {
            pendingBackup.value = withContext(Dispatchers.IO) {
                val input = ctx.contentResolver.openInputStream(uri) ?: throw BackupException("The file can't be read.")
                Backups.decode(input.use { it.readBytes() }.decodeToString())
            }
        } catch (e: BackupException) {
            backupMessage.value = e.message.orEmpty()
        } catch (e: java.io.IOException) {
            backupMessage.value = "The file can't be read."
        } catch (e: SecurityException) {
            backupMessage.value = "The file can't be read."
        }
    }

    fun restoreBackup() {
        val b = pendingBackup.value ?: return
        pendingBackup.value = null
        // Never under a running session: it would write into the restored history.
        if (live.value != null || routine.state.value != null) return
        viewModelScope.launch {
            repo.restore(b)
            interrupted.value = null
            reviewPicks.value = emptyMap()
            onboarding.value = OnboardingState()
            selectedDay.value = LocalDate.now()
            calendarDay.value = LocalDate.now()
            backupMessage.value = "Backup of ${b.date.label()} restored."
            screen.value = Screen.Today
            Reminders.cancelPosted(ctx)
            Reminders.reschedule(ctx)
        }
    }

    fun handleIntent(intent: Intent?) {
        val action = intent?.action
        if (action != Reminders.ACTION_START && action != Reminders.ACTION_REVIEW) return
        // Once: Android hands the same intent back if it recreates the activity.
        intent.action = Intent.ACTION_MAIN
        viewModelScope.launch {
            // Opened by the notification, the app is still loading.
            val d = data.filterNotNull().first()
            when {
                action == Reminders.ACTION_REVIEW -> screen.value = Screen.Review
                controller.state.value != null || routine.state.value != null -> Unit
                d.calendar.day(LocalDate.now()).offersRoutine -> startRoutine()
                else -> startDay(LocalDate.now())
            }
        }
    }

    val today: LocalDate get() = data.value?.today ?: LocalDate.now()

    fun isPast(date: LocalDate) = date.epoch() < today.epoch()
}
