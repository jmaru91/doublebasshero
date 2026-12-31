package com.handhero.session

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.handhero.audio.Metronome
import com.handhero.audio.Speaker
import com.handhero.data.LiveSnapshot
import com.handhero.data.Store
import com.handhero.engine.Block
import com.handhero.engine.BlockResult
import com.handhero.engine.ClickTrack
import com.handhero.engine.Cues
import com.handhero.engine.Rating
import com.handhero.engine.SessionPlan
import com.handhero.engine.Sticks
import com.handhero.engine.TestItem
import com.handhero.engine.TestRun
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.LocalDate

/** READY waits for a tap. CHANGE counts down to the next block. ASK waits for a test's answer. */
enum class Phase { READY, PLAY, CHANGE, ASK, DONE }

data class LiveSession(
    val date: LocalDate,
    /** One of the two: a session, or the test. */
    val plan: SessionPlan? = null,
    val test: TestRun? = null,
    val block: Block,
    val index: Int = 0,
    val phase: Phase = Phase.READY,
    val paused: Boolean = false,
    val countingIn: Boolean = false,
    /** In the block while playing (count-in excluded), in the pause during a change. */
    val elapsedMs: Long = 0,
    val results: Map<Int, BlockResult> = emptyMap(),
    /** "I got tense", chosen before the rating. */
    val tense: Boolean = false,
    /** The pause is over but the block still waits for its rating. */
    val held: Boolean = false,
    val blocksDone: Int = 0,
    val pain: Boolean = false,
) {
    val next: Block? get() = plan?.blocks?.getOrNull(index + 1)
    val changeMs: Long get() = (plan?.changeSeconds(index + 1) ?: 0) * 1000L
    val needsRating: Boolean get() = phase == Phase.CHANGE && block.rated && results[index] == null
    val leftMs: Long get() = ((if (phase == Phase.CHANGE) changeMs else block.millis) - elapsedMs).coerceAtLeast(0)
    val cueIndex: Int get() = block.cues.indexOfLast { it.atSec * 1000L <= elapsedMs }

    /** Of the whole session, by time. */
    val fraction: Float get() {
        val p = plan ?: return 0f
        val before = p.blocks.take(if (phase == Phase.CHANGE) index + 1 else index).sumOf { it.millis }
        val here = if (phase == Phase.PLAY) elapsedMs else 0
        return ((before + here).toFloat() / p.blocks.sumOf { it.millis }).coerceIn(0f, 1f)
    }
}

/** Runs a session or the test: clock, metronome, voice, and a snapshot after every block. */
class SessionController(private val context: Context, private val store: Store, private val scope: CoroutineScope) {
    private val _state = MutableStateFlow<LiveSession?>(null)
    val state: StateFlow<LiveSession?> = _state

    val metronome = Metronome()
    private val speaker by lazy { Speaker(context) }
    private var ticker: Job? = null

    /** elapsedRealtime at which the current phase's clock reads zero. */
    private var zero = 0L
    private var announcedSegment = -1
    private var announcedCue = -1
    private var track: ClickTrack? = null

    val running: Boolean get() = _state.value.let { it != null && it.phase != Phase.DONE }

    fun start(plan: SessionPlan, date: LocalDate) {
        if (running) return
        begin(LiveSession(date, plan = plan, block = plan.blocks.first()))
        persist()
    }

    fun resume(s: LiveSnapshot) {
        if (running || s.index !in s.plan.blocks.indices) return
        begin(LiveSession(LocalDate.ofEpochDay(s.date), plan = s.plan, block = s.plan.blocks[s.index], index = s.index, results = s.results, blocksDone = s.index))
    }

    fun startTest(date: LocalDate) {
        if (running) return
        val t = TestRun()
        begin(LiveSession(date, test = t, block = t.block()!!))
    }

    private fun begin(s: LiveSession) {
        _state.value = s
        metronome.muted = false
        metronome.start()
        speaker // warms up the voice before it is needed
        ContextCompat.startForegroundService(context, Intent(context, SessionService::class.java))
        ticker?.cancel()
        ticker = scope.launch {
            while (isActive) {
                tick()
                delay(40)
            }
        }
    }

    private fun persist() {
        val s = _state.value ?: return
        val plan = s.plan ?: return
        // After a finished block, a restart goes on with the next one.
        val at = if (s.phase == Phase.CHANGE) s.index + 1 else s.index
        store.update { it.copy(live = LiveSnapshot(plan, at, s.results, s.date.toEpochDay())) }
    }

    // ---------- playing ----------

    private fun play() {
        val s = _state.value ?: return
        val b = s.block
        announcedSegment = 0
        announcedCue = -1
        startClock(b, 0)
        _state.value = s.copy(phase = Phase.PLAY, paused = false, countingIn = b.hasClick, elapsedMs = 0, tense = false, held = false)
        if (b.hasClick) say("${b.title}. ${b.bpm}.")
    }

    /** Starts the click at [fromBeat] after a count-in, or just the clock at [elapsed] for a free block. */
    private fun startClock(b: Block, fromBeat: Int, elapsed: Long = 0) {
        val now = SystemClock.elapsedRealtime()
        if (b.hasClick) {
            track = ClickTrack(b.segments, b.bpm, 48_000, 0)
            val wait = metronome.play(b.segments, b.bpm, SessionPlan.COUNT_IN_BEATS, fromBeat, store.now.subdivisions)
            zero = now + wait - fromBeat * 60_000L / b.bpm
        } else {
            track = null
            metronome.silence()
            zero = now - elapsed
        }
    }

    private fun tick() {
        val s = _state.value ?: return
        if (s.paused) return
        val now = SystemClock.elapsedRealtime()
        when (s.phase) {
            Phase.PLAY -> {
                val elapsed = now - zero
                val from = s.elapsedMs
                if (elapsed < from && s.block.hasClick) return // still counting in
                if (elapsed >= s.block.millis) return blockDone()
                cue(s, elapsed)
                _state.value = s.copy(elapsedMs = elapsed.coerceAtLeast(0), countingIn = false)
            }
            Phase.CHANGE -> {
                val elapsed = now - zero
                val over = elapsed >= s.changeMs
                if (over && !s.needsRating) return next()
                if (over && !s.held) say("Rate the last one.")
                _state.value = s.copy(elapsedMs = elapsed, held = over)
            }
            else -> Unit
        }
    }

    /** Names the change a moment before it comes; reads the instructions of a block without a click. */
    private fun cue(s: LiveSession, elapsed: Long) {
        val b = s.block
        val t = track
        if (t == null) {
            val i = b.cues.indexOfLast { it.atSec * 1000L <= elapsed }
            if (i <= announcedCue) return
            announcedCue = i
            if (i > 0) metronome.chime()
            say("${b.cues[i].title}. ${b.cues[i].text}")
            return
        }
        val beat = elapsed * b.bpm / 60_000.0
        val pos = t.position((beat * t.framesPerBeat).toLong()) ?: return
        if (pos.segment < announcedSegment) return
        val seg = b.segments[pos.segment]
        val following = b.segments.getOrNull(pos.segment + 1) ?: return
        if (seg.beats - pos.beatInSegment > Cues.leadBeats(b.bpm)) return
        announcedSegment = pos.segment + 1
        Cues.change(seg, following)?.let { say(it) }
    }

    private fun blockDone() {
        val s = _state.value ?: return
        metronome.silence()
        metronome.chime()
        if (s.test != null) {
            _state.value = s.copy(phase = Phase.ASK, countingIn = false)
            say(if (s.test.item == TestItem.STAMINA) "Done. How was it?" else "Clean and relaxed?")
            return
        }
        val done = s.index + 1
        if (s.next == null) {
            _state.value = s.copy(blocksDone = done)
            return finish(pain = false)
        }
        zero = SystemClock.elapsedRealtime()
        _state.value = s.copy(phase = Phase.CHANGE, elapsedMs = 0, countingIn = false, blocksDone = done, tense = false, held = false)
        persist()
        val n = s.next!!
        val gear = if (n.gear != s.block.gear && n.gear.sticks != Sticks.NONE) " ${n.gear.title.replace("·", ",")}." else ""
        say("Next: ${n.title}.$gear" + if (s.block.rated) " Rate the last one." else "")
    }

    private fun next() {
        val s = _state.value ?: return
        val n = s.next ?: return
        _state.value = s.copy(index = s.index + 1, block = n)
        play()
        persist()
    }

    private fun say(text: String) {
        if (store.now.voice && !metronome.muted) speaker.say(text)
    }

    // ---------- what the player can do ----------

    /** The big button: start, or go on without waiting for the pause to end. */
    fun ready() {
        val s = _state.value ?: return
        when {
            s.phase == Phase.READY -> play()
            s.phase == Phase.CHANGE && !s.needsRating -> next()
        }
    }

    /** One press on the headphones. */
    fun primary() {
        val s = _state.value ?: return
        if (s.phase == Phase.PLAY) togglePause() else ready()
    }

    /** Ends the current block now, or goes on without a rating. */
    fun skip() {
        val s = _state.value ?: return
        when (s.phase) {
            Phase.PLAY -> blockDone()
            Phase.CHANGE -> next()
            Phase.READY -> play()
            else -> Unit
        }
    }

    fun togglePause() {
        val s = _state.value ?: return
        if (s.phase != Phase.PLAY && s.phase != Phase.CHANGE) return
        if (!s.paused) {
            if (s.phase == Phase.PLAY) metronome.silence()
            _state.value = s.copy(paused = true, countingIn = false)
            return
        }
        if (s.phase == Phase.CHANGE || !s.block.hasClick) {
            zero = SystemClock.elapsedRealtime() - s.elapsedMs
            _state.value = s.copy(paused = false)
            return
        }
        // Back to the start of the bar, with a count-in.
        val fromBeat = (s.elapsedMs * s.block.bpm / 60_000 / 4 * 4).toInt()
        startClock(s.block, fromBeat)
        announcedSegment = 0
        _state.value = s.copy(paused = false, countingIn = true, elapsedMs = fromBeat * 60_000L / s.block.bpm)
    }

    fun setTense(on: Boolean) {
        val s = _state.value ?: return
        val r = s.results[s.index]
        _state.value = s.copy(tense = on, results = if (r != null) s.results + (s.index to r.copy(tense = on)) else s.results)
        persist()
    }

    /** Rates the block just played, or answers the test. */
    fun rate(rating: Rating) {
        val s = _state.value ?: return
        val t = s.test
        if (t != null) {
            if (s.phase != Phase.ASK) return
            answer(if (t.item == TestItem.STAMINA) t.rateStamina(rating) else t.answer(rating == Rating.CLEAN))
            return
        }
        if (s.phase != Phase.CHANGE || !s.block.rated) return
        _state.value = s.copy(results = s.results + (s.index to BlockResult(rating, s.tense)))
        persist()
    }

    private fun answer(t: TestRun) {
        val s = _state.value ?: return
        val b = t.block()
        if (b == null) {
            stopAudio()
            t.result()?.let { store.addTest(it, s.date) }
            _state.value = s.copy(test = t, phase = Phase.DONE)
            return
        }
        // Same test, new tempo: straight on. New test: wait for the player.
        val same = t.item == s.test?.item
        _state.value = s.copy(test = t, block = b, phase = Phase.READY, elapsedMs = 0)
        if (same) play() else say("Next: ${b.title}.")
    }

    fun setMuted(muted: Boolean) {
        metronome.muted = muted
    }

    /** Stops here and keeps what was played. With [pain] no tempo goes up. */
    fun finish(pain: Boolean) {
        val s = _state.value ?: return
        stopAudio()
        val plan = s.plan
        if (plan == null) {
            _state.value = null
            return
        }
        store.finish(plan, s.results, s.blocksDone, pain, s.date)
        _state.value = s.copy(phase = Phase.DONE, pain = pain)
    }

    fun discard() {
        stopAudio()
        _state.value = null
        store.update { it.copy(live = null) }
    }

    private fun stopAudio() {
        ticker?.cancel()
        ticker = null
        metronome.stop()
    }

    /** The summary has been read. */
    fun dismiss() {
        if (!running) _state.value = null
    }
}
