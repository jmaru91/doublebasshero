package com.handhero.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Process
import com.handhero.engine.ClickKind
import com.handhero.engine.ClickTrack
import com.handhero.engine.Position
import com.handhero.engine.Segment
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Sample-accurate metronome on one continuous AudioTrack stream, from Double Bass Hero.
 *
 * Quarter notes, with the highest click where the playing changes, a lower one on every
 * other bar, and optional soft subdivisions. [ClickTrack] says where each click falls.
 * Silence keeps flowing between blocks, so timing never drifts and the service stays
 * alive with the screen off.
 */
class Metronome {
    private val sampleRate = AudioTrack.getNativeOutputSampleRate(AudioManager.STREAM_MUSIC).takeIf { it > 0 } ?: 48000
    private val chunk = 256

    private val accentHigh = tone(1600.0, 0.07, 1.0)
    private val accentLow = tone(1250.0, 0.07, 1.0)
    private val beat = tone(1000.0, 0.06, 0.8)
    private val countIn = tone(800.0, 0.06, 0.75)
    private val soft = tone(620.0, 0.025, 0.22)
    private val chime = concat(tone(880.0, 0.12, 0.6), tone(1320.0, 0.18, 0.6))

    /** Frames written so far; the beat grid is expressed in these frames. */
    @Volatile private var writtenFrames = 0L

    private class Grid(val startFrame: Long, val track: ClickTrack)

    @Volatile private var grid: Grid? = null
    @Volatile var muted = false
    @Volatile private var running = false
    private var thread: Thread? = null
    private var track: AudioTrack? = null

    private class Voice(val samples: FloatArray, var pos: Int)
    private val pendingSounds = ArrayList<FloatArray>()
    private val voices = ArrayList<Voice>()

    fun start() {
        if (running) return
        val minBuf = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val t = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(maxOf(minBuf, chunk * 2 * 4))
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .build()
        track = t
        writtenFrames = 0
        running = true
        t.play()
        thread = Thread({ loop(t) }, "metronome").apply {
            priority = Thread.MAX_PRIORITY
            start()
        }
    }

    fun stop() {
        running = false
        thread?.join(500)
        thread = null
        track?.run { runCatching { stop() }; release() }
        track = null
        grid = null
    }

    /**
     * Starts [segments] at [bpm] a few milliseconds from now, from [fromBeat], after
     * [countInBeats]. Returns the delay in ms until the first beat, so the caller can
     * start its own timer in sync.
     */
    fun play(segments: List<Segment>, bpm: Int, countInBeats: Int, fromBeat: Int, subdivisions: Boolean): Long {
        val c = ClickTrack(segments, bpm, sampleRate, countInBeats, fromBeat, subdivisions)
        val lead = (sampleRate * 0.12).toLong()
        grid = Grid(writtenFrames + lead, c)
        return ((lead + countInBeats * c.framesPerBeat) * 1000 / sampleRate).toLong()
    }

    /** Stops clicking; silence keeps streaming. */
    fun silence() {
        grid = null
    }

    fun chime() = enqueue(chime)

    private fun enqueue(s: FloatArray) {
        if (muted) return
        synchronized(pendingSounds) { pendingSounds += s }
    }

    /** Where playback is, or null while counting in or idle. Uses the playback head, so it matches what is heard. */
    fun position(): Position? {
        val g = grid ?: return null
        val t = track ?: return null
        val played = (t.playbackHeadPosition.toLong() and 0xffffffffL)
        return g.track.position(played - g.startFrame)
    }

    private fun loop(t: AudioTrack) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        val mix = FloatArray(chunk)
        val out = ShortArray(chunk)
        while (running) {
            java.util.Arrays.fill(mix, 0f)
            val base = writtenFrames
            synchronized(pendingSounds) {
                pendingSounds.forEach { voices += Voice(it, 0) }
                pendingSounds.clear()
            }
            val g = grid
            if (g != null && !muted) {
                val from = base - g.startFrame
                if (from + chunk > 0) for (c in g.track.clicks(maxOf(0L, from), from + chunk)) {
                    voices += Voice(sound(c.kind), -(c.frame - from).toInt())
                }
            }
            val it = voices.iterator()
            while (it.hasNext()) {
                val v = it.next()
                for (i in 0 until chunk) {
                    val p = v.pos + i
                    if (p >= 0 && p < v.samples.size) mix[i] += v.samples[p]
                }
                v.pos += chunk
                if (v.pos >= v.samples.size) it.remove()
            }
            for (i in 0 until chunk) out[i] = (limit(mix[i]) * Short.MAX_VALUE).toInt().toShort()
            t.write(out, 0, chunk)
            writtenFrames = base + chunk
        }
    }

    private fun sound(kind: ClickKind): FloatArray = when (kind) {
        ClickKind.COUNT_IN -> countIn
        ClickKind.CHANGE -> accentHigh
        ClickKind.BAR -> accentLow
        ClickKind.BEAT -> beat
        ClickKind.SUBDIVISION -> soft
    }

    /**
     * A click: a softly saturated sine (close to a square wave) that fades out.
     * Same peak as a pure sine but much more energy and brightness, so it stays
     * audible over the pad.
     */
    private fun tone(freq: Double, seconds: Double, gain: Double): FloatArray {
        val n = (sampleRate * seconds).toInt()
        val norm = tanh(DRIVE)
        return FloatArray(n) { i ->
            val t = i.toDouble() / sampleRate
            val attack = (i / (sampleRate * 0.002)).coerceAtMost(1.0)
            (tanh(DRIVE * sin(2 * PI * freq * t)) / norm * gain * attack * exp(-t * 3.0 / seconds)).toFloat()
        }
    }

    /** Soft limiter: overlapping sounds (a click under a chime) don't clip harshly. */
    private fun limit(x: Float): Float {
        val a = kotlin.math.abs(x)
        if (a <= 0.9f) return x
        return kotlin.math.sign(x) * (0.9f + 0.1f * tanh((a - 0.9) / 0.1).toFloat())
    }

    private companion object {
        const val DRIVE = 3.0
    }

    private fun concat(a: FloatArray, b: FloatArray): FloatArray = a + FloatArray((sampleRate * 0.03).toInt()) + b
}
