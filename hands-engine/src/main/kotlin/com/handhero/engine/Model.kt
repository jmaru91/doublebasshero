package com.handhero.engine

import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

/** How a stroke is played. */
@Serializable
enum class Motion(val title: String, val spoken: String) {
    WRIST("Wrist", "wrist"),
    OPEN_CLOSE("Open / close", "open close"),
    SPLIT("One hand each way", "split"),
}

/** Strokes per quarter note, named the way the course names them (12th = 8th triplet). */
@Serializable
enum class Sub(val perBeat: Int, val title: String, val spoken: String) {
    QUARTER(1, "Quarters", "quarters"),
    EIGHTH(2, "8ths", "eighths"),
    TWELFTH(3, "12ths", "triplets"),
    SIXTEENTH(4, "16ths", "sixteenths"),
    TWENTY_FOURTH(6, "24ths", "twenty-fourths"),
    THIRTY_SECOND(8, "32nds", "thirty-seconds"),
}

/**
 * A stretch of identical playing. [sticking] repeats over the strokes:
 * R, L, or B for both hands together.
 */
@Serializable
data class Segment(val beats: Int, val sub: Sub, val sticking: String, val motion: Motion) {
    init {
        require(beats > 0) { "A segment needs at least one beat" }
        require(sticking.isNotEmpty() && sticking.all { it in "RLB" }) { "Bad sticking $sticking" }
    }

    fun handAt(stroke: Int): Char = sticking[stroke % sticking.length]

    val hands: String get() = when {
        sticking.all { it == 'R' } -> "Right hand"
        sticking.all { it == 'L' } -> "Left hand"
        sticking.all { it == 'B' } -> "Both together"
        sticking == "BR" -> "Right 8ths, left quarters"
        sticking == "BL" -> "Left 8ths, right quarters"
        sticking == "RRLL" || sticking == "LLRR" -> "Doubles"
        sticking.length == 8 -> "Paradiddle"
        else -> "Singles, ${if (sticking[0] == 'R') "right" else "left"} leads"
    }

    val shortHands: String get() = when (sticking) {
        "R" -> "right"
        "L" -> "left"
        "RL", "LR", "B" -> "both"
        "RRLL", "LLRR" -> "doubles"
        else -> hands.lowercase()
    }

    fun mirrored() = copy(sticking = sticking.map { if (it == 'R') 'L' else if (it == 'L') 'R' else it }.joinToString(""))
}

@Serializable
enum class Sticks(val title: String) { NONE("No sticks"), NORMAL("Normal sticks"), HEAVY("Heavy sticks") }

@Serializable
enum class Pad(val title: String) { NONE("No pad"), REBOUND("Rebound pad"), DEAD("No-rebound pad") }

@Serializable
data class Gear(val sticks: Sticks, val pad: Pad) {
    val title: String get() = if (sticks == Sticks.NONE) "Hands only" else "${sticks.title} · ${pad.title.lowercase()}"
    val code: String get() = "${sticks.name[0]}${pad.name[0]}"

    companion object {
        val HANDS = Gear(Sticks.NONE, Pad.NONE)
        val BASE = Gear(Sticks.NORMAL, Pad.REBOUND)
        val HEAVY = Gear(Sticks.HEAVY, Pad.REBOUND)
        val HEAVY_DEAD = Gear(Sticks.HEAVY, Pad.DEAD)
        val DEAD = Gear(Sticks.NORMAL, Pad.DEAD)
    }
}

/** What the player has at hand. At least one pair of sticks and one pad. */
@Serializable
data class Bag(val normal: Boolean = true, val heavy: Boolean = true, val rebound: Boolean = true, val dead: Boolean = true) {
    val valid: Boolean get() = (normal || heavy) && (rebound || dead)

    // Something to play with and on is always needed: switching the last one off brings the other one in.
    fun withNormal(on: Boolean) = copy(normal = on, heavy = heavy || !on)
    fun withHeavy(on: Boolean) = copy(heavy = on, normal = normal || !on)
    fun withRebound(on: Boolean) = copy(rebound = on, dead = dead || !on)
    fun withDead(on: Boolean) = copy(dead = on, rebound = rebound || !on)

    fun adapt(g: Gear): Gear {
        if (g.sticks == Sticks.NONE) return g
        val sticks = when {
            g.sticks == Sticks.HEAVY && !heavy -> Sticks.NORMAL
            g.sticks == Sticks.NORMAL && !normal -> Sticks.HEAVY
            else -> g.sticks
        }
        val pad = when {
            g.pad == Pad.DEAD && !dead -> Pad.REBOUND
            g.pad == Pad.REBOUND && !rebound -> Pad.DEAD
            else -> g.pad
        }
        return Gear(sticks, pad)
    }
}

/** The four weekly sessions. */
@Serializable
enum class Kind(val title: String, val aim: String) {
    A("Open / close", "Learn the motion"),
    B("Singles", "Clean strokes, weaker hand"),
    C("Pyramid", "Open / close while you play"),
    D("Endurance", "Blast beats"),
}

@Serializable
enum class BlockType { WARMUP, FLOW, TEMPO, EASY, COOLDOWN }

/** A spoken instruction at [atSec] in a block played without a click. */
@Serializable
data class Cue(val atSec: Int, val title: String, val text: String)

/**
 * One uninterrupted stretch of playing. With a [bpm] it has [segments] and a click;
 * without, it runs for [freeSeconds] following [cues].
 */
@Serializable
data class Block(
    val type: BlockType,
    val title: String,
    val gear: Gear,
    val tip: String,
    val bpm: Int = 0,
    val segments: List<Segment> = emptyList(),
    val freeSeconds: Int = 0,
    val cues: List<Cue> = emptyList(),
    /** Progress key without gear, for the blocks whose tempo grows. */
    val track: String? = null,
    val rated: Boolean = false,
    /** A mid tempo that stays the same while the others go up. */
    val steady: Boolean = false,
) {
    val beats: Int get() = segments.sumOf { it.beats }
    val hasClick: Boolean get() = bpm > 0
    val millis: Long get() = if (hasClick) beats * 60_000L / bpm else freeSeconds * 1000L
}

@Serializable
data class SessionPlan(val kind: Kind, val phase: Int, val light: Boolean, val blocks: List<Block>) {
    /** Pause before block [i]; longer when sticks or pad change. */
    fun changeSeconds(i: Int): Int = when {
        i <= 0 -> 0
        blocks[i].gear != blocks[i - 1].gear -> GEAR_CHANGE_SEC
        else -> CHANGE_SEC
    }

    /** Whole session, count-ins included. */
    val millis: Long get() = blocks.indices.sumOf { i ->
        blocks[i].millis + changeSeconds(i) * 1000L + if (blocks[i].hasClick) COUNT_IN_BEATS * 60_000L / blocks[i].bpm else 0L
    }

    companion object {
        const val CHANGE_SEC = 12
        const val GEAR_CHANGE_SEC = 22
        const val COUNT_IN_BEATS = 4
    }
}

@Serializable
enum class Rating(val title: String) { CLEAN("Clean"), SHAKY("Shaky"), BROKEN("Broken") }

@Serializable
data class BlockResult(val rating: Rating, val tense: Boolean = false)

fun round5(x: Double): Int = (x / 5.0).roundToInt() * 5
