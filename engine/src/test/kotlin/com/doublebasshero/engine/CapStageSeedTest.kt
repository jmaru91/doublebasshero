package com.doublebasshero.engine

import com.doublebasshero.engine.Exercise.FLOOR_HEEL_DOWN
import com.doublebasshero.engine.Exercise.FLOOR_HEEL_UP
import com.doublebasshero.engine.Exercise.FLOOR_HIP
import com.doublebasshero.engine.Exercise.PEDAL_NORMAL
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

/** One-off (Dec 2026): remove together with [CapStageSeed]. */
class CapStageSeedTest {
    private val l4 = Levels.byNumber(4)

    private fun clean(vararg bpm: Int) = bpm.map { SetResult(it, FormRating.CLEAN, 0) }

    private fun session(date: String, type: DayType, deload: Boolean = false, sets: Map<Exercise, List<SetResult>>) =
        SessionResult(LocalDate.parse(date), type, 4, deload, false, sets.map { (ex, s) -> ExerciseResult(ex, s) })

    // The user's history: a hard week, a deload week, then this week's Speed day.
    private val history = listOf(
        session("2026-11-30", DayType.SPEED, sets = mapOf(FLOOR_HIP to clean(119, 119, 119), FLOOR_HEEL_UP to clean(119, 119, 119), FLOOR_HEEL_DOWN to clean(60, 64, 69), PEDAL_NORMAL to clean(119, 119, 119))),
        session("2026-12-01", DayType.HYBRID, sets = mapOf(FLOOR_HIP to clean(119, 119, 119), FLOOR_HEEL_UP to clean(112, 115, 119), FLOOR_HEEL_DOWN to clean(60, 63, 69), PEDAL_NORMAL to clean(119, 119, 119))),
        session("2026-12-02", DayType.ENDURANCE, sets = mapOf(FLOOR_HIP to clean(114, 116, 119), FLOOR_HEEL_UP to clean(110, 112, 116), FLOOR_HEEL_DOWN to clean(64, 66, 69), PEDAL_NORMAL to clean(116, 118, 119))),
        session("2026-12-04", DayType.ENDURANCE, sets = mapOf(FLOOR_HIP to clean(114, 116, 119), FLOOR_HEEL_UP to clean(110, 112, 116), PEDAL_NORMAL to clean(116, 118, 119))),
        session("2026-12-08", DayType.SPEED, deload = true, sets = mapOf(FLOOR_HIP to clean(119, 119))),
        session("2026-12-09", DayType.HYBRID, deload = true, sets = mapOf(FLOOR_HIP to clean(119, 119))),
        session("2026-12-10", DayType.ENDURANCE, deload = true, sets = mapOf(FLOOR_HIP to clean(119, 119))),
        session("2026-12-16", DayType.SPEED, sets = mapOf(FLOOR_HIP to clean(119, 119, 119), FLOOR_HEEL_UP to clean(119, 119, 119), FLOOR_HEEL_DOWN to clean(70, 74, 79), PEDAL_NORMAL to clean(119, 119, 119))),
    )

    @Test fun `stages from the last reviewed hard week`() {
        val stepBacks = mapOf(FLOOR_HEEL_DOWN to StepBack(2, LocalDate.parse("2026-11-26"), false)) // now level 2, cap 79
        val seeded = CapStageSeed.seed(l4, 100, history, stepBacks, LocalDate.parse("2026-12-14"))
        assertEquals(
            mapOf(
                StartKey(FLOOR_HIP, DayType.SPEED) to 1,
                StartKey(FLOOR_HEEL_UP, DayType.SPEED) to 1,
                StartKey(PEDAL_NORMAL, DayType.SPEED) to 1,
                StartKey(FLOOR_HIP, DayType.HYBRID) to 1,
                StartKey(PEDAL_NORMAL, DayType.HYBRID) to 1,
            ),
            seeded,
        )
    }

    @Test fun `nothing without a hard week`() {
        assertEquals(emptyMap(), CapStageSeed.seed(l4, 100, history.filter { it.deload }, emptyMap(), LocalDate.parse("2026-12-14")))
    }
}
