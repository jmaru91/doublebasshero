# Deload: Full Rest and Moving It — Implementation Plan

**Goal:** From Settings, turn deload weeks into full rest, and move the next deload week earlier or later.

**Architecture:** `Cycle` becomes a small value (`start` + optional `movedDeload`) that answers every cycle question; the calendar turns a rested deload week into Rest days, so screens and notifications follow. Three profile columns (database 8 → 9).

**Spec:** [docs/DESIGN.md §3.12](../../DESIGN.md) (plus §5, §6.8, §6.10).

**Approaches:** marking the days "can't train" was dropped (it triggers make-up offers and has to be redone every cycle); shifting the cycle start to move the deload was dropped (wrong week numbers, no way back).

## Global Constraints

- Docs, app strings and commit messages in English. Gradle runs on `JAVA_HOME=~/jdk17`.
- Defaults keep today's behavior: full rest off, deload not moved.
- The deload moves within: current week … usual week + 2.

## Review Focus

- Postponed past its usual week: reset must not put the deload in the past.
- A rested week must not turn into "Skipped" after the cycle restarts.
- A cycle many weeks after `cycleStart` (it isn't advanced every cycle): the move applies to the cycle of today.
- A short week right before a moved deload: the deload stays, "new cycle" isn't announced for it.
- Sessions done before moving the deload to the current week keep looking as played.

## Tasks

- [x] **1. Cycle (engine).** `data class Cycle(start, movedDeload: LocalDate? = null)` with `weekIndex(date)`, `isDeload(date)`, `hardWeeks(date)`, `deloadFor(date)`, `usualDeloadFor(date)`, `moveRange(today)`, `moveDeload(today, to)`, `rollover(endedWeek, sessionsDone): Cycle`, `reviewApplies(...)`. Tests: `DeloadTest.kt`; `ProgressionTest` adapted to the new shape.
- [x] **2. Calendar (engine).** `Profile.movedDeload / deloadRest / restWeeks`, `DayInfo.restWeek`; `DayInfo.deload` of a done day is what was played. Tests: full rest week, mid-week switch, skips ignored, past rest weeks kept, benchmark after the rest week.
- [x] **3. Notifications (engine).** `NotificationDay.deloadRest`, `hardWeeks`. Test: Monday of a rest week sends only the cycle message.
- [x] **4. Data (app).** `ProfileEntity.deloadRest / movedDeload / restWeeks`, `MIGRATION_8_9`, rollover through `Cycle`, retest clears the move.
- [x] **5. Screens (app).** Settings toggle and stepper; Today, Calendar, Edit this week, Guide texts.
- [x] **6. Verify.** `./gradlew :engine:test :app:assembleDebug`; on the emulator: upgrade over v8 data, toggle, move, reset.
