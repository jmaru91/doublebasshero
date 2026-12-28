# Double Bass Hero — Implementation Plan

Source of truth for the rules: [DESIGN.md](DESIGN.md). This file tracks how they become code.

## Stack

| Piece | Choice |
|---|---|
| Build | Gradle 8.7 wrapper, AGP 8.3.2, Kotlin 2.0.0, JDK 17 |
| UI | Jetpack Compose (BOM 2024.06), Material 3, Navigation Compose |
| Storage | Room 2.6 (KSP), kotlinx.serialization for the in-progress session snapshot |
| Audio | `AudioTrack` stream rendered sample by sample in a foreground service; Android TTS for voice prompts |
| Lock screen / headset | Session notification with actions, `MediaSessionCompat` for headset buttons |
| Notifications | `AlarmManager` (inexact) + boot receiver; one alarm per day event |
| Android | minSdk 26, target/compile 34 |

## Modules

- **`:engine`** (pure Kotlin/JVM, no Android): every training rule. Unit-tested on the JVM.
- **`:app`** (Android): data layer, metronome service, notifications, Compose screens.

## Phases

1. **Engine** — levels, exercises, patterns, warm-up (squats, Hand–Foot, floor version); week recommendation and re-planning (skips, unavailable days, make-up, busy-week priority); session builder with weakness balancing and deload; session runner (steps, per-set rating, ramp, crash-safe snapshot, resume after interruption); rating averages, weekly review, cap rules, benchmark unlock and scheduling; 3+1 cycle with short-week rule; retest rule; notification planner; calendar model that combines all of it.
2. **Data** — Room entities/DAOs, repository exposing the calendar model as flows.
3. **Metronome service** — sample-accurate quarter-note clicks with bar-type accent, chimes and rest cue in the same stream, TTS prompts, session notification with lock-screen actions, headset buttons, crash-safe snapshot after every step.
4. **Screens** — onboarding, Today, player (+ rest, rating, ramp, close dialog), summary, benchmark result, level up, week review, edit week, calendar, progress, levels, settings.
5. **Notifications** — reminder/missed/review/benchmark/cycle/rest-day scheduling, actions (Start, Not today), boot re-scheduling, permission flow.
6. **Polish** — low-battery warning, interrupted-session card, retest confirmation, accessibility pass.

Each phase ends with `./gradlew :engine:test :app:assembleDebug` green.

## Status

All six phases are implemented (v0.1.0). Verified on an Android 15 emulator: onboarding, Today, player (warm-up grids, Speed pattern, rest rating and ramp), close dialog with partial save, crash recovery after the app was killed mid-session, calendar, progress, levels, settings, edit week, lock-screen session notification, and a posted training reminder.

v0.2.0 adds no-pedals mode (engine rules + tests, database migration 1 → 2, Settings toggle with return date). Verified on the emulator, including the upgrade over v0.1.0 data.

Since then: first sets start at the True BPM (database migration 3 → 4 shifts start BPMs saved under the old rule once, keeping week-review adjustments); exercises with fewer sets than normal start higher; boss fight with every exercise of the level; per-exercise step back with comeback tests (database migration 4 → 5). Verified on the emulator: upgrade over v4 data, step back from the level map, Today showing the stepped-back exercise at its own start and cap.

Cap stages (§3.9b): at the cap an exercise gets harder instead of faster; stored next to the start BPMs (database migration 6 → 7). Verified on the emulator (Speed and Endurance stages on Today and in the player) and on the phone (Hybrid stage 1 after the upgrade).

One foot at a time (§3.13c): an option of no-pedals mode (database migration 7 → 8). Engine rules unit-tested; the migration, Today, the player and what the voice says (Speed and Endurance, with pauses) verified on the emulator.

Deload as full rest, and moved to another week (§3.12; database migration 8 → 9). Engine rules unit-tested; the migration over v8 data, Settings (toggle, move, limits, reset), Today, Edit this week, Calendar and the rollover after a moved rest week (with an edited database) verified on the emulator.

Rotating warm-up openers (§3.6) and the rest-day routine (§3.15; database migration 9 → 10), with animated figures. Engine rules unit-tested. The migration over v9 data is tested on the JVM. Not verified yet on a device: the routine screen, its voice and chimes, the figures in time with the metronome.

The routine is also offered after workouts, with settings and a Start button on the rest-day reminder (database migration 10 → 11, tested on the JVM).

Backup (§6.10): export and import as JSON. Round trip and refused files tested on the JVM; the file pickers not verified yet on a device.

GitHub Actions: tests and debug build on every push, release APK on a `v*` tag.

Not verified yet: audio and voice by ear, headset buttons, reminders firing at their real time, the week rollover on an actual Monday.

### Debug helper

Debug builds export the reminder receiver so a reminder can be posted on demand:

```
adb shell am broadcast -n com.doublebasshero/.notify.ReminderReceiver -a dbh.reminder.TEST
```
