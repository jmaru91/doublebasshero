package com.doublebasshero.session

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.doublebasshero.audio.Metronome
import com.doublebasshero.audio.Speaker
import com.doublebasshero.data.ProfileEntity
import com.doublebasshero.data.Repository
import com.doublebasshero.data.SessionEntity
import com.doublebasshero.data.SessionStatus
import com.doublebasshero.data.encodeComebacks
import com.doublebasshero.data.encodeRunner
import com.doublebasshero.data.encodeSets
import com.doublebasshero.data.epoch
import com.doublebasshero.engine.DayType
import com.doublebasshero.engine.Foot
import com.doublebasshero.engine.FormRating
import com.doublebasshero.engine.RestKind
import com.doublebasshero.engine.Rests
import com.doublebasshero.engine.RunnerState
import com.doublebasshero.engine.SessionPlan
import com.doublebasshero.engine.SessionRunner
import com.doublebasshero.engine.Step
import com.doublebasshero.engine.Warmup
import com.doublebasshero.engine.WarmupKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.LocalDate

enum class Outcome { COMPLETE, PARTIAL, BENCHMARK }

data class LiveSession(
    val sessionId: Long,
    val date: LocalDate,
    val runner: RunnerState,
    /** Placement test (onboarding / retest): not saved to history. */
    val placement: Boolean,
    val startedAt: Long,
    val paused: Boolean = false,
    /** Elapsed ms in the current step (timed steps: after the count-in; rests: since the rest began, pauses excluded). */
    val elapsedMs: Long = 0,
    val countingIn: Boolean = false,
    /** Sit-down: Ready was tapped, the warm-up goes on after a short countdown. */
    val sitReady: Boolean = false,
    /** A rest whose time is up still waits for the rating (or the test's answer). */
    val held: Boolean = false,
    /** Where in the step the metronome's pattern last started: 0, or the moment of the last resume. */
    val patternFromMs: Long = 0,
    /** Speed, one foot at a time: who plays the first burst after the last resume; null = the set's first foot. */
    val patternFoot: Foot? = null,
    val outcome: Outcome? = null,
    val tick: Long = 0,
) {
    val step: Step? get() = runner.step
    val stepSeconds: Int get() = step?.let { SessionRunner.hintSeconds(runner.plan, it) } ?: 0

    /** The clock can be paused: while playing, and during a rest that counts down. */
    val pausable: Boolean get() = step?.let { SessionRunner.isTimed(it) } == true || SessionRunner.autoStarts(runner)

    /** Seconds left on a counting-down rest or the sit-down countdown. */
    val secondsLeft: Long get() = when {
        step is Step.SitDown -> Rests.SIT_DOWN_COUNTDOWN_SEC - elapsedMs / 1000
        else -> stepSeconds - elapsedMs / 1000
    }.coerceAtLeast(0)

    /** The foot that plays now in a one-foot set; null when both play. */
    val foot: Foot? get() = SessionRunner.foot(runner, elapsedMs, patternFromMs, patternFoot)

    /** Exact length of a timed step (warm-up: whole passes of the pattern). */
    val stepMillis: Long get() = step?.let { SessionRunner.stepMillis(runner.plan, it) } ?: 0
}

/**
 * Runs a session: steps on the clock, metronome, voice and cues, and a
 * crash-safe snapshot in the database after every step change.
 */
class SessionController(
    private val context: Context,
    private val repo: Repository,
    private val scope: CoroutineScope,
    private val prefs: () -> ProfileEntity?,
) {
    private val _state = MutableStateFlow<LiveSession?>(null)
    val state: StateFlow<LiveSession?> = _state

    val metronome = Metronome()
    private val speaker by lazy { Speaker(context) }
    private var ticker: Job? = null

    /** Wall-clock (elapsedRealtime) when the current step's timer started, adjusted for pauses. */
    private var stepStart = 0L

    /** The last foot named by the voice in this set. */
    private var announcedFoot: Foot? = null

    private val voice get() = prefs()?.voicePrompts != false

    fun start(plan: SessionPlan, date: LocalDate, placement: Boolean = false) {
        if (_state.value?.outcome == null && _state.value != null) return
        val runner = SessionRunner.start(plan)
        val now = System.currentTimeMillis()
        _state.value = LiveSession(0, date, runner, placement, now)
        scope.launch {
            if (!placement) {
                val id = repo.saveInProgress(entity(runner, date, now, 0))
                _state.value = _state.value?.copy(sessionId = id)
            }
        }
        launchService()
    }

    /** Continues an interrupted session; [rewarm] plays the warm-up first. */
    fun resume(saved: SessionEntity, runner: RunnerState, rewarm: Boolean) {
        val r = SessionRunner.resume(runner, rewarm)
        _state.value = LiveSession(saved.id, LocalDate.ofEpochDay(saved.date), r, false, saved.startedAt)
        persist()
        launchService()
    }

    /** Audio first, then the first step's clock, then the ticker that reads it. */
    private fun launchService() {
        metronome.muted = false
        metronome.start()
        enterStep(announce = true)
        ContextCompat.startForegroundService(context, Intent(context, SessionService::class.java))
        ticker?.cancel()
        ticker = scope.launch {
            while (isActive) {
                tick()
                delay(50)
            }
        }
    }

    private fun entity(r: RunnerState, date: LocalDate, startedAt: Long, id: Long, status: String = SessionStatus.IN_PROGRESS) = SessionEntity(
        id = id,
        date = date.epoch(),
        slot = r.plan.slot.name,
        dayType = r.plan.dayType.name,
        level = r.plan.level,
        deload = r.plan.deload,
        status = status,
        startedAt = startedAt,
        updatedAt = System.currentTimeMillis(),
        setsJson = encodeSets(r.sets),
        snapshot = if (status == SessionStatus.IN_PROGRESS) encodeRunner(r) else null,
        comeback = encodeComebacks(SessionRunner.comebackResults(r)),
        oneFoot = r.plan.oneFoot,
    )

    private fun persist() {
        val s = _state.value ?: return
        if (s.placement || s.sessionId == 0L || s.outcome != null) return
        val e = entity(s.runner, s.date, s.startedAt, s.sessionId)
        scope.launch { repo.saveInProgress(e) }
    }

    private fun enterStep(announce: Boolean) {
        val s = _state.value ?: return
        val step = s.step
        if (step == null) {
            finish(partial = false)
            return
        }
        if (SessionRunner.isTimed(step)) {
            val countIn = when (step) {
                is Step.Work, is Step.BenchmarkTest, is Step.ComebackTest -> 4
                is Step.Warmup -> 4 // 4 count-in clicks before every exercise, so you switch pattern cleanly
                else -> 0
            }
            val delayMs = metronome.play(SessionRunner.bpm(s.runner), SessionRunner.pattern(s.runner), countIn)
            stepStart = SystemClock.elapsedRealtime() + delayMs
            _state.value = s.copy(elapsedMs = 0, countingIn = countIn > 0, sitReady = false, held = false, paused = false, patternFromMs = 0, patternFoot = null)
        } else {
            metronome.silence()
            stepStart = SystemClock.elapsedRealtime()
            _state.value = s.copy(elapsedMs = 0, countingIn = false, sitReady = false, held = false, paused = false)
        }
        announcedFoot = SessionRunner.foot(s.runner, 0)
        if (announce) announce(step, s.runner)
    }

    /** One-foot sets: names the foot when it is time to change (a chime with the voice off). */
    private fun cueFoot(s: LiveSession, elapsed: Long) {
        val foot = SessionRunner.footToAnnounce(s.runner, elapsed, s.patternFromMs, s.patternFoot) ?: return
        if (foot == announcedFoot) return
        announcedFoot = foot
        if (voice) speakerSay("${foot.title}.")
        else if (s.runner.plan.dayType != DayType.SPEED) metronome.chime()
    }

    private fun announce(step: Step, r: RunnerState) {
        if (!voice) return
        speakerSay(
            when (step) {
                is Step.Warmup -> (if (step.rewarm) "Re-warm-up. " else "") + r.plan.warmup[step.index].let { ex ->
                    if (ex.kind == WarmupKind.SQUATS) "${ex.title}. ${Warmup.SQUAT_REPS} reps." else "${ex.title}. ${r.plan.warmupBpm(step.index)}."
                }
                is Step.SitDown -> Warmup.sitDownTitle(r.plan.floorWarmup) + "."
                is Step.WarmupRest -> "Rest."
                is Step.Work -> "${step.exercise.title}. Set ${step.set} of ${step.of}. ${SessionRunner.bpm(r, step)}." +
                    if (r.plan.oneFoot) SessionRunner.foot(r, 0)?.let { " ${it.title} first." } ?: " Both feet." else ""
                is Step.BenchmarkTest -> step.exercise?.let { "Boss fight. ${it.title}. Four minutes at ${step.bpm}." } ?: "Benchmark. Four minutes at ${step.bpm}."
                is Step.ComebackTest -> "Comeback test. ${step.exercise.title}. Four minutes at ${step.bpm}."
                is Step.Rest -> when (step.kind) {
                    RestKind.SHORT -> "Rest."
                    RestKind.LONG, RestKind.SWITCH_EXERCISE -> "Long rest."
                    RestKind.FINAL -> "Done. Rate your last set."
                }
            },
        )
    }

    private fun speakerSay(text: String) {
        if (metronome.muted) return
        speaker.say(text)
    }

    private fun tick() {
        val s = _state.value ?: return
        if (s.outcome != null || s.paused) return
        val step = s.step ?: return
        val now = SystemClock.elapsedRealtime()
        val elapsed = (now - stepStart).coerceAtLeast(0)
        if (SessionRunner.isTimed(step)) {
            val counting = now < stepStart
            if (!counting && elapsed >= s.stepMillis) {
                advance()
                return
            }
            if (!counting) cueFoot(s, elapsed)
            _state.value = s.copy(elapsedMs = if (counting) 0 else elapsed, countingIn = counting, tick = s.tick + 1)
        } else if (step is Step.SitDown) {
            if (s.sitReady && elapsed >= Rests.SIT_DOWN_COUNTDOWN_SEC * 1000L) {
                advance()
                return
            }
            _state.value = s.copy(elapsedMs = elapsed, tick = s.tick + 1)
        } else {
            // A rest runs out and the next set starts on its own, once the set is rated (§3.6).
            if (SessionRunner.restOver(s.runner, elapsed)) {
                advance()
                return
            }
            val held = SessionRunner.autoStarts(s.runner) && elapsed >= s.stepSeconds * 1000L
            if (held && !s.held && voice) speakerSay(if ((step as? Step.Rest)?.test == true) "Clean for all four minutes?" else "Rate your set.")
            _state.value = s.copy(elapsedMs = elapsed, held = held, tick = s.tick + 1)
        }
    }

    // ---------- user actions ----------

    fun advance() {
        val s = _state.value ?: return
        if (s.outcome != null) return
        val step = s.step
        // A rest that asks for the set's rating, or a test's "Clean for all 4 minutes?", waits for the answer.
        if (SessionRunner.waitsForAnswer(s.runner)) return
        val finishedWork = step is Step.Work || step is Step.BenchmarkTest || step is Step.ComebackTest
        val r = SessionRunner.advance(s.runner)
        _state.value = s.copy(runner = r)
        if (finishedWork) metronome.chime()
        persist()
        enterStep(announce = true)
    }

    /** Ready: on the sit-down the first tap starts its countdown; anywhere else, go on now. */
    fun ready() {
        val s = _state.value ?: return
        if (s.outcome == null && s.step is Step.SitDown && !s.sitReady) {
            stepStart = SystemClock.elapsedRealtime()
            _state.value = s.copy(sitReady = true, elapsedMs = 0)
            return
        }
        advance()
    }

    /** Headset single press: pause-resume while playing or during a counting-down rest, otherwise Ready. */
    fun primary() {
        val s = _state.value ?: return
        if (s.pausable) togglePause() else ready()
    }

    fun togglePause() {
        val s = _state.value ?: return
        val step = s.step ?: return
        if (!s.pausable) return
        if (!SessionRunner.isTimed(step)) {
            // A rest: freezes the countdown; resuming picks it up where it stopped.
            if (s.paused) stepStart = SystemClock.elapsedRealtime() - s.elapsedMs
            _state.value = s.copy(paused = !s.paused)
            return
        }
        if (s.paused) {
            val delayMs = metronome.play(SessionRunner.bpm(s.runner), SessionRunner.pattern(s.runner), 4)
            stepStart = SystemClock.elapsedRealtime() + delayMs - s.elapsedMs
            _state.value = s.copy(
                paused = false, countingIn = true, patternFromMs = s.elapsedMs,
                patternFoot = SessionRunner.footOnResume(s.runner, s.elapsedMs, s.patternFromMs, s.patternFoot),
            )
        } else {
            metronome.silence()
            _state.value = s.copy(paused = true)
        }
    }

    fun rate(rating: FormRating) {
        val s = _state.value ?: return
        // After a 4:00 test (also from the lock screen): Clean = "yes, clean for all 4 minutes".
        if ((s.step as? Step.Rest)?.test == true) return answerTest(rating == FormRating.CLEAN)
        _state.value = s.copy(runner = SessionRunner.rate(s.runner, rating))
        persist()
    }

    /** "Clean for all 4 minutes?" after a boss-fight or comeback test. */
    fun answerTest(passed: Boolean) {
        val s = _state.value ?: return
        _state.value = s.copy(runner = SessionRunner.answerTest(s.runner, passed))
        persist()
    }

    fun setMuted(muted: Boolean) {
        metronome.muted = muted
        _state.value = _state.value?.copy(tick = (_state.value?.tick ?: 0) + 1)
    }

    /** Pauses the clock while the close dialog is open. */
    fun pauseForDialog() {
        val s = _state.value ?: return
        if (s.pausable && !s.paused) togglePause()
    }

    fun endAndSave() = finish(partial = true)

    fun discard() {
        val s = _state.value ?: return
        stopAudio()
        _state.value = null
        if (s.sessionId != 0L) scope.launch { repo.deleteSession(s.sessionId) }
    }

    private fun finish(partial: Boolean) {
        val s = _state.value ?: return
        stopAudio()
        if (s.runner.plan.isBenchmark) {
            _state.value = s.copy(outcome = Outcome.BENCHMARK)
            if (s.sessionId != 0L) scope.launch { repo.deleteSession(s.sessionId) }
            return
        }
        _state.value = s.copy(outcome = if (partial) Outcome.PARTIAL else Outcome.COMPLETE)
        if (s.placement) return
        val status = if (partial) SessionStatus.PARTIAL else SessionStatus.COMPLETE
        scope.launch {
            if (partial && s.runner.setsDone == 0) repo.deleteSession(s.sessionId)
            else repo.saveInProgress(entity(s.runner, s.date, s.startedAt, s.sessionId, status))
            repo.applyComebacks(SessionRunner.comebackResults(s.runner))
        }
    }

    private fun stopAudio() {
        ticker?.cancel()
        ticker = null
        metronome.stop()
    }

    /** The summary or result screen is done with the finished session. */
    fun dismiss() {
        _state.value = null
    }
}
