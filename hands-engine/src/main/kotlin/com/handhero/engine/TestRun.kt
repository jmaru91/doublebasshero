package com.handhero.engine

/** The seven tests that climb until it isn't clean any more; then five minutes of 16ths. */
enum class TestItem(val title: String, val sticking: String, val sub: Sub, val motion: Motion, val startBpm: Int, val tip: String) {
    SINGLES("Singles", "RL", Sub.SIXTEENTH, Motion.WRIST, 150, "Wrist only, flat volume."),
    DOUBLES("Doubles", "RRLL", Sub.SIXTEENTH, Motion.WRIST, 120, "Both strokes of each double equally loud."),
    PARADIDDLE("Paradiddles", "RLRRLRLL", Sub.SIXTEENTH, Motion.WRIST, 120, "No accents, even spacing."),
    RIGHT_WRIST("Right hand, wrist", "R", Sub.EIGHTH, Motion.WRIST, 120, "One hand, wrist only."),
    LEFT_WRIST("Left hand, wrist", "L", Sub.EIGHTH, Motion.WRIST, 120, "One hand, wrist only."),
    RIGHT_OPEN_CLOSE("Right hand, open / close", "R", Sub.EIGHTH, Motion.OPEN_CLOSE, 100, "Straight 8ths, no shuffle, both strokes equally loud."),
    LEFT_OPEN_CLOSE("Left hand, open / close", "L", Sub.EIGHTH, Motion.OPEN_CLOSE, 100, "Straight 8ths, no shuffle, both strokes equally loud."),
    STAMINA("Five minutes of 16ths", "RL", Sub.SIXTEENTH, Motion.WRIST, Tempos.STAMINA_BPM, "Drop to triplets or 8ths if you stiffen up, without stopping."),
}

/** One attempt after another: up 10 BPM while clean, done at the first miss after a clean one. */
data class TestRun(val index: Int = 0, val bpm: Int = TestItem.SINGLES.startBpm, val best: Int = 0, val results: Map<TestItem, Int> = emptyMap(), val stamina: Rating? = null) {
    val item: TestItem? get() = TestItem.entries.getOrNull(index)
    val done: Boolean get() = item == null

    fun block(): Block? = item?.let { t ->
        val bars = if (t == TestItem.STAMINA) Exercises.beatsFor(300, bpm) / 4 else 8
        val segments = if (t == TestItem.STAMINA) Exercises.nonStop(bars * 4) else listOf(Segment(32, t.sub, t.sticking, t.motion))
        Block(BlockType.TEMPO, t.title, Gear.BASE, t.tip, bpm, segments)
    }

    /** The answer to "clean and relaxed?" after an attempt. */
    fun answer(clean: Boolean): TestRun {
        val t = item ?: return this
        require(t != TestItem.STAMINA) { "The stamina test takes a rating" }
        return when {
            clean && (bpm < best || bpm >= Tempos.MAX) -> next(maxOf(bpm, best))
            clean && missed -> next(bpm)
            clean -> copy(bpm = bpm + STEP, best = bpm)
            best > 0 -> next(best)
            bpm - STEP < FLOOR -> next(FLOOR)
            else -> copy(bpm = bpm - STEP, results = results + (t to -1))
        }
    }

    /** The first attempt already failed: going down, the first clean tempo is the result. */
    private val missed: Boolean get() = item?.let { results[it] == -1 } == true

    fun rateStamina(r: Rating): TestRun = copy(index = index + 1, stamina = r)

    private fun next(result: Int): TestRun {
        val i = index + 1
        return TestRun(i, TestItem.entries.getOrNull(i)?.startBpm ?: 0, 0, results + (item!! to result), stamina)
    }

    fun result(): TestResult? {
        val s = stamina ?: return null
        fun r(t: TestItem) = results.getValue(t)
        return TestResult(
            r(TestItem.SINGLES), r(TestItem.DOUBLES), r(TestItem.PARADIDDLE), r(TestItem.RIGHT_WRIST), r(TestItem.LEFT_WRIST),
            r(TestItem.RIGHT_OPEN_CLOSE), r(TestItem.LEFT_OPEN_CLOSE), s,
        )
    }

    companion object {
        const val STEP = 10
        const val FLOOR = 60
    }
}
