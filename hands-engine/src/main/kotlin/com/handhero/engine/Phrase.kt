package com.handhero.engine

/**
 * A run of groups of the same length, such as "1 beat of 8ths, 1 beat of 16ths" eight times.
 * While groups are short the player follows the phrase, not every single change.
 */
class Phrase(private val all: List<Segment>, val first: Int, val count: Int, val startBeat: Int) {
    val segments: List<Segment> get() = all.subList(first, first + count)
    /** Beats of each group. */
    val each: Int = all[first].beats
    val beats: Int = each * count
    val endBeat: Int = startBeat + beats

    /** After how many groups the pattern repeats. */
    val cycle: Int = (1..count).first { p -> (p until count).all { all[first + it] == all[first + it - p] } }
    val cycleBeats: Int = cycle * each

    /** The pattern in order, without repeats when it is long. */
    val pattern: List<Segment> = segments.take(cycle).let { c -> if (c.size <= 4) c else c.distinct() }

    /** Groups too quick to name one by one, and a pattern simple enough to name as a whole. */
    val quick: Boolean = each <= 4 && pattern.size in 2..4

    val length: String get() = length(each)

    /** "Right → Left", "8ths → 16ths", naming only what changes. */
    val description: String get() {
        val hands = pattern.map { it.sticking }.distinct().size > 1
        val subs = pattern.map { it.sub }.distinct().size > 1
        val motions = pattern.map { it.motion }.distinct().size > 1
        return pattern.joinToString(" → ") { s ->
            listOfNotNull(if (hands) s.shortHands else null, if (subs) s.sub.title.lowercase() else null, if (motions && !subs) s.motion.title.lowercase() else null).joinToString(" ")
                .replaceFirstChar { it.uppercase() }
        }
    }

    companion object {
        fun length(beats: Int): String = when {
            beats == 1 -> "1 beat"
            beats < 4 -> "$beats beats"
            beats == 4 -> "1 bar"
            else -> "${beats / 4} bars"
        }

        fun of(segments: List<Segment>): List<Phrase> {
            val out = ArrayList<Phrase>()
            var i = 0
            var beat = 0
            while (i < segments.size) {
                var n = 1
                while (i + n < segments.size && segments[i + n].beats == segments[i].beats) n++
                out += Phrase(segments, i, n, beat)
                beat += n * segments[i].beats
                i += n
            }
            return out
        }
    }
}

/** Something the voice says at [beat], ahead of the change it announces. */
data class Spoken(val beat: Int, val text: String)

/** "Next, left": always about what comes after, never about what is being played. */
object Cues {
    /** Groups shorter than this change too quickly to talk over: only the phrase is announced. */
    private const val MIN_BEATS = 8

    fun of(segments: List<Segment>, bpm: Int): List<Spoken> {
        val phrases = Phrase.of(segments)
        val out = ArrayList<Spoken>()
        phrases.forEachIndexed { pi, p ->
            if (pi > 0) {
                // Quick groups start right away: their length, and the hand only when it is one or a new lead.
                val from = segments[p.first - 1]
                val to = segments[p.first]
                val detail = if (!p.quick) changes(from, to)
                else if (from.sticking != to.sticking) listOf(hand(from, to)).filter { it != "both" } else emptyList()
                val parts = listOf("${p.length} each") + detail
                val lead = lead(2.4, bpm).coerceAtMost(phrases[pi - 1].beats)
                out += Spoken(p.startBeat - lead, "Next, " + parts.joinToString(", "))
            }
            if (p.each >= MIN_BEATS) for (k in 1 until p.count) {
                val parts = changes(segments[p.first + k - 1], segments[p.first + k])
                if (parts.isNotEmpty()) out += Spoken(p.startBeat + k * p.each - lead(1.5, bpm).coerceAtMost(p.each / 2), "Next, " + parts.joinToString(", "))
            }
        }
        return out.sortedBy { it.beat }
    }

    private fun lead(seconds: Double, bpm: Int): Int = (seconds * bpm / 60).toInt().coerceAtLeast(2)

    private fun changes(from: Segment, to: Segment): List<String> = buildList {
        if (from.sticking != to.sticking) add(hand(from, to))
        if (from.sub != to.sub) add(to.sub.spoken)
        if (from.motion != to.motion) add(to.motion.spoken)
    }

    private fun hand(from: Segment, to: Segment): String = when (to.sticking) {
        "R" -> "right"
        "L" -> "left"
        "B" -> "together"
        "BR" -> "right eighths"
        "BL" -> "left eighths"
        "RL" -> if (from.sticking == "LR") "right leads" else "both"
        "LR" -> if (from.sticking == "RL") "left leads" else "both"
        "RRLL", "LLRR" -> "doubles"
        else -> "paradiddle"
    }
}
