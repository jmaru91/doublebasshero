package com.doublebasshero.engine

import com.doublebasshero.engine.BarKind.EIGHTHS
import com.doublebasshero.engine.BarKind.REST
import com.doublebasshero.engine.BarKind.SIXTEENTHS
import kotlin.test.Test
import kotlin.test.assertEquals

class CapStageTest {
    private val l4 = Levels.byNumber(4)
    private val l6 = Levels.byNumber(6)
    private val l10 = Levels.byNumber(10)

    private fun beats(kind: BarKind, n: Int) = List(n) { kind }

    @Test fun `stages per day type and level`() {
        assertEquals(2, CapStages.max(l4, DayType.SPEED))
        assertEquals(2, CapStages.max(l4, DayType.HYBRID))
        assertEquals(2, CapStages.max(l4, DayType.ENDURANCE), "2:00 → 3:00 → 4:00")
        assertEquals(1, CapStages.max(l6, DayType.ENDURANCE), "3:00 → 4:00")
        assertEquals(0, CapStages.max(l10, DayType.ENDURANCE), "already 4:00")
        assertEquals(2, CapStages.max(l10, DayType.SPEED))
        assertEquals(0, CapStages.max(l4, DayType.REST))
        assertEquals(0, CapStages.max(l4, DayType.BENCHMARK))
    }

    @Test fun `only Endurance stages change the set length`() {
        assertEquals(listOf(120, 180, 240), (0..2).map { CapStages.setDurationSec(l4, DayType.ENDURANCE, it) })
        assertEquals(240, CapStages.setDurationSec(l6, DayType.ENDURANCE, 1))
        assertEquals(240, CapStages.setDurationSec(l6, DayType.ENDURANCE, 2), "clamped to the last stage")
        assertEquals(120, CapStages.setDurationSec(l4, DayType.SPEED, 2))
        assertEquals(120, CapStages.setDurationSec(l4, DayType.HYBRID, 2))
    }

    @Test fun `Speed stages play longer bursts with the same rest`() {
        assertEquals(beats(SIXTEENTHS, 4) + beats(REST, 12), Patterns.beats(DayType.SPEED, 0))
        assertEquals(beats(SIXTEENTHS, 8) + beats(REST, 12), Patterns.beats(DayType.SPEED, 1))
        assertEquals(beats(SIXTEENTHS, 12) + beats(REST, 12), Patterns.beats(DayType.SPEED, 2))
    }

    @Test fun `Hybrid stages switch mid-bar`() {
        assertEquals(beats(EIGHTHS, 4) + beats(SIXTEENTHS, 4), Patterns.beats(DayType.HYBRID, 0))
        assertEquals(listOf(EIGHTHS, EIGHTHS, SIXTEENTHS, SIXTEENTHS), Patterns.beats(DayType.HYBRID, 1))
        assertEquals(listOf(EIGHTHS, SIXTEENTHS, SIXTEENTHS, SIXTEENTHS), Patterns.beats(DayType.HYBRID, 2))
    }

    @Test fun `Endurance and the benchmark stay non-stop 16ths`() {
        (0..2).forEach { assertEquals(beats(SIXTEENTHS, 4), Patterns.beats(DayType.ENDURANCE, it)) }
        assertEquals(beats(SIXTEENTHS, 4), Patterns.beats(DayType.BENCHMARK))
    }

    @Test fun `stage 0 beats are the day's bars, four beats each`() {
        DayType.entries.forEach { t ->
            assertEquals(Patterns.forDay(t).flatMap { bar -> List(4) { bar } }, Patterns.beats(t), "$t")
        }
    }
}
