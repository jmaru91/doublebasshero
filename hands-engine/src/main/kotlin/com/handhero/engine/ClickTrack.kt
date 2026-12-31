package com.handhero.engine

import kotlin.math.ceil

enum class ClickKind { COUNT_IN, CHANGE, BAR, BEAT, SUBDIVISION }

data class Click(val frame: Long, val kind: ClickKind)

data class Position(val segment: Int, val beatInSegment: Double) {
    fun stroke(s: Segment): Int = (beatInSegment * s.sub.perBeat + 1e-6).toInt()
}

/**
 * Where every click of a block falls, in audio frames from its start. The grid is computed
 * from the block's first beat each time, so rounding never adds up.
 */
class ClickTrack(val segments: List<Segment>, val bpm: Int, sampleRate: Int, val countIn: Int, val fromBeat: Int = 0, val subdivisions: Boolean = false) {
    val framesPerBeat: Double = sampleRate * 60.0 / bpm
    private val starts = IntArray(segments.size).also { a ->
        var at = 0
        segments.forEachIndexed { i, s -> a[i] = at; at += s.beats }
    }
    val totalBeats: Int = segments.sumOf { it.beats }

    private fun segmentAt(beat: Int): Int {
        val i = starts.binarySearch(beat)
        return if (i >= 0) i else -i - 2
    }

    /** Clicks with [from] ≤ frame < [to]. Beat 0 of the count-in is frame 0. */
    fun clicks(from: Long, to: Long): List<Click> {
        val out = ArrayList<Click>(4)
        var beat = maxOf(0L, ceil(from / framesPerBeat).toLong() - 1)
        while (beat * framesPerBeat < to) {
            val b = beat.toInt() - countIn + fromBeat
            if (beat < countIn) {
                frame(beat.toDouble()).let { if (it in from until to) out += Click(it, ClickKind.COUNT_IN) }
            } else if (b < totalBeats) {
                val s = segmentAt(b)
                val kind = if (starts[s] == b) ClickKind.CHANGE else if (b % 4 == 0) ClickKind.BAR else ClickKind.BEAT
                frame(beat.toDouble()).let { if (it in from until to) out += Click(it, kind) }
                if (subdivisions) for (k in 1 until segments[s].sub.perBeat) {
                    frame(beat + k.toDouble() / segments[s].sub.perBeat).let { if (it in from until to) out += Click(it, ClickKind.SUBDIVISION) }
                }
            } else break
            beat++
        }
        return out
    }

    private fun frame(beat: Double): Long = (beat * framesPerBeat).toLong()

    /** Null while counting in or after the end. */
    fun position(frame: Long): Position? {
        val b = frame / framesPerBeat - countIn + fromBeat
        if (frame < 0 || b < fromBeat || b >= totalBeats) return null
        val s = segmentAt(b.toInt())
        return Position(s, b - starts[s])
    }

    fun startBeat(segment: Int): Int = starts[segment]
}

/** What the voice says just before a change, naming only what changes. */
object Cues {
    /** Shorter stretches change too quickly to talk over. */
    private const val MIN_BEATS = 8

    fun change(from: Segment, to: Segment): String? {
        if (from.beats < MIN_BEATS || to.beats < MIN_BEATS) return null
        val parts = buildList {
            if (from.sticking != to.sticking) add(hand(to))
            if (from.sub != to.sub) add(to.sub.spoken)
            if (from.motion != to.motion) add(to.motion.spoken)
        }.filter { it.isNotEmpty() }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(", ")
    }

    private fun hand(s: Segment): String = when {
        s.sticking == "R" -> "right"
        s.sticking == "L" -> "left"
        s.sticking == "B" -> "together"
        s.sticking == "BR" -> "right eighths"
        s.sticking == "BL" -> "left eighths"
        s.sticking == "RL" || s.sticking == "LR" -> "both"
        s.sticking.length == 4 -> "doubles"
        else -> "paradiddle"
    }

    /** Beats before the change at which to start talking: about 1.4 seconds. */
    fun leadBeats(bpm: Int): Int = (1.4 * bpm / 60).toInt().coerceIn(2, 4)
}
