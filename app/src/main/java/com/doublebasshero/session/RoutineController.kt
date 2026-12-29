package com.doublebasshero.session

import android.content.Context
import android.os.SystemClock
import com.doublebasshero.audio.Metronome
import com.doublebasshero.audio.Speaker
import com.doublebasshero.data.ProfileEntity
import com.doublebasshero.data.Repository
import com.doublebasshero.engine.RestRoutine
import com.doublebasshero.engine.RestRoutines
import com.doublebasshero.engine.RoutinePhase
import com.doublebasshero.engine.RoutineState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.LocalDate

data class LiveRoutine(
    val date: LocalDate,
    val runner: RoutineState,
    /** In the current step, pauses excluded. */
    val elapsedMs: Long = 0,
    val paused: Boolean = false,
) {
    val secondsLeft: Long get() = runner.step?.durationMs?.let { (it - elapsedMs + 999) / 1000 }?.coerceAtLeast(0) ?: 0
}

/**
 * Runs the rest-day routine (§3.15) with the screen on: no foreground service, it isn't a session.
 * If the phone puts the app to sleep, the clock pauses instead of running through the exercises.
 */
class RoutineController(
    private val context: Context,
    private val repo: Repository,
    private val scope: CoroutineScope,
    private val prefs: () -> ProfileEntity?,
) {
    private val _state = MutableStateFlow<LiveRoutine?>(null)
    val state: StateFlow<LiveRoutine?> = _state

    private val audio = Metronome()
    private val speaker by lazy { Speaker(context) }
    private var ticker: Job? = null
    private var lastTick = 0L

    fun start(routine: RestRoutine, target: List<Int>, plankSec: Int, date: LocalDate) {
        if (_state.value != null) return
        _state.value = LiveRoutine(date, RoutineState(routine, target, plankSec))
        audio.start()
        announce()
        lastTick = SystemClock.elapsedRealtime()
        ticker?.cancel()
        ticker = scope.launch {
            while (isActive) {
                tick()
                // Also moves the figure of the guided exercises.
                delay(33)
            }
        }
    }

    private fun say(text: String) {
        if (prefs()?.voicePrompts != false) speaker.say(text)
    }

    private fun announce() {
        val r = _state.value?.runner ?: return
        val step = r.step ?: return say("Routine done.")
        say(
            when (step.phase) {
                RoutinePhase.READY -> "Get ready. ${step.exercise.title}."
                RoutinePhase.REST -> "Rest. Next: ${step.exercise.title}."
                RoutinePhase.WORK -> step.exercise.title + (if (r.isPushUps) ". ${r.target[step.round - 1]} reps." else if (r.isPlank) ". ${r.plankSec} seconds." else ".")
            },
        )
    }

    private fun tick() {
        val now = SystemClock.elapsedRealtime()
        val delta = now - lastTick
        lastTick = now
        val s = _state.value ?: return
        val step = s.runner.step ?: return
        if (s.paused) return
        if (delta > MAX_GAP_MS) {
            _state.value = s.copy(paused = true)
            return
        }
        val elapsed = s.elapsedMs + delta
        val duration = step.durationMs
        if (duration != null && elapsed >= duration) {
            next(skip = false)
            return
        }
        if (RestRoutines.onSecondSide(step, elapsed) && !RestRoutines.onSecondSide(step, s.elapsedMs)) {
            audio.chime()
            say("Switch sides.")
        }
        val cadence = step.exercise.cadence
        if (step.phase == RoutinePhase.WORK && cadence != null && cadence.beatsBy(elapsed) > cadence.beatsBy(s.elapsedMs)) {
            cadence.beatAt(elapsed)?.let {
                audio.cue(it.effort)
                say(it.cue)
            }
        }
        _state.value = s.copy(elapsedMs = elapsed)
    }

    private fun next(skip: Boolean, heldSec: Int? = null) {
        val s = _state.value ?: return
        if (s.runner.finished) return
        val r = RestRoutines.advance(s.runner, skip, heldSec)
        _state.value = s.copy(runner = r, elapsedMs = 0, paused = false)
        audio.chime()
        announce()
        if (r.finished) {
            stop()
            save()
        }
    }

    /** Push-ups finished: counts the target reps. */
    fun done() = next(skip = false)

    fun skip() = next(skip = true)

    /** The plank gave out before its time: counts the seconds held. */
    fun stopPlank() {
        val s = _state.value ?: return
        if (s.runner.isPlank) next(skip = false, heldSec = (s.elapsedMs / 1000).toInt())
    }

    fun correctPlank(round: Int, sec: Int) {
        val s = _state.value ?: return
        _state.value = s.copy(runner = RestRoutines.correctPlank(s.runner, round, sec))
        if (s.runner.finished) save()
    }

    fun correct(round: Int, reps: Int) {
        val s = _state.value ?: return
        _state.value = s.copy(runner = RestRoutines.correct(s.runner, round, reps))
        if (s.runner.finished) save()
    }

    fun setPaused(paused: Boolean) {
        val s = _state.value ?: return
        if (!s.runner.finished) _state.value = s.copy(paused = paused)
    }

    private fun save() {
        val s = _state.value ?: return
        scope.launch { repo.saveRestRoutine(s.date, s.runner.routine, s.runner.pushUpLog, s.runner.plankLog) }
    }

    /** Stops the routine; [count]: it still counts as done (from the end of the first round). */
    fun leave(count: Boolean) {
        if (count && _state.value?.runner?.canCount == true) save()
        dismiss()
    }

    fun dismiss() {
        stop()
        _state.value = null
    }

    private fun stop() {
        ticker?.cancel()
        ticker = null
        // Let the last chime ring out before the audio stream closes.
        scope.launch {
            delay(600)
            if (ticker == null) audio.stop()
        }
    }

    private companion object {
        const val MAX_GAP_MS = 3000L
    }
}
