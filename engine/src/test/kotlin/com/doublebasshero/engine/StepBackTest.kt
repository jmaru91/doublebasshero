package com.doublebasshero.engine

import com.doublebasshero.engine.FormRating.CLEAN
import com.doublebasshero.engine.FormRating.SHAKY
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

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
        assertEquals(mapOf(hd to StepBack(1, day, false)), StepBacks.afterComeback(hd, true, two), "results since the step back keep counting")
        assertEquals(emptyMap(), StepBacks.afterComeback(hd, true, mapOf(hd to StepBack(1, day, true))))
        assertEquals(mapOf(hd to StepBack(2, day, false)), StepBacks.afterComeback(hd, false, two))
    }

    @Test fun `comeback passed starts again from the test's BPM`() {
        val three = mapOf(hd to StepBack(3, day, true)) // level 1: test at 70
        val up = StepBacks.afterComeback(hd, true, three)
        assertEquals(DayType.PROGRESSING.associate { StartKey(hd, it) to 70 }, StepBacks.startBpmsAfterComeback(l4, hd, up))
        val back = StepBacks.afterComeback(hd, true, mapOf(hd to StepBack(1, day, true))) // level 3: test at 100
        assertEquals(DayType.PROGRESSING.associate { StartKey(hd, it) to 100 }, StepBacks.startBpmsAfterComeback(l4, hd, back))
    }

    @Test fun `week review after a passed comeback counts the week's earlier sessions`() {
        val three = mapOf(hd to StepBack(3, day, true)) // level 1, cap 69
        val week = listOf(1, 2, 3).map { d -> session(day.plusDays(d.toLong()), DayType.SPEED) { if (it == hd) clean(60, 64, 69) else clean(115, 117, 119) } }
        val after = StepBacks.afterComeback(hd, true, three) // level 2, cap 79
        val starts = mapOf(StartKey(hd, DayType.SPEED) to 60)
        val rec = WeeklyReview.recommend(l4, 100, starts, week, after).first { it.exercise == hd && it.dayType == DayType.SPEED }
        assertEquals(ReviewReason.AllClean(3), rec.reason)
        assertEquals(64, rec.to(StepBacks.cap(l4, hd, after)))
    }

    @Test fun `encode and decode`() {
        val sb = mapOf(hd to StepBack(2, day, true), Exercise.PEDAL_NORMAL to StepBack(1, day.minusDays(3)))
        assertEquals(sb, StepBacks.decode(StepBacks.encode(sb)))
        assertEquals(emptyMap(), StepBacks.decode(""))
        assertEquals(emptyMap(), StepBacks.decode("NOT_AN_EXERCISE:1:20784:0"))
    }

    private fun session(date: LocalDate, type: DayType, sets: (Exercise) -> List<SetResult>) =
        SessionResult(date, type, 4, false, false, l4.exercises.map { ExerciseResult(it, sets(it)) })

    private fun clean(vararg bpm: Int, delta: Int = 2) = bpm.mapIndexed { i, b -> SetResult(b, CLEAN, if (i < bpm.size - 1) delta else null) }

    @Test fun `stepped-back exercise is at its own cap, older results ignored`() {
        val sb = mapOf(hd to StepBack(1, day))
        val before = session(day.minusDays(2), DayType.SPEED) { clean(105, 110, 119) }
        val sameDay = session(day, DayType.HYBRID) { if (it == hd) clean(101, 104, 105) else clean(113, 116, 119) }
        val after = session(day.plusDays(1), DayType.SPEED) { if (it == hd) clean(91, 95, 99) else clean(111, 115, 119) }
        assertEquals(l4.exercises.toSet() - hd, CapRules.atCap(l4, DayType.SPEED, listOf(before), sb), "105–119 before the step back don't count")
        assertFalse(hd in CapRules.atCap(l4, DayType.HYBRID, listOf(sameDay), sb), "105 on the same day is above 99: doesn't count")
        assertEquals(l4.exercises.toSet(), CapRules.atCap(l4, DayType.SPEED, listOf(before, after), sb))
        assertEquals(l4.exercises.toSet(), CapRules.atCap(l4, DayType.SPEED, listOf(before)), "without step backs: unchanged")
    }

    @Test fun `comeback unlocks on its own cap, benchmark stays locked`() {
        val sb = mapOf(hd to StepBack(1, day))
        val week = listOf(2, 4, 5).map { d -> session(day.plusDays(d.toLong()), DayType.ENDURANCE) { if (it == hd) clean(95, 97, 99) else clean(115, 117, 119) } }
        assertTrue(CapRules.comebackUnlocked(l4, hd, sb, week))
        assertFalse(CapRules.comebackUnlocked(l4, Exercise.FLOOR_HIP, sb, week), "not stepped back")
        assertFalse(CapRules.benchmarkUnlocked(l4, week, sb))
        val shaky = week.dropLast(1) + session(day.plusDays(5), DayType.ENDURANCE) {
            if (it == hd) listOf(SetResult(95, CLEAN, 2), SetResult(97, SHAKY, 0), SetResult(97, SHAKY)) else clean(115, 117, 119)
        }
        assertFalse(CapRules.comebackUnlocked(l4, hd, sb, shaky))
        val older = week.map { it.copy(date = day.minusDays(1)) }
        assertFalse(CapRules.comebackUnlocked(l4, hd, sb, older), "before the step back")
    }

    @Test fun `week review caps a stepped-back exercise at its own cap`() {
        val sb = mapOf(hd to StepBack(1, day))
        val starts = mapOf(StartKey(hd, DayType.SPEED) to 97)
        val week = listOf(session(day.plusDays(1), DayType.SPEED) { clean(97, 99, 99, delta = 8) })
        val recs = WeeklyReview.recommend(l4, 112, starts, week, sb)
        val applied = WeeklyReview.apply(starts, recs, { StepBacks.cap(l4, it, sb) })
        assertEquals(99, applied[StartKey(hd, DayType.SPEED)])
        assertEquals(119, applied[StartKey(Exercise.FLOOR_HIP, DayType.SPEED)])
        assertEquals(99, StartBpms.get(mapOf(StartKey(hd, DayType.SPEED) to 105), l4, 112, hd, DayType.SPEED, cap = 99))
    }

    @Test fun `week review ignores results from before the step back`() {
        val sb = mapOf(hd to StepBack(1, day))
        val starts = mapOf(StartKey(hd, DayType.SPEED) to 80)
        val week = listOf(session(day.minusDays(1), DayType.SPEED) { listOf(SetResult(105, FormRating.BROKEN)) })
        val rec = WeeklyReview.recommend(l4, 112, starts, week, sb).first { it.exercise == hd && it.dayType == DayType.SPEED }
        assertEquals(ReviewReason.NoSession, rec.reason)
        assertEquals(80, rec.from)
    }
}
