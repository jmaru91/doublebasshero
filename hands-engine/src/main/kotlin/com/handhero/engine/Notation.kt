package com.handhero.engine

/** A line of music: usually a bar; six beats when a short pattern lasts six. */
data class RowView(val start: Int, val beats: Int)

/** One quarter note of a row: its strokes, and whether the motion changes here. */
data class BeatView(val beat: Int, val segment: Segment, val firstStroke: Int, val motionChanges: Boolean) {
    val hands: String get() = (0 until segment.sub.perBeat).map { segment.handAt(firstStroke + it) }.joinToString("")
}

enum class Ink { STAFF, NOTE, RIGHT, LEFT, BOTH, LABEL }

/** What to draw, in dp from the row's top left corner. */
sealed interface Shape {
    data class Line(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val width: Float, val ink: Ink) : Shape
    /** [beat] and [stroke] in the bar, to light up the note being played. */
    data class Head(val x: Float, val y: Float, val w: Float, val h: Float, val beat: Int, val stroke: Int, val ink: Ink) : Shape
    data class Box(val x: Float, val y: Float, val w: Float, val h: Float) : Shape
    data class Text(val text: String, val x: Float, val y: Float, val size: Float, val ink: Ink, val centred: Boolean = true) : Shape
}

/**
 * A bar of a block as drum notation, the way the course writes it: snare in the third space,
 * stems up, beamed by quarter, R and L underneath. Notes sit where they fall in time, so the
 * same beat is in the same place whatever the subdivision.
 */
object Notation {
    const val HEIGHT = 104f
    private const val PAD = 4f
    private const val BEAM_Y = 27f
    private const val STAFF_TOP = 42f
    private const val SPACE = 7f
    private const val STICKING_Y = 78f
    private const val NOTE_Y = STAFF_TOP + 1.5f * SPACE

    fun rows(segments: List<Segment>): List<RowView> = Phrase.of(segments).flatMap { p ->
        val per = if (p.quick && p.cycleBeats == 6) 6 else 4
        (p.startBeat until p.endBeat step per).map { RowView(it, minOf(per, p.endBeat - it)) }
    }

    fun beats(segments: List<Segment>, row: RowView): List<BeatView> {
        val out = ArrayList<BeatView>(row.beats)
        var at = 0
        for ((i, s) in segments.withIndex()) {
            for (b in maxOf(at, row.start) until minOf(at + s.beats, row.start + row.beats)) {
                out += BeatView(b - row.start, s, (b - at) * s.sub.perBeat, b == at && (i == 0 || segments[i - 1].motion != s.motion))
            }
            at += s.beats
            if (at >= row.start + row.beats) break
        }
        return out
    }

    private fun beams(sub: Sub): Int = when (sub) {
        Sub.QUARTER -> 0
        Sub.EIGHTH, Sub.TWELFTH -> 1
        Sub.SIXTEENTH, Sub.TWENTY_FOURTH -> 2
        Sub.THIRTY_SECOND -> 3
    }

    /** Rows of up to four beats share the same spacing, so the eye finds the beats in the same place. */
    fun beatWidth(width: Float, beats: Int = 4): Float = (width - 2 * PAD) / maxOf(beats, 4)
    fun beatX(beat: Int, width: Float, beats: Int = 4): Float = PAD + beat * beatWidth(width, beats)

    fun layout(beats: List<BeatView>, width: Float): List<Shape> {
        val out = ArrayList<Shape>()
        val total = beats.size
        val bw = beatWidth(width, total)
        val end = beatX(total.coerceAtLeast(1), width, total)
        for (l in 0..4) out += Shape.Line(PAD, STAFF_TOP + l * SPACE, end, STAFF_TOP + l * SPACE, 1f, Ink.STAFF)
        for (x in listOf(PAD, end)) out += Shape.Line(x, STAFF_TOP, x, STAFF_TOP + 4 * SPACE, 1.4f, Ink.STAFF)
        for (b in beats) {
            val n = b.segment.sub.perBeat
            val slot = bw / n
            val w = minOf(slot * 0.6f, 10f)
            // Room on the left of the first note, the same for every subdivision.
            val first = beatX(b.beat, width, total) + minOf(bw / 16 + 1.5f, 7f)
            fun x(k: Int) = first + k * slot
            fun stem(k: Int) = x(k) + w / 2 - 0.8f
            b.hands.forEachIndexed { k, hand ->
                val ink = when (hand) { 'R' -> Ink.RIGHT; 'L' -> Ink.LEFT; else -> Ink.BOTH }
                out += Shape.Line(stem(k), NOTE_Y, stem(k), BEAM_Y, if (n > 4) 1.2f else 1.6f, Ink.NOTE)
                out += Shape.Head(x(k), NOTE_Y, w, minOf(w * 0.78f, SPACE), b.beat, k, ink)
                val size = when { n > 6 -> 10f; n > 4 -> 12f; n > 3 -> 14f; else -> 16f }
                if (hand == 'B') {
                    out += Shape.Text("R", x(k), STICKING_Y - 3, 12f, Ink.RIGHT)
                    out += Shape.Text("L", x(k), STICKING_Y + 9, 12f, Ink.LEFT)
                } else out += Shape.Text("$hand", x(k), STICKING_Y + (16f - size) * 0.8f, size, ink)
            }
            repeat(beams(b.segment.sub)) { i ->
                out += Shape.Box(stem(0) - 0.8f, BEAM_Y + i * 4.6f, stem(n - 1) - stem(0) + 1.6f, 3f)
            }
            if (n == 3 || n == 6) out += Shape.Text("$n", (stem(0) + stem(n - 1)) / 2, BEAM_Y - 13f, 11f, Ink.LABEL)
            if (b.motionChanges) out += Shape.Text(b.segment.motion.title.lowercase(), beatX(b.beat, width, total) + 2, 0f, 11f, Ink.LABEL, centred = false)
        }
        return out
    }
}
