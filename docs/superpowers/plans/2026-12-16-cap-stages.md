# Cap Stages Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** An exercise stuck at its cap gets harder by stages (Speed longer bursts, Hybrid half-bar switches then 75% 16ths, Endurance longer sets) instead of faster.

**Architecture:** Stages live next to start BPMs: one per exercise and progressing day type (`Map<StartKey, Int>` in the engine, a `capStage` column in `start_bpm`), so every reset of start BPMs resets them too. The week review moves them; the session builder puts each exercise's stage in the plan; patterns become one entry per quarter beat so the metronome can accent mid-bar changes.

**Tech Stack:** Kotlin, pure `:engine` module (JUnit), Android app (Compose, Room).

**Spec:** [docs/DESIGN.md §3.9b](../../DESIGN.md) (plus the §6.3, §6.4b, §6.11, §5.2 lines added with it).

## Global Constraints

- Docs, app strings and commit messages in English.
- Stages: Speed max 2, Hybrid max 2, Endurance max `(240 − level.setDurationSec) / 60` (levels 1–5: 2, 6–9: 1, 10: 0).
- No stage in deload sessions; deload weeks are never reviewed, so they don't move it.
- A stage exists only when the start BPM is at the exercise's own cap (`StepBacks.cap`).
- Saved snapshots and DB rows from older versions must still load (new fields default to 0).
- Gradle runs on `~/jdk17` (`JAVA_HOME=~/jdk17`).

## Review Focus

- A Broken week at stage > 0: BPM must stay at the cap (delta 0) and the stage drops by one; at stage 0 the usual −step applies.
- The user picks a start below the cap in the review → stage 0 even if the recommendation raised it.
- Step back / comeback rows are upserted with `capStage = 0` → stage resets for that exercise only.
- A Speed slot converted to Endurance uses the exercise's Endurance stage, not its Speed stage.
- An interrupted session saved before this version (no `capStage` in its `PlannedExercise`) resumes at stage 0.

---

### Task 1: Stage table and per-beat patterns (engine)

**Files:**
- Modify: `engine/src/main/kotlin/com/doublebasshero/engine/Model.kt` (`Patterns`, new `CapStages`)
- Test: `engine/src/test/kotlin/com/doublebasshero/engine/CapStageTest.kt` (create)

**Interfaces:**
- Produces:
  - `object CapStages { fun max(level: Level, type: DayType): Int; fun setDurationSec(level: Level, type: DayType, stage: Int): Int }`
  - `Patterns.beats(type: DayType, stage: Int = 0): List<BarKind>`: one entry per quarter beat. `Patterns.forDay` stays (bars, stage 0) for the day cards.

- [ ] **Step 1: Write failing tests** in `CapStageTest`:
  - `max`: level 4 → Speed 2, Hybrid 2, Endurance 2; level 6 → Endurance 1; level 10 → Endurance 0; Rest/Benchmark → 0.
  - `setDurationSec`: level 4 Endurance stage 0/1/2 → 120/180/240; level 6 Endurance stage 1 → 240; level 4 Speed stage 2 → 120 (only Endurance changes length).
  - `beats`: Speed stage 0 = 4×SIXTEENTHS + 12×REST; stage 1 = 8×SIXTEENTHS + 12×REST; stage 2 = 12×SIXTEENTHS + 12×REST. Hybrid stage 0 = 4×EIGHTHS + 4×SIXTEENTHS; stage 1 = `[E,E,S,S]`; stage 2 = `[E,S,S,S]`. Endurance any stage = `[S,S,S,S]`. Benchmark = `[S,S,S,S]`.
  - `beats(type, 0)` equals `forDay(type)` with each bar repeated 4 times, for every type.
- [ ] **Step 2: Run** `JAVA_HOME=~/jdk17 ./gradlew :engine:test --tests '*CapStageTest*'`: expect compile failure.
- [ ] **Step 3: Implement** `CapStages` and `Patterns.beats` in `Model.kt`. Stage is clamped to `0..max`.
- [ ] **Step 4: Run** the same command: PASS.
- [ ] **Step 5: Commit** together with the DESIGN.md changes: `Add cap stages to the design and the engine's stage table`.

### Task 2: Stages in the session plan and runner (engine)

**Files:**
- Modify: `engine/src/main/kotlin/com/doublebasshero/engine/Session.kt`, `engine/src/main/kotlin/com/doublebasshero/engine/Calendar.kt`
- Test: `engine/src/test/kotlin/com/doublebasshero/engine/CapStageTest.kt`

**Interfaces:**
- Consumes: `CapStages`, `Patterns.beats` (Task 1).
- Produces:
  - `PlannedExercise.capStage: Int = 0`
  - `SessionBuilder.build(..., capStages: Map<StartKey, Int> = emptyMap())`: an exercise gets `capStages[StartKey(ex, dayType)]` clamped to `CapStages.max`, only when not deload and its start BPM (before any raise) is ≥ its cap; else 0. Keyed by the played `dayType` (a converted Speed slot reads the Endurance stage).
  - `SessionPlan.setDurationSec(ex: Exercise): Int` = `CapStages.setDurationSec(level, dayType, stage of ex)`; `SessionRunner.hintSeconds` uses it for `Step.Work`.
  - `SessionRunner.pattern(state, step)` returns **beats**: `Patterns.beats(dayType, stage of step's exercise)` for Work; warm-up and tests return their single-bar kind × 4.
  - `TrainingCalendar.buildSession(date, startBpms, capStages: Map<StartKey, Int> = emptyMap())`.

- [ ] **Step 1: Write failing tests:**
  - Level 4 Hybrid, Floor Hip start 119, `capStages[Floor Hip, HYBRID] = 1` → its `capStage == 1`, `SessionRunner.pattern` on its Work step = `[E,E,S,S]`; Pedal Normal at 114 with stage 1 stored → `capStage == 0`.
  - Level 4 Endurance stage 2 at the cap → Work step `hintSeconds == 240`; other exercises 120.
  - Deload session with stage 2 stored → `capStage == 0`.
  - Speed slot converted (build with `dayType = ENDURANCE`, `slot = SPEED`): reads the ENDURANCE key.
  - Stepped-back exercise at its own cap 79 with stage 1 → stage 1.
  - A `RunnerState` JSON encoded without `capStage` decodes with `capStage == 0`.
- [ ] **Step 2: Run** `JAVA_HOME=~/jdk17 ./gradlew :engine:test --tests '*CapStageTest*'`: FAIL.
- [ ] **Step 3: Implement** in `Session.kt` and pass `capStages` through `Calendar.buildSession`.
- [ ] **Step 4: Run** `JAVA_HOME=~/jdk17 ./gradlew :engine:test`: all PASS (existing pattern tests updated to beats where they assert bars).
- [ ] **Step 5: Commit** `Play each exercise at its cap stage`.

### Task 3: Week review moves the stage (engine)

**Files:**
- Modify: `engine/src/main/kotlin/com/doublebasshero/engine/Progression.kt` (`Recommendation`, `WeeklyReview`)
- Test: `engine/src/test/kotlin/com/doublebasshero/engine/CapStageTest.kt`

**Interfaces:**
- Produces:
  - `Recommendation.stageFrom: Int = 0`, `Recommendation.stageTo: Int = 0`
  - `WeeklyReview.recommend(..., capStages: Map<StartKey, Int> = emptyMap())`
  - `WeeklyReview.stages(recommendations: List<Recommendation>, applied: Map<StartKey, Int>, cap: (Exercise) -> Int): Map<StartKey, Int>`: `stageTo` where the applied start is ≥ the cap, else 0.

- [ ] **Step 1: Write failing tests** (level 4, cap 119):
  - from 119, stage 0, week all Clean → `delta` as today (+3, capped by apply), `stageTo == 1`.
  - from 119, stage 2 Speed, all Clean → `stageTo == 2` (max).
  - from 119, stage 1, Shaky → `stageTo == 1`, delta 0; HeldBack → same.
  - from 119, stage 1, Broken → `delta == 0`, `stageTo == 0`; stage 0 Broken → `delta == -3` (Hybrid), `stageTo == 0`.
  - from 116, all Clean → `stageTo == 0` (wasn't at the cap this week).
  - No session → stage unchanged.
  - `stages`: applied start 113 for a rec with `stageTo == 1` → 0.
  - Stepped-back exercise at its own cap uses that cap.
- [ ] **Step 2: Run** `JAVA_HOME=~/jdk17 ./gradlew :engine:test --tests '*CapStageTest*'`: FAIL.
- [ ] **Step 3: Implement** in `WeeklyReview.recommend` and add `stages`.
- [ ] **Step 4: Run** `JAVA_HOME=~/jdk17 ./gradlew :engine:test`: PASS.
- [ ] **Step 5: Commit** `Move cap stages in the week review`.

### Task 4: Store stages (app data layer) + one-off seed

**Files:**
- Modify: `app/src/main/java/com/doublebasshero/data/Db.kt`, `app/src/main/java/com/doublebasshero/data/Repository.kt`
- Generated: `app/schemas/com.doublebasshero.data.DbhDatabase/7.json`

**Interfaces:**
- Consumes: `WeeklyReview.recommend/stages`, `buildSession(..., capStages)`.
- Produces: `StartBpmEntity.capStage` (`@ColumnInfo(defaultValue = "0") val capStage: Int = 0`), DB version 7, `AppData.capStages: Map<StartKey, Int>`.

- [ ] **Step 1:** Add the column, `MIGRATION_6_7` (`ALTER TABLE start_bpm ADD COLUMN capStage INTEGER NOT NULL DEFAULT 0`), version 7, register it.
- [ ] **Step 2:** `AppData.capStages` from the rows; `acceptReview` saves `bpm` and `WeeklyReview.stages(...)` together; every `buildSession` call (AppViewModel, TodayScreen, OtherScreens, `notificationDay`) passes `d.capStages`.
- [ ] **Step 3: One-off seed (temporary, removed in Task 6):** in `rollover`, after the `startRule < 2` block: `if (p.startRule < 3)`: take the latest week before the current one with ≥ 3 non-deload training sessions at the current level; build that week's starts from the first set of each exercise's first session per day type; `recommend(..., capStages = emptyMap())`; save each at-cap `stageTo` as `capStage` on the existing rows; set `startRule = 3`. `completeOnboarding` and `retest` set `startRule = 3`. Comment: `// One-off (Dec 2026): seeds stages from the last reviewed week. Remove once it has run.`
- [ ] **Step 4: Run** `JAVA_HOME=~/jdk17 ./gradlew :engine:test :app:assembleDebug`: builds, `7.json` generated.
- [ ] **Step 5: Commit** `Store cap stages (migration 6 to 7)` and, separately, `Seed cap stages once from the last reviewed week`.

### Task 5: Metronome, player, Today, review, Guide (app UI)

**Files:**
- Modify: `app/src/main/java/com/doublebasshero/audio/Metronome.kt`, `.../session/SessionController.kt` (if it slices patterns), `.../ui/PlayerScreen.kt`, `.../ui/TodayScreen.kt`, `.../ui/WeekScreens.kt`, `.../ui/GuideScreen.kt`

- [ ] **Step 1: Metronome:** `pattern` is beats. `clickFor`: kind = `beats[b % size]`; accent when `b % 4 == 0` or kind ≠ previous beat's kind; high if SIXTEENTHS, else low. Stage 0 sounds exactly as today.
- [ ] **Step 2: Player:** cue and `PatternCells` follow the current beat (one cell per bar for stage 0 as today; for Hybrid stages show the bar's 4 beats, for Speed stages one cell per bar of the 5- or 6-bar cycle). Under the exercise name: `At the cap · stage N` when `capStage > 0`.
- [ ] **Step 3: Today card:** set length from `plan.setDurationSec(ex)`; line text for a staged exercise: `"at the cap · stage N: <what>"` with `<what>` = `2 bars of 16ths` / `3 bars of 16ths` / `half-bar 8ths and 16ths` / `1 beat 8ths, 3 beats 16ths` / `3:00 sets` / `4:00 sets`. One helper `CapStages.describe(type, level, stage): String` in the engine (add a test for it in `CapStageTest`).
- [ ] **Step 4: Week review:** when `stageFrom != stageTo` or `stageTo > 0`, show `At the cap · stage A → B: <describe(B)>`; not editable.
- [ ] **Step 5: Guide:** new section "At the cap: harder, not faster" after "The cap and day conversion", table from `CapStages.describe`, Example: "Pedal Normal, Hybrid at 119 all Clean for a week → next week stage 1: 2 beats 8ths + 2 beats 16ths every bar".
- [ ] **Step 6: Verify on the emulator** (debug build, Genymotion `127.0.0.1:6555`): a Hybrid session with a staged exercise plays the low/high accents on beats 1 and 3 and shows the stage; Endurance stage set lasts 3:00.
- [ ] **Step 7: Run** `JAVA_HOME=~/jdk17 ./gradlew :engine:test :app:assembleDebug`; **commit** `Show and play cap stages`.

### Task 6: Install on the phone, then remove the seed

- [ ] **Step 1:** `JAVA_HOME=~/jdk17 ./gradlew :app:assembleRelease`, `adb -s b40c736f install -r app/build/outputs/apk/release/app-release.apk`, open the app.
- [ ] **Step 2: Check** Today/preview of Thu Dec 17 (Hybrid): Floor Hip and Pedal Normal show stage 1; Floor Heel-Up and Heel-Down don't.
- [ ] **Step 3:** Remove the seed block from `rollover` (keep `startRule = 3` in onboarding/retest, harmless). Build, run engine tests, commit `Remove the one-off cap stage seed`, install the release again.
