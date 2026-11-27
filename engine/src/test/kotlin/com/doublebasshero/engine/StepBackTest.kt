package com.doublebasshero.engine

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class StepBackTest {
    private val l4 = Levels.byNumber(4)
    private val day = LocalDate.of(2026, 11, 27)
    private val hd = Exercise.FLOOR_HEEL_DOWN

    @Test fun `one step back puts the exercise on the level below`() {
        val sb = StepBacks.stepBack(l4, hd, emptyMap(), day)
        assertEquals(StepBack(1, day, false), sb[hd])
        assertEquals(3, StepBacks.levelOf(l4, hd, sb).number)
        assertEquals(99, StepBacks.cap(l4, hd, sb))
        assertEquals(100, StepBacks.comebackBpm(l4, hd, sb))
        assertEquals(119, StepBacks.cap(l4, Exercise.FLOOR_HIP, sb))
        assertNull(StepBacks.comebackBpm(l4, Exercise.FLOOR_HIP, sb))
        assertEquals(DayType.PROGRESSING.associate { StartKey(hd, it) to 80 }, StepBacks.startBpmsAfterStepBack(l4, hd, sb))
    }

    @Test fun `step back again, down to level 1 and no further`() {
        var sb = StepBacks.stepBack(l4, hd, emptyMap(), day)
        sb = StepBacks.stepBack(l4, hd, sb.mapValues { it.value.copy(comebackUnlocked = true) }, day.plusDays(7))
        assertEquals(StepBack(2, day.plusDays(7), false), sb[hd], "a pending comeback locks again")
        assertEquals(79, StepBacks.cap(l4, hd, sb))
        assertEquals(80, StepBacks.comebackBpm(l4, hd, sb))
        sb = StepBacks.stepBack(l4, hd, sb, day) // level 1
        assertEquals(1, StepBacks.levelOf(l4, hd, sb).number)
        assertFalse(StepBacks.canStepBack(l4, hd, sb))
        assertFalse(StepBacks.canStepBack(Levels.byNumber(1), hd, emptyMap()))
        assertFalse(StepBacks.canStepBack(l4, Exercise.FLOOR_ELEVATED_TAPS, emptyMap()), "not in this level")
    }

    @Test fun `comeback passed moves up one level, failed stays`() {
        val two = mapOf(hd to StepBack(2, day, true))
        assertEquals(mapOf(hd to StepBack(1, day.plusDays(9), false)), StepBacks.afterComeback(hd, true, two, day.plusDays(9)))
        assertEquals(emptyMap(), StepBacks.afterComeback(hd, true, mapOf(hd to StepBack(1, day, true)), day))
        assertEquals(mapOf(hd to StepBack(2, day, false)), StepBacks.afterComeback(hd, false, two, day.plusDays(9)))
    }

    @Test fun `encode and decode`() {
        val sb = mapOf(hd to StepBack(2, day, true), Exercise.PEDAL_NORMAL to StepBack(1, day.minusDays(3)))
        assertEquals(sb, StepBacks.decode(StepBacks.encode(sb)))
        assertEquals(emptyMap(), StepBacks.decode(""))
        assertEquals(emptyMap(), StepBacks.decode("NOT_AN_EXERCISE:1:20784:0"))
    }
}
