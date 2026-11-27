# Boss Fight and Step Back Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Level up through a boss fight (every exercise of the level, 4:00 each at `max + 1`, all or nothing), and let one exercise step back one or more levels with its own cap, returning one level at a time through a 4:00 comeback test.

**Architecture:** All rules live in the pure-Kotlin `:engine` (new `StepBack.kt`, plus per-exercise caps threaded through `CapRules`, `WeeklyReview`, `SessionBuilder`, `SessionRunner`, `TrainingCalendar`). The app stores step backs as one encoded profile column and the comeback results on the session row (Room migration 4 → 5), then shows them in the player, Levels and Today screens.

**Tech Stack:** Kotlin 2.0, kotlinx.serialization, JUnit/kotlin-test (engine); Room 2.6, Jetpack Compose (app). Gradle runs on `~/jdk17`.

**Spec:** [docs/DESIGN.md](../../DESIGN.md) §3.11 (boss fight), §3.11b (retest resets step backs), §3.11c (step back, comeback test), §3.9, §4.2, §6.3, §6.7.

## Global Constraints

- Docs, app strings, code comments and commit messages in English.
- Every rule goes engine first, with a unit test, then the app (project workflow).
- No new dependencies.
- Older in-progress session snapshots (saved before this change) must still decode: every new serialized field has a default.
- Placement test and True BPM retest stay a single 4:00 on Pedal Normal (§3.11).
- Boss fight is all or nothing and ends at the first failed exercise (§3.11).
- A stepped-back exercise: start BPMs → `min'` of its level on all three day types; cap → `max'`; comeback test at `max' + 1`; only results played on or after `since` and at or below its cap count (§3.11c).
- Step back is possible down to level 1 only; no undo besides the comeback test.
- Stepping back locks a pending comeback test of that exercise and the boss fight.
- Build/test commands: `JAVA_HOME=~/jdk17 ./gradlew :engine:test` and `JAVA_HOME=~/jdk17 ./gradlew :app:assembleDebug`.

## Review Focus

1. **Session saved before the update, resumed after it** (old JSON without `cap`, `test`, `tests`, `exercise`): must resume as before. Pinned in Task 3.
2. **Stepping back on the same day as a session played at 105:** that 105 must not count as "at the cap" on 99, nor unlock the comeback test. Pinned in Task 2.
3. **Comeback test left unanswered** (user taps Ready, or ends and saves): counts as not passed, the exercise stays stepped back and the test locks again. Pinned in Task 3 and Task 5.
4. **Boss fight interrupted** (app killed mid-fight): still dropped, never resumed, never a level up. Pinned in Task 3.
5. **Comeback test for a pedal exercise during no-pedals mode:** never scheduled on a no-pedals day; a floor exercise's test can be. Pinned in Task 4.

---

### Task 1: StepBack model and per-exercise level

**Files:**
- Create: `engine/src/main/kotlin/com/doublebasshero/engine/StepBack.kt`
- Modify: `engine/src/main/kotlin/com/doublebasshero/engine/Calendar.kt` (`Profile`)
- Test: `engine/src/test/kotlin/com/doublebasshero/engine/StepBackTest.kt`

**Interfaces:**
- Produces:
  - `data class StepBack(val levels: Int, val since: LocalDate, val comebackUnlocked: Boolean = false)`
  - `object StepBacks` with:
    - `fun levelOf(level: Level, ex: Exercise, stepBacks: Map<Exercise, StepBack>): Level` — `Levels.byNumber(level.number - levels)`, or `level` when not stepped back
    - `fun cap(level: Level, ex: Exercise, stepBacks: Map<Exercise, StepBack>): Int`
    - `fun comebackBpm(level: Level, ex: Exercise, stepBacks: Map<Exercise, StepBack>): Int?` — `levelOf(...).benchmarkBpm`, null when not stepped back
    - `fun canStepBack(level: Level, ex: Exercise, stepBacks: Map<Exercise, StepBack>): Boolean` — `ex in level.exercises && levelOf(...).number > 1`
    - `fun stepBack(level: Level, ex: Exercise, stepBacks: Map<Exercise, StepBack>, today: LocalDate): Map<Exercise, StepBack>` — `require(canStepBack)`; levels + 1, `since = today`, `comebackUnlocked = false`
    - `fun startBpmsAfterStepBack(level: Level, ex: Exercise, stepBacks: Map<Exercise, StepBack>): Map<StartKey, Int>` — the three `DayType.PROGRESSING` keys of `ex` at `levelOf(...).minBpm` (takes the map *after* `stepBack`)
    - `fun afterComeback(ex: Exercise, passed: Boolean, stepBacks: Map<Exercise, StepBack>, today: LocalDate): Map<Exercise, StepBack>` — passed: levels − 1 (entry removed at 0), `since = today`; either way `comebackUnlocked = false`
    - `fun encode(stepBacks: Map<Exercise, StepBack>): String` / `fun decode(s: String): Map<Exercise, StepBack>` — `"FLOOR_HEEL_DOWN:1:20784:0;…"` (name, levels, epoch day, unlocked 0/1); `decode("")` is empty and unknown names are dropped
  - `Profile.stepBacks: Map<Exercise, StepBack> = emptyMap()`

- [ ] **Step 1: Write the failing tests** in `StepBackTest`:

```kotlin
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
    assertEquals(79, StepBacks.cap(l4, hd, sb)); assertEquals(80, StepBacks.comebackBpm(l4, hd, sb))
    sb = StepBacks.stepBack(l4, hd, StepBacks.stepBack(l4, hd, sb, day), day) // level 1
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
```

- [ ] **Step 2: Run** `JAVA_HOME=~/jdk17 ./gradlew :engine:test --tests '*StepBackTest*'` — expected: compilation FAIL (`StepBacks` unresolved).
- [ ] **Step 3: Implement** `StepBack.kt` and add `stepBacks` to `Profile` (last parameter, defaulted).
- [ ] **Step 4: Run** the same command — expected: PASS.
- [ ] **Step 5: Commit** `git commit -m "Add per-exercise step back to the engine"`

---

### Task 2: Cap rules, week review and start BPMs use each exercise's cap

**Files:**
- Modify: `engine/src/main/kotlin/com/doublebasshero/engine/Progression.kt` (`StartBpms`, `WeeklyReview`, `CapRules`)
- Test: `engine/src/test/kotlin/com/doublebasshero/engine/StepBackTest.kt`

**Interfaces:**
- Consumes: Task 1 `StepBacks.cap`, `StepBack.since`.
- Produces (all new parameters defaulted, so existing callers compile unchanged):
  - `StartBpms.get(map, level, trueBpm, exercise, dayType, cap: Int = level.cap): Int` — coerced to `cap`
  - `CapRules.latestTop(level, type, ex, history, stepBacks: Map<Exercise, StepBack> = emptyMap()): Int?`
  - `CapRules.atCap(level, type, history, stepBacks = emptyMap()): Set<Exercise>` — against `StepBacks.cap`
  - `CapRules.converts(level, type, history, stepBacks = emptyMap()): Boolean`
  - `CapRules.benchmarkUnlocked(level, week, stepBacks = emptyMap()): Boolean` — always false while `stepBacks` is non-empty
  - `CapRules.comebackUnlocked(level: Level, ex: Exercise, stepBacks: Map<Exercise, StepBack>, week: List<SessionResult>): Boolean` — false when `ex` is not stepped back; otherwise the benchmark rule on `ex` alone against its own cap
  - `WeeklyReview.recommend(level, trueBpm, startBpms, week, stepBacks = emptyMap())` — `from` capped at the exercise's cap
  - `WeeklyReview.apply(startBpms, recommendations, cap: (Exercise) -> Int, chosen = emptyMap())`, keeping the `cap: Int` overload delegating to it
- Rule for "counts" (one private helper, used by `latestTop`, `comebackUnlocked` and `recommend`): for a stepped-back exercise, a result counts only if `session.date >= since` **and** `result.topBpm <= its cap`. Non-stepped-back exercises: unchanged.

- [ ] **Step 1: Write the failing tests** (add to `StepBackTest`; reuse a `session(date, type, sets)` helper like `ProgressionTest`'s, at level 4):

```kotlin
@Test fun `stepped-back exercise is at its own cap, older results ignored`() {
    val sb = mapOf(hd to StepBack(1, day))
    val before = session(day.minusDays(2), DayType.SPEED) { clean(105, 110, 119) }        // all at level cap
    val sameDay = session(day, DayType.HYBRID) { if (it == hd) clean(101, 104, 105) else clean(113, 116, 119) }
    val after = session(day.plusDays(1), DayType.SPEED) { if (it == hd) clean(91, 95, 99) else clean(111, 115, 119) }
    assertEquals(l4.exercises.toSet() - hd, CapRules.atCap(l4, DayType.SPEED, listOf(before), sb), "105–119 before the step back don't count")
    assertFalse(CapRules.converts(l4, DayType.HYBRID, listOf(sameDay), sb), "105 on the same day is above 99: doesn't count")
    assertTrue(CapRules.converts(l4, DayType.SPEED, listOf(before, after), sb))
}

@Test fun `comeback unlocks on its own cap; benchmark stays locked`() {
    val sb = mapOf(hd to StepBack(1, day))
    val week = listOf(2, 4, 5).map { d -> session(day.plusDays(d.toLong()), DayType.ENDURANCE) { if (it == hd) clean(95, 97, 99) else clean(115, 117, 119) } }
    assertTrue(CapRules.comebackUnlocked(l4, hd, sb, week))
    assertFalse(CapRules.comebackUnlocked(l4, Exercise.FLOOR_HIP, sb, week), "not stepped back")
    assertFalse(CapRules.benchmarkUnlocked(l4, week, sb))
    val shaky = week.dropLast(1) + session(day.plusDays(5), DayType.ENDURANCE) { if (it == hd) listOf(SetResult(95, CLEAN, 2), SetResult(97, SHAKY, 0), SetResult(97, SHAKY)) else clean(115, 117, 119) }
    assertFalse(CapRules.comebackUnlocked(l4, hd, sb, shaky))
}

@Test fun `week review caps a stepped-back exercise at its own cap`() {
    val sb = mapOf(hd to StepBack(1, day))
    val starts = mapOf(StartKey(hd, DayType.SPEED) to 97)
    val week = listOf(session(day.plusDays(1), DayType.SPEED) { clean(97, 99, 99, delta = 8) })
    val recs = WeeklyReview.recommend(l4, 112, starts, week, sb)
    val applied = WeeklyReview.apply(starts, recs, { StepBacks.cap(l4, it, sb) })
    assertEquals(99, applied[StartKey(hd, DayType.SPEED)])
    assertEquals(99, StartBpms.get(mapOf(StartKey(hd, DayType.SPEED) to 105), l4, 112, hd, DayType.SPEED, cap = 99))
}
```

- [ ] **Step 2: Run** `JAVA_HOME=~/jdk17 ./gradlew :engine:test --tests '*StepBackTest*'` — expected: compilation FAIL (unknown `stepBacks` parameter / `comebackUnlocked`).
- [ ] **Step 3: Implement** the signatures above in `Progression.kt`.
- [ ] **Step 4: Run** `JAVA_HOME=~/jdk17 ./gradlew :engine:test` — expected: all PASS (existing tests unchanged).
- [ ] **Step 5: Commit** `git commit -m "Judge each exercise against its own cap"`

---

### Task 3: Boss fight and comeback test in the session runner

**Files:**
- Modify: `engine/src/main/kotlin/com/doublebasshero/engine/Session.kt`
- Test: `engine/src/test/kotlin/com/doublebasshero/engine/BossFightTest.kt` (create)

**Interfaces:**
- Consumes: Task 1 `StepBacks.cap`, `StepBacks.comebackBpm`; Task 2 `StartBpms.get(..., cap)`.
- Produces:
  - `PlannedExercise.cap: Int = 0` (0 = the plan's level cap, older snapshots), `PlannedExercise.comebackBpm: Int? = null`
  - `SessionPlan.capOf(ex: Exercise): Int`
  - `SessionBuilder.build(..., stepBacks: Map<Exercise, StepBack> = emptyMap(), comebacks: Set<Exercise> = emptySet())` — each exercise's `cap = StepBacks.cap(...)`, start coerced to it; an exercise in `comebacks` gets `comebackBpm = StepBacks.comebackBpm(...)` and is added to the balancer's `capped` set (never the weak spot that day)
  - `SessionBuilder.benchmark(...)`: `placement = true` → `exercises` empty (unchanged); `placement = false` (boss fight) → `level.exercises.map { PlannedExercise(it, sets = 1, startBpm = bpm) }`
  - `Step.BenchmarkTest(val bpm: Int, val exercise: Exercise? = null, val index: Int = 1, val count: Int = 1)`
  - `Step.ComebackTest(val exercise: Exercise, val bpm: Int, val exerciseIndex: Int, val exerciseCount: Int)`
  - `Step.Rest(..., val test: Boolean = false)` — a rest after a 4:00 test: answer Yes/No instead of rating
  - `RunnerState.tests: Map<Exercise, Boolean> = emptyMap()`
  - `SessionRunner.answerTest(state: RunnerState, passed: Boolean): RunnerState` — only on a `Rest` with `test = true`; sets `tests[ratedExercise]`
  - `SessionRunner.bossWon(state: RunnerState): Boolean` — benchmark plan with exercises, every one answered `true`
  - `SessionRunner.advance`: leaving a boss-fight test rest whose answer is not `true` jumps to the end (`index = steps.size`)
- Steps layout:
  - Boss fight: warm-up, then per exercise `BenchmarkTest(bpm, ex, i + 1, n)` + `Rest(if last FINAL else SWITCH_EXERCISE, ex, null, test = true)`.
  - Placement (no exercises): warm-up skipped as today, single `BenchmarkTest(bpm)`, no rest (unchanged).
  - Normal session: an exercise with `comebackBpm` gets `ComebackTest(ex, bpm, i + 1, n)` + `Rest(if last FINAL else SWITCH_EXERCISE, ex, null, test = true)` in place of its sets.
- `ComebackTest` is timed (`Benchmark.DURATION_SEC`), plays `step.bpm`, pattern `Patterns.forDay(DayType.BENCHMARK)`, logs nothing in `sets`. `defaultNext` and `projectedTop` use `plan.capOf(ex)`.

- [ ] **Step 1: Write the failing tests** in `BossFightTest`:

```kotlin
@Test fun `boss fight plays every exercise for 4 minutes`() {
    val plan = SessionBuilder.benchmark(l4, 120, 112, placement = false)
    val tests = SessionRunner.steps(plan).filterIsInstance<Step.BenchmarkTest>()
    assertEquals(l4.exercises, tests.map { it.exercise }); assertTrue(tests.all { it.bpm == 120 })
    val rests = SessionRunner.steps(plan).filterIsInstance<Step.Rest>()
    assertEquals(listOf(SWITCH_EXERCISE, SWITCH_EXERCISE, SWITCH_EXERCISE, FINAL), rests.map { it.kind }); assertTrue(rests.all { it.test })
    assertEquals(1, SessionRunner.steps(SessionBuilder.benchmark(Levels.byNumber(8), 200, 190, false)).count { it is Step.BenchmarkTest })
    assertEquals(listOf(Step.BenchmarkTest(112)), SessionRunner.steps(SessionBuilder.benchmark(l4, 112, 112, placement = true)), "placement unchanged")
}

@Test fun `boss fight ends at the first failed exercise`() {
    var s = playTo<Step.Rest>(SessionRunner.start(SessionBuilder.benchmark(l4, 120, 112, false)))  // after Floor Hip
    s = SessionRunner.advance(SessionRunner.answerTest(s, true)); s = playTo<Step.Rest>(s)       // after Floor Heel-Up
    s = SessionRunner.advance(SessionRunner.answerTest(s, false))
    assertTrue(s.finished); assertFalse(SessionRunner.bossWon(s))
}

@Test fun `boss fight won when every exercise is clean`() { /* answer true 4 times → finished && bossWon */ }

@Test fun `comeback test replaces the exercise's sets`() {
    val sb = mapOf(hd to StepBack(1, day, true))
    val plan = SessionBuilder.build(l4, DayType.SPEED, DayType.SPEED, 112, emptyMap(), emptyMap(), false, false, stepBacks = sb, comebacks = setOf(hd))
    val steps = SessionRunner.steps(plan)
    assertEquals(listOf(Step.ComebackTest(hd, 100, 3, 4)), steps.filterIsInstance<Step.ComebackTest>())
    assertTrue(steps.none { it is Step.Work && it.exercise == hd })
    // unanswered → not passed
    val s = playTo<Step.Rest>(SessionRunner.start(plan)) { it is Step.Rest && it.test }
    assertNull(SessionRunner.advance(s).tests[hd])
}

@Test fun `stepped-back exercise ramps up to its own cap`() {
    val plan = SessionBuilder.build(l4, DayType.SPEED, DayType.SPEED, 112, emptyMap(), emptyMap(), false, false, stepBacks = mapOf(hd to StepBack(1, day)))
    assertEquals(99, plan.capOf(hd)); assertEquals(99, plan.exercises.first { it.exercise == hd }.startBpm, "112 coerced to 99")
    // a Clean set at 99 stays at 99
}

@Test fun `old snapshot without the new fields still decodes`() {
    val old = """{"plan":{"level":4,"dayType":"BENCHMARK","slot":"SPEED","deload":false,"warmupBpm":72,"withWarmup":true,"exercises":[],"benchmarkBpm":120},
                 "steps":[{"type":"com.doublebasshero.engine.Step.BenchmarkTest","bpm":120}],"index":0,"bpm":{},"nextBpm":{},"sets":{}}"""
    val r = Json { ignoreUnknownKeys = true }.decodeFromString(RunnerState.serializer(), old)
    assertEquals(Step.BenchmarkTest(120), r.step); assertEquals(ResumeAction.DROP_BENCHMARK, ResumePolicy.decide(r.plan, now, now))
}
```

`playTo<T>(state, pred)` is a small test helper: `advance` until the current step matches. Exact JSON shape: if the class discriminator differs, build `old` by encoding a current `RunnerState` and deleting the new keys.

- [ ] **Step 2: Run** `JAVA_HOME=~/jdk17 ./gradlew :engine:test --tests '*BossFightTest*'` — expected: compilation FAIL.
- [ ] **Step 3: Implement** in `Session.kt`.
- [ ] **Step 4: Run** `JAVA_HOME=~/jdk17 ./gradlew :engine:test` — expected: all PASS.
- [ ] **Step 5: Commit** `git commit -m "Play every exercise in the boss fight; add the comeback test step"`

---

### Task 4: Calendar schedules comeback tests and uses own caps

**Files:**
- Modify: `engine/src/main/kotlin/com/doublebasshero/engine/Calendar.kt`
- Test: `engine/src/test/kotlin/com/doublebasshero/engine/CalendarTest.kt`

**Interfaces:**
- Consumes: Tasks 1–3.
- Produces:
  - `TrainingCalendar.comebackDay(ex: Exercise): LocalDate?` — null unless `profile.stepBacks[ex]?.comebackUnlocked`; else the first fresh day in the next 28 (same predicate as `benchmarkDay`: `canStart && !deload && previous day not training`), and on a no-pedals day only if `ex in NoPedals.exercises(level)`; never the benchmark day
  - `TrainingCalendar.comebacksOn(date: LocalDate): Set<Exercise>`
  - `rawDay`, `balancedSets`, `buildSession` pass `profile.stepBacks` to `CapRules.converts` / `atCap` / `SessionBuilder.build`; `buildSession` also passes `comebacks = comebacksOn(date)` (empty on deload)
- Extract the shared fresh-day predicate into one private function used by `benchmarkDay` and `comebackDay`.

- [ ] **Step 1: Write the failing tests** (CalendarTest, `today` = Wed 2026-10-21, rest days Thu + Sun):

```kotlin
@Test fun `comeback test on the next fresh day`() {
    val sb = mapOf(Exercise.FLOOR_HEEL_DOWN to StepBack(1, LocalDate.of(2026, 10, 12), true))
    val c = cal(p = profile.copy(stepBacks = sb))
    val day = c.comebackDay(Exercise.FLOOR_HEEL_DOWN)!!
    assertEquals(LocalDate.of(2026, 10, 23), day, "Friday, after the Thursday rest")
    assertEquals(Step.ComebackTest(Exercise.FLOOR_HEEL_DOWN, 100, 3, 4), SessionRunner.steps(c.buildSession(day, emptyMap())!!).filterIsInstance<Step.ComebackTest>().single())
    assertNull(cal(p = profile.copy(stepBacks = sb.mapValues { it.value.copy(comebackUnlocked = false) })).comebackDay(Exercise.FLOOR_HEEL_DOWN))
}

@Test fun `pedal comeback waits for pedals, floor comeback doesn't`() {
    val p = profile.copy(noPedals = true, stepBacks = mapOf(
        Exercise.PEDAL_NORMAL to StepBack(1, LocalDate.of(2026, 10, 12), true),
        Exercise.FLOOR_HEEL_DOWN to StepBack(1, LocalDate.of(2026, 10, 12), true)))
    val c = cal(p = p)
    assertNull(c.comebackDay(Exercise.PEDAL_NORMAL)); assertEquals(LocalDate.of(2026, 10, 23), c.comebackDay(Exercise.FLOOR_HEEL_DOWN))
}

@Test fun `Speed converts when every exercise is at its own cap`() {
    // heel-down stepped back since 10-12; Monday 10-19 Speed: heel-down top 99, others 119 → next Monday is Endurance
}
```

(Check the expected dates against the week produced for `restDays = setOf(3, 6)` before asserting; adjust if the fresh day differs.)

- [ ] **Step 2: Run** `JAVA_HOME=~/jdk17 ./gradlew :engine:test --tests '*CalendarTest*'` — expected: FAIL (`comebackDay` unresolved).
- [ ] **Step 3: Implement** in `Calendar.kt`.
- [ ] **Step 4: Run** `JAVA_HOME=~/jdk17 ./gradlew :engine:test` — expected: all PASS.
- [ ] **Step 5: Commit** `git commit -m "Schedule comeback tests on the next fresh day"`

---

### Task 5: Data layer — migration 4 → 5 and repository actions

**Files:**
- Modify: `app/src/main/java/com/doublebasshero/data/Db.kt`, `app/src/main/java/com/doublebasshero/data/Repository.kt`
- Generated: `app/schemas/com.doublebasshero.data.DbhDatabase/5.json`

**Interfaces:**
- Consumes: Task 1 `StepBacks.encode/decode/stepBack/startBpmsAfterStepBack/afterComeback`; Task 2 `CapRules.benchmarkUnlocked(..., stepBacks)`, `CapRules.comebackUnlocked`, `WeeklyReview.recommend/apply(..., stepBacks / cap fn)`.
- Produces:
  - `ProfileEntity.stepBacks: String` with `@ColumnInfo(defaultValue = "")`; `SessionEntity.comeback: String` with `@ColumnInfo(defaultValue = "")` (`"FLOOR_HEEL_DOWN:1"` = passed, `:0` = not passed)
  - `MIGRATION_4_5`: `ALTER TABLE profile ADD COLUMN stepBacks TEXT NOT NULL DEFAULT ''` and `ALTER TABLE session ADD COLUMN comeback TEXT NOT NULL DEFAULT ''`; database `version = 5`
  - `ProfileEntity.toProfile()` fills `stepBacks = StepBacks.decode(stepBacks)`
  - `Repository.stepBack(ex: Exercise, today: LocalDate = LocalDate.now())` — new step backs, saves that exercise's three start BPMs from `startBpmsAfterStepBack`, sets `benchmarkUnlocked = false`
  - `Repository.applyComebacks(results: Map<Exercise, Boolean>, date: LocalDate)` — folds `afterComeback` over the results; exercises in a played comeback test but missing from `results` count as `false`
  - `Repository.benchmarkResult(date, passed, bpm, slot, startedAt, results: Map<Exercise, Boolean> = emptyMap())` — boss results saved in `setsJson` as one `SetResult(bpm, CLEAN | BROKEN)` per played exercise
  - `rollover`: unlock per stepped-back exercise with `CapRules.comebackUnlocked` on the same weeks that can unlock the benchmark (non-deload); `benchmarkUnlocked` uses the step backs
  - `retest`: `stepBacks = ""`
  - `AppData.review` passes the step backs; `acceptReview` applies with `{ StepBacks.cap(level, it, stepBacks) }`

- [ ] **Step 1: Implement** the changes above.
- [ ] **Step 2: Run** `JAVA_HOME=~/jdk17 ./gradlew :engine:test :app:assembleDebug` — expected: BUILD SUCCESSFUL and `app/schemas/.../5.json` created with both new columns.
- [ ] **Step 3: Commit** `git add app/schemas app/src/main/java/com/doublebasshero/data && git commit -m "Store step backs and comeback results (migration 4 to 5)"`

---

### Task 6: Player — boss fight and comeback test

**Files:**
- Modify: `app/src/main/java/com/doublebasshero/session/SessionController.kt`, `SessionService.kt`, `app/src/main/java/com/doublebasshero/ui/PlayerScreen.kt`, `AppViewModel.kt`

**Interfaces:**
- Consumes: Task 3 steps and `answerTest`/`bossWon`; Task 5 `applyComebacks`, `benchmarkResult(..., results)`.
- Produces:
  - `SessionController.answerTest(passed: Boolean)` — answers, persists; on a boss-fight rest a "No" then `advance()` ends the fight (engine jumps to the end)
  - Count-in 4 and the "set done" chime for `ComebackTest` too; voice: `"Comeback test. ${ex.title}. Four minutes at ${bpm}."`, boss: `"Boss fight. ${ex.title}. Four minutes at ${bpm}."`
  - `finish()`: boss fight → `Outcome.BENCHMARK` as today; normal session → also `repo.applyComebacks(runner.tests restricted to comeback exercises, date)` and stores them in `SessionEntity.comeback`. The interrupted-session paths in `AppViewModel` that save a partial session (`SAVE_PARTIAL`, `saveInterrupted`) apply them too.
  - Copy (exact): header `"Boss fight · Exercise 2/4 · 4:00"` / title exercise name; `"Comeback test · 4:00"`; test rest question `"Clean for all 4 minutes?"` with buttons `"Yes, clean"` / `"No, it broke down"`; Ready is disabled until answered on a boss-fight rest (on a comeback rest Ready is allowed and counts as not passed).
  - `BenchmarkResult`: placement keeps today's Yes/No screen; boss fight shows `"Boss fight won"` or `"Boss fight lost"` with each exercise's result and a Continue button calling `vm.benchmarkResult(SessionRunner.bossWon(runner))`, which passes `runner.tests` as `results`.
  - Summary: a comeback exercise shows `"COMEBACK PASSED · back to LV n"` or `"COMEBACK NOT PASSED"` instead of set chips.
  - Every `when (step)` in `SessionService` / `PlayerScreen` handles `ComebackTest` (notification text `"Comeback test · 4:00"`).

- [ ] **Step 1: Implement** the changes above.
- [ ] **Step 2: Run** `JAVA_HOME=~/jdk17 ./gradlew :engine:test :app:assembleDebug` — expected: BUILD SUCCESSFUL.
- [ ] **Step 3: Commit** `git commit -m "Play the boss fight and comeback tests in the player"`

---

### Task 7: Levels and Today screens

**Files:**
- Modify: `app/src/main/java/com/doublebasshero/ui/OtherScreens.kt` (`LevelsScreen`), `TodayScreen.kt`, `AppViewModel.kt`

**Interfaces:**
- Consumes: Task 4 `comebackDay`, `comebacksOn`; Task 5 `Repository.stepBack`; Task 1 `StepBacks.*`.
- Produces:
  - `AppViewModel.stepBack(ex: Exercise)` — calls the repository, reschedules reminders.
  - Levels, benchmark card: subtitle `"Boss fight: every exercise, 4 minutes of non-stop 16ths at ${bpm}, clean form."`; while any exercise is stepped back: `"Locked while an exercise is stepped back."`
  - Levels, one row per current-level exercise: `"${last ?: "—"} / ${cap}"` or `AT CAP` against its own cap; stepped back: chip `"LV ${n} · cap ${cap}"` and `"Comeback test at ${bpm}: ${day label | "locked until it's at ${cap} on Endurance days, clean"}"`; a `"Step back one level"` ghost button when `canStepBack`.
  - Confirm modal (exact): title `"Step back ${ex.title}?"`; body `"${ex.title} goes back to level ${n}: start BPMs ${min}, cap ${max}. Comeback test at ${max + 1} to return. The other exercises stay at level ${level}."`; buttons `"Step back"` / `"Cancel"`.
  - Retest modal "Resets" line adds `"every step back"`.
  - Today: benchmark description `"Warm-up, then 4:00 of non-stop 16ths at ${bpm} on each exercise: ${titles}. All clean to level up."`; session card row for a comeback exercise `"${title}  Comeback test · 4:00 at ${bpm}"`; Start button `"Start boss fight"` for benchmark days.

- [ ] **Step 1: Implement** the changes above.
- [ ] **Step 2: Run** `JAVA_HOME=~/jdk17 ./gradlew :engine:test :app:assembleDebug` — expected: BUILD SUCCESSFUL.
- [ ] **Step 3: Commit** `git commit -m "Step back from the level map; show comeback tests and the boss fight"`

---

### Task 8: Verify on the emulator and update PLAN.md

**Files:**
- Modify: `docs/PLAN.md` (Status), `docs/DESIGN.md` (status line: implemented)

- [ ] **Step 1:** Install over the current v4 data on the Genymotion emulator (`adb 127.0.0.1:6555`), `JAVA_HOME=~/jdk17 ./gradlew :app:installDebug`. Expected: app opens, profile and history intact (migration 4 → 5).
- [ ] **Step 2:** Levels → Floor Heel-Down → Step back one level → confirm. Expected: row shows `LV 3 · cap 99`, Today's session shows Heel-Down starting at 80, benchmark card says locked.
- [ ] **Step 3:** Screenshot the Levels screen and Today, and check the boss-fight copy on a benchmark-day preview if one is reachable.
- [ ] **Step 4:** Update `docs/PLAN.md` Status (`Since then: boss fight with every exercise; per-exercise step back with comeback tests (migration 4 → 5).`) and the DESIGN.md status line.
- [ ] **Step 5: Commit** `git commit -m "Document boss fight and step back as implemented"`
