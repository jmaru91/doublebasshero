# Double Bass Hero — Design Document

> Status: **v0.11** (implemented; see [PLAN.md](PLAN.md)). This is a living document: refine it until the rules are settled, then implement.
> Open questions, when there are any, are listed in §9.

---

## 1. Vision

An Android app for drummers who want to get **faster on double bass**.
It combines in one flow:

- A **metronome** that knows which exercise you are doing (bursts, intervals, non-stop).
- A **session guide** that walks you through warm-up, sets and rests.
- A **calendar** that plans the week and records every session.
- **Video-game style levels**, anchored to an objective benchmark.

The user should not have to think about *what* to do today or *how fast*. They open the app, see today's session, press **Start**, and the app guides them exercise by exercise. At the end they rate their form and the app proposes next week's BPM.

### Guiding principle

**Form is king and decides always.**
Every progression rule goes through the user's own form rating. If form does not hold, the BPM does not go up.

---

## 2. Glossary

| Term | Meaning |
|---|---|
| **True BPM** | The highest BPM at which the user can play **4 minutes of non-stop 16th notes with clean form**. Determines the level. |
| **Benchmark** | The 4-minute non-stop 16ths test. On Pedal Normal it finds the starting level (placement, retest). To level up it is the **boss fight**: every exercise of the level, 4 minutes each (§3.11). |
| **Level** | A True BPM range (1–10). Determines which exercises to do and how many sets. |
| **Quest** | A group of levels with a technical goal (Perfect Form, Floor Trio, 4-Stage Ankle Path, Endgame). |
| **Day type** | Speed, Hybrid, Endurance, Rest. Changes *how* the exercises are played, not *which* ones. |
| **Exercise** | A technical movement (Floor Hip, Floor Heel-Up, …, Pedal Normal). |
| **Set** | One timed block of an exercise (e.g. 2 min). |
| **Start BPM** | The BPM of the first set of an exercise, per exercise **and** per day type. Updated weekly. |
| **Ramp** | The BPM climbs **from one set to the next** of the same exercise. It stays fixed within a set. |
| **Cap** | The top BPM of the current level, or of the lower level a stepped-back exercise is on (§3.11c). No set ever goes above it. |
| **Step back** | One exercise moved back one or more levels, alone, to rebuild its form; the others stay (§3.11c). |
| **Comeback test** | 4 minutes of non-stop 16ths on a stepped-back exercise; passing it moves that exercise up one level (§3.11c). |
| **Cycle** | 3 hard weeks + 1 deload week, managed by the app. |
| **Deload week** | The easy 4th week of a cycle: recovery from muscular and nervous-system fatigue. |

---

## 3. Training rules

### 3.1 The three pillars

```
        03 FIRING RATE   ← how fast the CNS fires the muscles from a cold start (phosphagen system, 0–10 s)
        02 ENDURANCE     ← aerobic base; refills the phosphagen system faster
        01 FORM          ← the roots: without form nothing else grows
```

### 3.2 Day types

| Type | Metronome pattern | Intent | Rest |
|---|---|---|---|
| **Speed** ⚡ | 1 bar of 16ths, then 3 bars of rest, repeat | Fresh, zero fatigue, full recovery | Short between sets, long between exercises |
| **Hybrid** | 1 bar of 8ths, then 1 bar of 16ths, repeat | Intervals | Short between sets, long between exercises |
| **Endurance** ∞ | Non-stop 16ths | Little rest, fatigue on purpose | Short between sets, long between exercises |
| **Rest** | — | No leg work at all | — |

Reference split (Olympic pursuit rider): **70% endurance · 22% hybrid · 8% speed**.

### 3.3 The week

Every week has **1 Speed, 1 Hybrid, 3 Endurance, 2 Rest**, in the order **Speed → Hybrid → Endurance → Rest**.

The user does **not** pick from templates. The app **recommends** a week based on the days the user can rest, following these guidelines:

- Speed always comes right after a rest day, so it starts fresh.
- Speed, Hybrid and the first Endurance fall on consecutive days.
- The remaining Endurance days fill the other training days.

Examples of what the app produces:

```
Rest Thu + Sun   →   S  H  E  R  E  E  R
Rest Sat + Sun   →   S  H  E  E  E  R  R
Rest Mon + Fri   →   R  S  H  E  R  E  E
```

### 3.4 Levels

| Lvl | True BPM | Quest | Exercises (in order) | Sets | Session (ref.) |
|---|---|---|---|---|---|
| 1 | 60–69 | Q1 Perfect Form | Floor Hip · Floor Heel-Up · Floor Heel-Down · Pedal | 3 × 2 min ramp | 37:30 |
| 2 | 70–79 | Q1 Perfect Form | same | 3 × 2 min ramp | 37:30 |
| 3 | 80–99 | Q1 Perfect Form | same | 3 × 2 min ramp | 37:30 |
| 4 | 100–119 | Q2 Floor Trio | same | 3 × 2 min ramp | 37:30 |
| 5 | 120–139 | Q2 Floor Trio | same | 3 × 2 min ramp | 37:30 |
| 6 | 140–159 | Q3 4-Stage Ankle Path | Floor Elevated Taps · Pedal Elevated Taps · Pedal | 3 × 3 min ramp | 37:00 |
| 7 | 160–179 | Q3 4-Stage Ankle Path | same | 4 × 3 min ramp | 47:00 |
| 8 | 180–199 | Endgame | Pedal | 8 × 3 min ramp | 28:40 |
| 9 | 200–209 | Endgame | Pedal | 10 × 3 min ramp | 35:20 |
| 10 | 210–220 | Endgame | Pedal | 10 × 4 min ramp | 45:20 |

"Sets" are per exercise (Lvl 1: 4 exercises × 3 sets × 2 min = 24 min of work).

**Level up:** at level N with range `[min, max]`, passing the boss fight (every exercise of the level at `max + 1` BPM, §3.11) moves the user to level N+1.

### 3.5 Exercises

| # | Exercise | Trains | Levels |
|---|---|---|---|
| 01 | Floor Hip | Upper legs | 1–5 |
| 02 | Floor Heel-Up | Calf, the slow rotation | 1–5 |
| 03 | Floor Heel-Down | Calf and shin together, the fast rotation, feet planted | 1–5 |
| 04 | Floor Elevated Taps | Elevated ankle rotation, off the floor | 6–7 |
| 05 | Pedal Elevated Taps | Elevated ankle rotation, on the pedals | 6–7 |
| 06 | Pedal Normal | Full technique in normal playing position | 1–10, **always last** |

4-Stage Ankle Path (Quest 3): Heel-Down → Floor Elevated Taps → Pedal Elevated Taps → Normal Pedal Position.

### 3.6 Session structure

1. **Warm-up (~5:50; ~3:50 in deload weeks and no-pedals mode, the closing rest included):** a bodyweight opener away from the kit, then hands and feet together in 16ths.

   | # | Exercise | What | Metronome (quarters) | Length |
   |---|---|---|---|---|
   | 1 | **Opener** (one per session, in turn) | **15 squats** (2 clicks down, 2 up), or **16 reverse lunges** (same tempo, changing leg), or **32 jumping jacks** (one per click) and **8 squats** | **60**, at every level | ~1:00 |
   | – | **Sit at the kit** | the app waits for **Ready** | — | — |
   | 2 | **Hand–Foot 1** | 16ths: **right foot on the beat**, left hand on the snare in between | **True BPM** | 2:00 |
   | 3 | **Hand–Foot 2** | 16ths: **right hand on the snare on the beat**, left foot in between | **True BPM** | 2:00 |

   ```
   Hand–Foot 1   feet  R . R . R . R . | …    snare . L . L . L . L | …
   Hand–Foot 2   feet  . L . L . L . L | …    snare R . R . R . R . | …
   ```

   - **Why at the True BPM:** each foot plays 8ths, as in the True BPM test, but for 2 minutes instead of 4 and with a hand in between: clearly lighter for the legs than the test, without tiring them before the sets.
   - **Deload weeks and no-pedals mode** play the **floor version**: the same exercises, the foot tapping on the floor (toe taps, heel down), the hand on the snare or on the thigh, **1:00 per Hand–Foot at 85% of the True BPM** (at 117: 99). The deload is for recovery, and it works without a kit.
   - **Whole bars, never cut mid-pattern:** each Hand–Foot plays the fewest whole bars that fill its time (2:00 at 117: 59 bars, 2:01).
   - **Count-in:** one bar (4 clicks) before every exercise, so you switch pattern cleanly.
   - **Sit at the kit** waits for you: nothing starts until you tap **Ready**, then a **10 s countdown** ("Starting in 10", with **Start now**) and Hand–Foot 1 begins, so you are in position with your feet on the pedals. In the floor version it reads **Sit down**.
   - **Same for every session with a warm-up:** normal sessions, deload, the boss fight, and the re-warm-up after an interruption (§6.3b). The placement test has none.
   - **Short rest after the warm-up:** 20 s, like a rest between sets (§3.6): it counts down and the first exercise starts by itself. Part of the warm-up (an interruption there starts the warm-up over, §6.3b).
   - Total: about **5:30 + the sit-down** at every level (Hand–Foot is timed), floor version about **3:30 + the sit-down**.

   - **Openers take turns by date.** No jumping jacks on Speed days, and always squats before the boss fight: the calves must be fresh. No calf or tibialis raises: Floor Heel-Up and Heel-Down already work those muscles.

   On screen: the opener shows an **animated figure** and a big cue (**Down / Up**, **Out / In**) following the clicks, and "Rep 3 of 15". **Hand–Foot** is shown as **drum notation**: one bar of 16ths on a 5-line staff, kick in the first space and snare in the third, one stem-up voice with the 16ths beamed by beat, **R** or **L** under each note (feet in their colour, hands in white), and the note being played highlighted, following the metronome (four per click), with "Bar 12 of 59".

   The other exercises in the PDF (Sticking, Solo Leg, Interval, Burst, Endurance) are not used: the day types replace Interval, Burst and Endurance.
2. **Exercises** in the level's order, Pedal Normal last, each played with the day type's pattern. Every day type, Endurance included, uses the level table's sets with a ramp (no single long set).
3. **Rests** are fixed timers: the app counts down, and when the time is up the next set starts on its own (with its count-in), so the user never has to get up or change posture to tap a button.
   - The set's rating (or the test's "Clean for all 4 minutes?") is still **required**: rated before the end, the next set starts at 0:00; not rated by then, the rest holds at 0:00 ("rate your set to go on", and the voice says "Rate your set.") and the set starts as soon as it is rated.
   - **Ready** starts the next set right away (once rated). **Pause** freezes the countdown, **Resume** picks it up where it stopped.
   - The **last rest** of the session (rate, then the summary) and the rest after a **lost boss fight** don't move on by themselves: they wait for **See summary** / **See result**.

| Block | Length |
|---|---|
| Warm-up | ~5:50 (§3.6) |
| After the warm-up, before the first exercise | short, **20 s** |
| Between sets of the same exercise | short, **20 s** (every day type) |
| Between exercises | long, **1:00** |

The course's sessions used a long rest of ~2:50; ours is shorter. Session duration: ~35 min at level 4, warm-up included (the sit-down is counted as 20 s).

### 3.6b Starting BPMs

At placement (and after every level-up or retest) every exercise and day type **starts at the True BPM** (never above the cap); the ramp then climbs from there during the session. From then on the weekly review moves the start BPMs.

### 3.7 Ramp within a session

- Set 1 is played at the **start BPM** for that exercise and day type.
- After **each set** the user rates its form (Clean / Shaky / Broken) on the rest screen.
- The rating alone sets the next set's BPM; the user doesn't choose the step. The steps depend on the day type:

  | Set rating | Endurance | Hybrid | Speed |
  |---|---|---|---|
  | Clean **and** the previous set of the same exercise was Clean too (you're strong enough to push) | **+4** | **+6** | **+8** |
  | Clean | **+2** | **+3** | **+4** |
  | Shaky | **+0** | **+0** | **+0** |
  | Broken | **+0** | **−3** | **−4** |

  - The rating is **required**: Ready stays locked on the rest screen until a rating is picked (the lock-screen notification offers the three ratings, so this works with the screen off too). Until then the "Next set" preview assumes Clean for the single step, never for the double one.
- No set ever goes above the **cap**.

Speed and Hybrid climb faster because fatigue doesn't build up there: on Speed days you play 1 bar and rest 3, so the limit is pure speed, not stamina. Hybrid sits in between. Endurance keeps small steps because fatigue is the point. With big steps it is easier to overshoot, so on Speed and Hybrid days a Broken set steps back one step instead of holding the BPM.

A side effect: Speed (and Hybrid) reach the level's cap sooner, so they start getting harder by stages sooner (§3.9b). They never turn into Endurance days (§3.9).

The ramp regulates itself on high levels. At levels 8–10 there are 8–10 sets of the same exercise, so a fixed step would push the last sets far above the start (+2 per set = +14 to +18 BPM). Here the climb stops as soon as a set is rated Shaky or Broken, and the level's cap stops it in any case.

### 3.8 Weekly progression

The app **recommends** next week's start BPMs from what happened in each session; the user does not pick them session by session. Progression is tracked separately for each exercise and for each day type (Speed, Hybrid, Endurance).

What each session records, per exercise:
- the form rating of every set (Clean / Shaky / Broken);
- the BPM of every set (the ramp follows the ratings).

**Exercise rating for a session** = the average of its set ratings (Clean = 2, Shaky = 1, Broken = 0):

| Average | Session rating |
|---|---|
| ≥ 1.5 | ✅ Clean |
| ≥ 0.75 | ⚠️ Shaky |
| < 0.75 | ❌ Broken |

The ramp makes the last sets the hardest; averaging over all sets keeps one Broken top set from dragging the whole exercise down.

At the end of the week, for each exercise and day type, the app looks at all of that week's sessions (1 for Speed, 1 for Hybrid, 3 for Endurance) and applies this rule (confirmed):

| This week | Endurance | Hybrid | Speed |
|---|---|---|---|
| Any session rated ❌ Broken | −2 | −3 | −4 |
| Any ⚠️ Shaky session, or any Shaky/Broken set before the last one | +0 | +0 | +0 |
| All ✅ Clean | +2 | +3 | +4 |
| All ✅ Clean **and** the ramp gave its double step (+4 / +6 / +8) in most sessions | +4 | +6 | +8 |

The weekly steps are the same as the day type's ramp steps (§3.7).

The result is capped at the level's maximum BPM. The user sees the recommendations in a **week review** and can accept them or adjust any of them: form decides, and the user is the judge of form.

### 3.9 The cap

- Every day type climbs toward the level's cap. A stepped-back exercise climbs toward **its own** cap (§3.11c).
- At the cap the BPM stops, but the exercise keeps getting harder through stages (§3.9b).
- **Days never change type.** Speed and Hybrid days stay Speed and Hybrid even when every exercise of the level is at the cap on them; there is no conversion to Endurance, under any condition.
- After a level-up the cap rises.

Example: the level tops out at 150 and the user can already burst at 150 on every exercise but cannot hold 150 non-stop. Speed days stay Speed days, played at the cap with longer bursts (§3.9b), while the Endurance days work toward the benchmark.

### 3.9b At the cap: harder, not faster

An exercise that sits at its cap has nothing more to gain from the BPM, but it can still be made harder. Once it has spent a whole week at the cap with clean form, the way it is played on that day type changes, one **stage** at a time, while the BPM stays at the cap.

| Stage | Speed (bars of 16ths + rest) | Hybrid (quarter beats per bar) | Endurance (set length) |
|---|---|---|---|
| 0 (normal) | 1 bar 16ths + 3 bars rest | 1 bar 8ths + 1 bar 16ths | the level's (2:00 at levels 1–5, 3:00 at 6–9, 4:00 at 10) |
| 1 | **2 bars** 16ths + 3 bars rest | **2 beats 8ths + 2 beats 16ths**, every bar | **3:00** (levels 1–5) · **4:00** (levels 6–9) |
| 2 | **3 bars** 16ths + 3 bars rest | **1 beat 8ths + 3 beats 16ths**, every bar | **4:00** (levels 1–5) |

```
Hybrid  stage 0  | 8 8 8 8 | 16 16 16 16 |
        stage 1  | 8 8 16 16 |
        stage 2  | 8 16 16 16 |
```

- **Why these:** Speed keeps its full rest (it is about starting fresh) and holds top speed for longer. Hybrid switches between 8ths and 16ths twice as often (stage 1: more control, same amount of 16ths), then plays more 16ths (stage 2: 75%). Endurance moves toward the boss fight's 4:00 non-stop.
- **Per exercise and per day type**, like start BPMs: Pedal Normal can be at Speed stage 2 while Floor Hip plays Speed normally. A stepped-back exercise uses its own cap.
- **Moved by the week review (§3.8)**, only for an exercise whose start BPM was already at its cap for that week:

  | This week, at the cap | Stage |
  |---|---|
  | All ✅ Clean (with or without the double step) | +1 (up to the day type's last stage) |
  | Any ⚠️ Shaky, or a Shaky/Broken set before the last one | stays |
  | Any ❌ Broken | −1, **the BPM stays at the cap**; at stage 0 the BPM drops as usual |
  | No session of that day type | stays |

  So the first week that starts at the cap is played normally; if it is all Clean, the next week plays stage 1.
- **The stage exists only at the cap:** if the start BPM goes below the cap (a Broken week at stage 0, or the user picks a lower value in the review), the stage goes back to 0.
- **Back to 0:** on level up, True BPM retest, step back and passed comeback test, i.e. whenever start BPMs are reset.
- **Not in deload weeks** (floor exercises at the start BPM, normal patterns); deload weeks don't move the stage. No-pedals mode: the floor exercises use their stages as usual.
- **No day conversion (§3.9):** with every exercise at the cap and at the last stage, Speed and Hybrid days keep being played at their stage; they never become Endurance days.
- **Unlocks are unchanged:** the benchmark (§3.11) and the comeback test (§3.11c) look at the cap and the ratings as today. With one exercise per level (8–9) an all-Clean Endurance week at the cap unlocks the boss fight, so the Endurance stages only come into play while other exercises are still behind. Level 10 has no Endurance stage (its sets are already 4:00).
- **The ramp** works as usual: the exercise starts at the cap and stays there.
- **Metronome:** the accent marks every change of pattern, not only beat 1: a high accent where 16ths start, a lower one where 8ths or rest start (Hybrid stage 1: low on 1, high on 3; stage 2: low on 1, high on 2).

### 3.10 Prioritize weakness

The weakest exercise gets **up to twice its sets**. The extra sets are taken from the strongest exercises, so the session length stays the same.

The weak spot is judged on all day types together, but an exercise already **at the cap on today's day type** never gets extra sets that day: more sets can't make it faster. The next weakest exercise takes its place, if it's still clearly behind the strongest.

### 3.11 Benchmark (suggested by the app)

- **Unlock:** the benchmark is **locked** until **every exercise** of the level has reached the cap on Endurance days, rated Clean, in the week's Endurance sessions. Endurance is the hardest day type, so Speed and Hybrid normally get there first (and keep being played at their cap stages).
- **Trigger:** as soon as the week review sees the unlock condition, the app suggests the benchmark.
- **When:** on the next fresh day, i.e. the first training day after a rest day.
- **Format — the boss fight:** warm-up, then **every exercise of the level** in the level's order (Pedal Normal last), each **4:00 of non-stop 16ths at `max + 1`**, with a long rest between them. That is the whole session for the day. At levels 8–9 the level has only Pedal Normal, so the fight is a single 4:00 (level 10 is the top: no fight).

  | Levels | Boss fight | Length (ref.) |
  |---|---|---|
  | 1–5 | Floor Hip · Floor Heel-Up · Floor Heel-Down · Pedal Normal, 4:00 each | ~5:50 warm-up + 16:00 + 3 long rests ≈ 25 min |
  | 6–7 | Floor Elevated Taps · Pedal Elevated Taps · Pedal Normal, 4:00 each | ≈ 20 min |
  | 8–9 | Pedal Normal, 4:00 | ≈ 10 min |

- **After each exercise:** "Was your form clean for all 4 minutes?" **Yes** → long rest, then the next exercise. **No** → the fight is lost and the session ends there (going on can't level you up).
- **All or nothing:** only a fight with every exercise clean counts. Exercises passed in a lost fight are not kept for the next one.
- **Passed:** level up immediately (the True BPM becomes `max + 1`); the new level's sessions start the next training day.
- **Not passed:** back to the normal plan; the benchmark locks again until the unlock condition holds in a later week.
- There is no way to attempt it early. While an exercise is stepped back (§3.11c) it can't be at the level's cap, so the fight stays locked until that exercise is back.
- The placement test and the True BPM retest (§3.11b) stay a single 4:00 on Pedal Normal: that is what the True BPM measures.

### 3.11b Redoing the True BPM test

The placement test can be redone from the level map, e.g. after a long break or an injury. It always asks for **confirmation** first, listing what happens:

- **Resets:** the level (from the new True BPM), every start BPM (back to the level's defaults), every step back (§3.11c), and the cycle (back to week 1).
- **Keeps:** calendar, session history and progress charts.
- **No shortcut past the benchmark:** a True BPM above the current level's cap is accepted only after passing the 4-minute test in the app. Typing a lower number is always allowed.

### 3.11c Step back one exercise

When one exercise doesn't hold at the level's speed (e.g. Floor Heel-Down at 100–105 on level 4), the user can move **that exercise alone** back one level to rebuild its form. The other exercises stay at the current level.

- **Where:** on the level map, each exercise of the current level has **Step back one level**. It asks for confirmation first, listing what happens (e.g. "Floor Heel-Down goes back to level 3: start BPMs 80, cap 99. Comeback test at 100 to return."). It can be repeated, one level at a time, down to level 1, to start again from very low speeds. There is no undo other than the comeback test.
- **What changes for that exercise** (stepped back *k* levels, to level `N − k` with range `[min', max']`):
  - its start BPMs on every day type go to `min'` (level 3: 80);
  - its **cap** becomes `max'` (level 3: 99): the ramp and the week review never take it above that;
  - sets and set length stay those of the current level (it's still played in every session, in its usual place).
- **The rules that use the cap use its own cap:** cap stages (§3.9b), the weak spot's "at the cap" check (§4.2), the week review's cap (§3.8). Only results played **after** the step back count toward its cap, so a 105 played the week before doesn't count as "at the cap" on 99.
- **Comeback test:**
  - **Unlock:** same rule as the benchmark, on that exercise alone: in a (non-deload) week's Endurance sessions it reached its cap, rated Clean every time it was played. Checked by the week review.
  - **When:** the first fresh training day after the unlock (right after a rest day, not in a deload week; not on a no-pedals day if the exercise needs pedals).
  - **Format:** that day's session is the normal one, but the exercise's sets are replaced by **one 4:00 of non-stop 16ths at `max' + 1`** (level 3: 100), with a long rest before and after. Then "Was your form clean for all 4 minutes?": the answer is **required**, Ready stays locked until Yes or No is picked.
  - **Passed:** the exercise moves up one level and takes that level's cap (Floor Heel-Down back at level 4: cap 119); its start BPMs on every day type go to the BPM of the test just passed, the new level's minimum (back at level 4: 100), and climb from there through the week review. Its results since the step back keep counting (they are below the new cap), so the week of the test is reviewed as usual. Stepped back two levels → it needs a comeback test for each.
  - **Not passed:** it stays where it is; the test locks again until the unlock rule holds in a later week.
  - Two stepped-back exercises can have their comeback tests on the same day.
  - If the session is interrupted during the test, it resumes like a set (§6.3b); an unfinished test doesn't count.
- **Stepping back again** locks a pending comeback test (the new, lower level needs its own). Stepping back while the boss fight is unlocked locks the boss fight too.
- **Back at the level:** when no exercise is stepped back any more, the benchmark unlock (§3.11) works as usual: every exercise at the level's cap on Endurance days → boss fight.

### 3.12 Training cycle (managed by the app)

- **3 hard weeks, then 1 deload week**, repeating. The app tracks where the user is in the cycle and shows it ("Week 2 of 3").
- **Deload week:** same days, **floor exercises only** (no pedals: the no-pedals exercises and sets of §3.13b), half the sets per exercise (rounded up), every set at the start BPM (no ramp), **no form rating** (the rest screen asks nothing, and deload sessions are left out of the last two weeks' form used by weakness balancing, §4.2), no week review afterwards (start BPMs carry over), no benchmark.

  | Levels | Deload session |
  |---|---|
  | 1–5 | Floor Hip · Floor Heel-Up · Floor Heel-Down, 2 sets each (level 4) |
  | 6–7 | Floor Heel-Down 2 · Floor Elevated Taps 3 (level 6) |
  | 8–10 | Floor Heel-Down 2 · Floor Elevated Taps 2 (level 8) |
- **Full rest (Settings, off by default):** every day of the deload week is Rest: no sessions, no skips, no make-up offers, no "can't train". It holds for every deload until switched off.
  - Switched mid-week: sessions already done stay. On: the days left become Rest. Off: the light sessions come back, and the days already gone count as skipped.
  - A week rested this way stays a rest week in the calendar, whatever the switch says later.
- **Moving the deload (Settings):** the next deload week can be moved a week at a time, always Monday to Sunday: as early as the current week (the user needs rest), at most 2 weeks later than usual (no more than 5 hard weeks in a row), e.g. to fit commitments.
  - It holds for that cycle only: after the moved deload, week 1 of a regular cycle. The cycle is shown with its real length ("Week 2 of 2 · deload next week").
  - Moved to the current week: sessions already done stay as they were played, but the week is a deload (no week review, no unlocks).
  - A short hard week (§3.13) restarts the cycle as usual; the moved deload stays on its week.
  - Reset puts it back on its usual week, as long as that week isn't over. A new placement test clears the move.
- The PDF's reason: fatigue builds up in the muscles and in the central nervous system; proper recovery lets you push harder every cycle.

### 3.13 Skipped days and busy weeks

A day the user did not train **counts as a rest day**. Because a skip is an extra rest, it can often be absorbed without losing anything:

- **Skip, then re-plan.** The app re-plans the rest of the week with the same rules (Speed after a rest day, S → H → E consecutive, at least 2 rest days). If a planned day off can become a training day, the app **suggests** it, and the user accepts or not, since days off may be real unavailability.

  ```
  Planned       S  H  E  R  E  E  R
  Skip Mon      R  S  H  E  E  E  R    ← suggests training on Thu instead (Mon is now the rest)
  Skip Wed      S  H  R  E  E  E  R    ← suggests training on Thu instead
  ```

- **Which day off.** When more than one usual day off could take the make-up, the app suggests the one that best keeps the week's order: Speed right after a rest day, then Speed → Hybrid → Endurance on consecutive days. On a tie, the earliest. Example, usual days off Mon and Fri, Sunday trained, Tue marked "can't train" on Monday:

  ```
  Planned            R  S  H  E  R  E  E
  Make-up on Mon     S  R  H  E  R  E  E   ← Speed right after Sunday's session, Speed and Hybrid split
  Make-up on Fri     R  R  S  H  E  E  E   ← suggested
  ```

- **The answer is for the days suggested.** Yes or No holds for those days only. If the suggestion changes later (the suggested day has passed, or another day is marked "can't train"), the app asks again: a No to Monday is not a No to Friday.

- **If the week can't hold everything**, sessions are dropped in this order of priority (keep every day type alive, drop Endurance first, then Speed, then Hybrid):

  | Training days left | Week |
  |---|---|
  | 5 | S H E E E |
  | 4 | S H E E |
  | 3 | S H E |
  | 2 | H E |
  | 1 | E |

- **First week:** if the user starts mid-week, the days before the start are plain rest and the week keeps the usual days off (no make-up offers). The remaining days get Speed first, then Hybrid, then Endurance.
- **Undo a skip:** today's skip can be undone (on Today and in "Edit this week") in case it was tapped by mistake; the week is re-planned and any make-up suggestion withdrawn. Past days can't be un-skipped: without a session they already counted as rest.
- **Busy week, known in advance:** the user opens "Edit this week", marks the days they can't train, and the app plans the remaining days with the table above.
- **Effects:**
  - Skipped sessions don't count in the week review; a day type with no completed session keeps its start BPM.
  - A week with fewer than 3 completed sessions counts as an **unplanned deload week**: it restarts the cycle (the next week is "Week 1 of 3") instead of counting as a hard week. Like a planned deload, it is followed by no week review, so start BPMs carry over.

### 3.13b No-pedals mode

For periods without pedals (holidays, travel), switched on and off in Settings, like "Prioritize weak spots".

- **What you play:**

  | Levels | Exercises without pedals |
  |---|---|
  | 1–5 | Floor Hip · Floor Heel-Up · Floor Heel-Down |
  | 6–10 | Floor Heel-Down · Floor Elevated Taps |

- **Same session length:** Pedal Normal's sets are spread over the floor exercises (level 4: 4 + 4 + 4 sets; level 6: 4 + 5; level 8: 4 + 4). Extra sets go to the more advanced exercise. Weakness balancing, ramp, rests and deload work as usual.
- **Return date (optional):** when turning the mode on you can set the day you're back with your pedals; from that day the mode is off by itself. Without a date it stays on until switched off.
- **What doesn't move:**
  - Pedal Normal's start BPMs stay frozen: no Pedal Normal session, no change.
  - The benchmark is played on pedals, so it is never scheduled on a no-pedals day.
  - Pedal Normal stays at the cap where it was: the cap rules look at the latest session in which each exercise was actually played, so floor-only sessions don't undo it.
- **What does move:** the floor exercises progress through the week review as usual, and the sessions count for the cycle.

### 3.13c One foot at a time

An option of no-pedals mode, for when there is no proper seat either and balancing on both moving feet isn't possible. Shown in Settings under no-pedals mode, and switched off with it (return date included).

- **One-foot sets:** every set but the last of each exercise. One foot plays, the other stays planted. At the same BPM the playing foot plays **8ths**, exactly its share of the alternating 16ths (on Hybrid's 8ths bars: quarters).
- **Who plays:** odd sets start with the left foot, even sets with the right.
  - **Endurance, Hybrid:** the feet switch once, at the start of the pattern nearest to half the set (2:00 set: 1:00 per foot). The voice names the foot one bar before; with voice prompts off, a chime.
  - **Speed:** the feet take turns burst by burst; the voice names the next one as the rest bars begin.
  - **After a pause** the metronome starts its pattern over, and the turns follow it. On Speed a burst cut short starts over with the same foot; after a pause in the rest bars the foot already named plays next.
- **Last set:** both feet, alternating as usual, to keep the coordination.
- **No ramp:** every set at the start BPM. Weakness balancing is off; cap stages and the deload's half sets work as usual.
- **What doesn't move:** the sets are rated, but the ratings are only kept in the history. One-foot sessions are left out of the week review (start BPMs and cap stages stay), the cap rules, the benchmark and comeback unlocks, and the last two weeks' form. No comeback test is scheduled on a one-foot day.
- **What does move:** they count for the cycle like any session.

### 3.14 Other rules from the PDF

- Recommended 3–5 training days a week, 30–45 min per session.
- Two full rest days per week are mandatory (a skipped day counts toward them).
- Beginners should go slow enough not to accumulate too much fatigue.

### 3.15 The full-body routine

A rest day has **no leg workouts; everything else is free** (songs, hands, nothing at all), and the app asks for none of it. If there is time, it offers an optional full-body routine on planned rest days, a habit tied to one that already works. No equipment, about 11 minutes, not a gym workout. **Light on the legs**, because Speed often comes the day after.

| | A | B |
|---|---|---|
| Push | Push-ups | Push-ups |
| Back | Superman | Bird dog |
| Core | Plank | Dead bug |
| Glutes | Glute bridge | Glute bridge |

- **Two rounds**, 30 s of work and 15 s of rest, then five **stretches** once: quads, hip flexors (standing), butterfly (inner thighs), calves, hamstrings; a minute each, 30 s per side where there are sides.
- **The plank** (routine A) starts at **30 s** a round. Both rounds held: 5 s more, up to **60 s**. Not held ("I had to stop" keeps the seconds, which can be corrected like the push-ups): the same again; twice in a row: 5 s less, never under 15. A skipped round leaves it as it is.
- **Guided reps:** superman, glute bridge, bird dog and dead bug have a set pace. A high note and the voice call the contraction (Lift, Up, Reach, Lower), a low note and the voice the way back; the figure moves with them and the screen counts the reps. With voice prompts off, only the notes. Push-ups are at your own pace; the plank and the stretches are held.
- **A and B take turns**, by how many routines were done.
- **Push-ups** have no timer: **Done** counts the target, and the number can be corrected during the rest and at the end. The target starts at **3 + 3**. Both rounds reached: one rep more in all (4 + 3, then 4 + 4), two if both were beaten. Missed: the same again; missed twice in a row: one less. A skipped round leaves the target as it is.
- **When it is offered**, with a switch for each in Settings (both on):
  - **Rest days** of the plan (also in a deload week of full rest), not skipped or unavailable days: on Today and with the rest-day reminder, whose **Start** opens it.
  - **After workouts:** the summary of a complete session asks "11 minutes of full body?", **Start** or **Not today**; then it stays on Today. Not after a partial session or a boss fight.
- **At most every other day.** Done yesterday: it isn't proposed and there's no reminder; it can still be started by hand from Today. The day after push-ups, the routine leaves them out. Once a day in any case.
- **Stopped early:** it can be counted from the end of the first round.
- **What it doesn't touch:** it is not a session. The cycle, the week review, make-up days and "fresh day" rules still see a rest day.
- It runs with the screen on. If the phone puts the app to sleep, it pauses.

---

## 4. Training engine

The core of the app is a pure module with no Android dependencies. Given the user's state, it produces the plan. It can be tested in isolation, and rules change without touching the UI.

```
User state ──►  WeekPlanner      ──► the week (from the user's rest days)
                SessionBuilder   ──► exercises, sets, start BPMs, pattern
                WeaknessBalancer ──► redistributes sets
                RampController   ──► next-set BPM from the ratings and the day type's steps (§3.7), capped
                BpmProgression   ──► week review: recommended start BPMs from the week's sessions
                CapEvaluator     ──► which exercises are at the cap on a day type (each exercise's own cap)
                StepBacks        ──► each exercise's level offset → its cap and comeback-test BPM (§3.11c)
                LevelEvaluator   ──► boss fight / comeback test passed? level up?
```

### 4.1 Building a session (pseudocode)

```
session(date):
  dayType   = weekPlan[date]                     # Speed | Hybrid | Endurance | Rest (never converted)
  exercises = level.exercises                    # in order, Pedal Normal last
  sets      = WeaknessBalancer(exercises, level.setsPerExercise, history)
  for each exercise:
      bpm = startBpm[exercise][dayType]
      for each set:
          play(bpm, dayType.pattern, level.setDuration)
          rest(lastSetOfExercise ? LONG : SHORT)
          bpm = min(cap, bpm + step(dayType, rating, previousRating))   # E +0/+2/+4 · H −3/+0/+3/+6 · S −4/+0/+4/+8
      rateForm(exercise)
```

### 4.2 Weakness balancing (proposal)

- Each exercise has a **form score**: the average of its ratings over the last two weeks at the current level (deload sessions are not rated and don't count).
- The session's total set count stays constant (Lvl 1 = 12 sets).
- The weakest exercise can reach 2× its base sets; sets are taken from the strongest, never below 1.
- **Pedal Normal** never drops below its base sets.
- An exercise **at the cap on the session's day type** (its latest result there reached its cap, or its start BPM is already its cap; a stepped-back exercise uses its own cap) is skipped as the weak spot; the next weakest can take its place. Only exercises with a better form score give sets away.
- An exercise left with **fewer sets than normal** starts higher (start + the day type's Clean step × the missing sets: 2 on Endurance, 3 on Hybrid, 4 on Speed; capped), so its last set still lands where the normal ramp would arrive. A strong exercise is still trained, and recorded, at a challenging speed: 1 set → played at the top, 2 sets → start + one step. Not in deload weeks.
- The user can turn balancing off, or mark an exercise as weak by hand.

---

## 5. Data model

### 5.1 Static data (shipped with the app)

```
Level     { number, minBpm, maxBpm, quest, exercises[], setsPerExercise, setDurationSec }
Exercise  { id, name, description, minLevel, maxLevel, alwaysLast }
DayType   { SPEED, HYBRID, ENDURANCE, REST }
Pattern   { SPEED: [16th×1 bar, rest×3 bars], HYBRID: [8th×1, 16th×1], ENDURANCE: [16th continuous] }
```

### 5.2 User data (Room / SQLite)

```
UserProfile      { trueBpm, level, defaultRestDays[2], createdAt }
StepBack         { exerciseId, levels (≥1), since (date of the last change), comebackUnlocked }
StartBpm         { exerciseId, dayType, bpm, capStage (0–2, §3.9b) }
ExerciseState    { exerciseId, formScore, manualWeak }
PlannedDay       { date, dayType, status (PLANNED|DONE|PARTIAL|SKIPPED|UNAVAILABLE) }
Session          { id, date, dayType, level, startedAt, endedAt, completed }
SetLog           { sessionId, exerciseId, setIndex, bpm, durationSec, restAfterSec }
SetRating        { sessionId, exerciseId, setIndex, rating (CLEAN|SHAKY|BROKEN) }
CycleState       { cycleStart, movedDeload (Monday, or none), deloadRest, restWeeks (Mondays of the deload weeks fully rested), weekIndex, isDeload }
RestRoutine      { date, routine (A|B), pushUps[2] or none, plank[2] seconds or none }
WeekOverride     { weekStart, unavailableDays[] }
RampChoice       { sessionId, exerciseId, afterSet, delta (0|2|4) }
BpmChange        { weekStart, exerciseId, dayType, fromBpm, recommendedBpm, toBpm, reason }
BenchmarkAttempt { date, bpm, passed, notes, exercisesPassed[] }   # boss fight: which exercises were clean before it ended
ComebackTest     { date, exerciseId, bpm, passed }
LevelEvent       { date, fromLevel, toLevel }
NotificationPrefs{ reminderTimeByWeekday[7], missedTime, perTypeEnabled{}, voicePromptsEnabled }
```

---

## 6. Flows and screens

### 6.1 Onboarding

1. Short intro: the pillars and "form decides".
2. **True BPM**: the user sets a BPM and can run the 4:00 benchmark with the metronome. At the end: "Was your form clean for all 4 minutes?" Yes/No. If no, retry slower (−10 BPM suggested). The user can also type a known True BPM directly.
3. Level and quest assigned from the True BPM.
4. **Your week**: the user taps their two rest days; the app shows the recommended week live.
5. **Reminders**: one reminder time for every day (default 18:00), editable per weekday (e.g. 9:00 on weekends). Then the app asks for notification permission (Android 13+), explaining what it will send.

### 6.2 Home — "Today"

```
┌──────────────────────────────────┐
│ LV 4 · Quest 2: The Floor Trio   │
│ True BPM 112  ███████░░░  → 120  │
│                                  │
│  M  T  W  T  F  S  S             │
│ [S][H][E][R][E][E][R]            │
│        ▲ today                   │
│                                  │
│  ┌────────────────────────────┐  │
│  │  ENDURANCE DAY             │  │
│  │  4 exercises · 12 sets ~40'│  │
│  │  Floor Hip   1×2'  116     │  │
│  │  ...                       │  │
│  │      [ ▶  START ]          │  │
│  └────────────────────────────┘  │
│                                  │
│ [Today] [Calendar] [Progress] [Levels] │
└──────────────────────────────────┘
```

Tapping any day of the week previews its session. Only today's session can be started; other days are previews (to move a session, use "Edit this week").

### 6.3 Session player (metronome)

```
┌──────────────────────────────────┐
│ ✕        ENDURANCE           🔊  │
│      Exercise 2 of 4 · Set 2/3   │
│        FLOOR HEEL-UP             │
│                                  │
│            114 BPM               │
│     sets so far: 112 · [114]     │
│        ● ○ ○ ○   (beats)         │
│  [16THS][16THS][16THS][16THS]    │
│                                  │
│          1:24 / 2:00             │
│  ━━━━━━━━━━━━━━━━━━━━──────      │
│  [⏸]   Next: Floor Heel-Up 3/3  [⏭] │
└──────────────────────────────────┘
```

- The day's pattern is shown: on Speed days the rest bars read "REST", on Hybrid days you see when to switch between 8ths and 16ths.
- **The metronome plays quarter notes only**, with an accent on beat 1. The user plays the 8ths or 16ths against it.
- The accent also tells the bar type without looking: a high accent opens a bar of 16ths, a lower accent opens a bar of 8ths or a rest bar (Speed and Hybrid days). With a cap stage (§3.9b) it marks every change, also mid-bar.
- An exercise at a cap stage shows it under its name ("At the cap · stage 1"), on Today's session card too.
- The metronome keeps counting quarters through the rest bars.
- **Rest screen:** "Short rest" or "Long rest", the countdown (with **Pause**) and a **Ready** button to go on now. At 0:00 the next set starts by itself (§3.6).
  - After every set: rate the set's form (**Clean / Shaky / Broken**). Not in deload weeks (§3.12). **Ready** stays disabled until a rating is picked.
  - Between sets of the same exercise: the next set's BPM, set by the rating (shown, not chosen).
- **Leaving a session never loses work silently.** The close button (and Android's back gesture) pauses the session and asks:
  - **Keep going** (default);
  - **End and save N sets**: saved as a **partial** session; its rated sets count toward the week review, and the calendar shows it as "Partial";
  - **Discard session** (or "Leave session" if no set was finished yet).
  For the benchmark: "Stop the test?", since it only counts if all 4 minutes are played.
- **Boss fight:** "Boss fight · Exercise 2 of 4 · Floor Heel-Up · 120 BPM · 4:00". After each 4:00, **Clean for all 4 minutes? Yes / No**; Yes → long rest and the next exercise, No → "Boss fight lost" and the summary.
- **Comeback test** inside a normal session: "Comeback test · Floor Heel-Down · 100 BPM · 4:00", then the same Yes / No (required before Ready).
- **Crash-safe:** see §6.3b.
- Buttons are large so they can be hit without looking. Screen stays on; the metronome keeps playing with the screen locked (foreground service).

### 6.3b Interrupted sessions (battery dead, app killed, phone restart)

**What is saved, and when.** The session is written to the database at every step boundary: each finished set (with its BPM), each rating, each ramp choice. A sudden shutdown loses at most the set being played. That set is **not counted**: it was not finished and not rated.

**Before starting.** If the battery is below 20% and not charging, the app warns before the session starts ("Battery 15% · this session takes ~40 min. Plug in?"), with **Start anyway** and **Cancel**.

**On reopening the app**, depending on how much time has passed:

| Time since the interruption | What the app does |
|---|---|
| Same day, < 15 min | Card on Today: "Session interrupted at Floor Heel-Down, set 3/6." **Resume** restarts the interrupted set from the beginning, at the same BPM. Also **End and save** and **Discard** |
| Same day, ≥ 15 min | Same card, but **Resume** first runs the warm-up again (§3.6, opener included) because the legs have gone cold, then restarts the interrupted set |
| A later day | No resume: the day is over. The finished sets are saved automatically as a **partial** session on the original day, and Today shows a one-time notice ("Wednesday's session was interrupted: 7 of 12 sets saved") |

- On a **Speed day**, the resume always includes the warm-up: the point of Speed is starting fresh and properly warmed up.
- A **benchmark** cannot be resumed: an interrupted test doesn't count, and it stays available on the next fresh day.
- If the interruption hit the **warm-up** (or a re-warm-up), resuming simply starts that warm-up over; the sets already played are not played again. If it hit a **rest**, the rest comes first (its countdown starts over) and the re-warm-up goes right before the next set.
- If the user ignores the card and the day ends, the third row applies.

### 6.4 Session summary

- Total time, sets completed, the BPM of every set per exercise, form ratings (editable; none in deload weeks).
- No BPM decisions here: the session feeds the week review.

### 6.4b Week review

Shown on the first day of the new week, before the Speed session.

- For each day type and exercise: last week's start BPM → recommended start BPM, with the reason (e.g. "3/3 clean", "shaky on Fri").
- At the cap: the stage change instead (e.g. "At the cap · stage 1 → 2: 3 bars of 16ths"). It follows the rule of §3.9b and is not edited by hand; picking a start below the cap sets it back to 0.
- **Accept all** in one tap, or adjust any single value with that day type's steps (Endurance −2 / 0 / +2 / +4, Hybrid −3 / 0 / +3 / +6, Speed −4 / 0 / +4 / +8).
- Skipped sessions don't count; a day type with no completed session stays the same.

### 6.4c Edit this week

- Shows the current week with planned, done and skipped days.
- Tap a remaining day to mark it **unavailable** (or available again). The app re-plans the rest of the week (§3.13) and shows the result before saving.
- Changes apply to this week only. The default days off live in Settings.

### 6.5 Calendar

- Month view; each day colored by type (blue Speed, green Hybrid, gold Endurance, neutral Rest).
- Status: planned (outline) / done (filled) / skipped (struck through).
- Tap a day → session details (set BPMs, form).
- Planning changes for the current week go through "Edit this week" (§6.4c).

### 6.6 Progress

- Top-set BPM over time, per exercise.
- True BPM / benchmark history.
- Each day type's BPM against the level cap, with a MAX badge when every exercise is at the cap on it.
- Form score per exercise (drives weakness balancing).
- Stats: minutes trained, sessions per type, adherence.

### 6.7 Level map / Quests

- The 10 levels as a game map, grouped by quest, current level highlighted.
- Each level: BPM range, exercises, sets, estimated session length.
- **Benchmark** (boss fight) card at `max + 1` BPM: locked, with progress ("3 of 4 exercises at the cap on Endurance days"), until the unlock condition holds; then it shows the suggested day and lists the exercises to play.
- The current level's exercises, each with **Step back one level** (§3.11c). A stepped-back exercise shows its own level and cap ("Level 3 · cap 99") and its comeback test: locked with progress, or the suggested day.
- Today's session card marks a comeback test in place of that exercise's sets.

### 6.8 Notifications

Principle: **few and useful**. At most one planning notification per day, outside a session. When two fall on the same day they are merged (e.g. Monday: "Week review ready · Speed day today").

| Notification | When | Content / actions | Default |
|---|---|---|---|
| **Training reminder** | Training days, at that weekday's reminder time | "Endurance day · ~40 min · Pedal Normal starts at 112". Actions: **Start**, **Not today** (marks it skipped) | On |
| **Missed session** | Training day not done by the evening (default 21:00) | "No session yet today. There's still time." Actions: **Start**, **Not today**. The day only counts as skipped at midnight (or on **Not today**), so a late session at 22:00 still counts. The make-up suggestion comes the next morning, merged with that day's notification | On |
| **Week review ready** | First day of the week, morning (merged with the reminder) | "3 start BPMs to change." Opens the review | On |
| **Benchmark unlocked** | When the week review unlocks it | "Benchmark unlocked: Friday, 120 BPM." | On |
| **Benchmark day** | Morning of the benchmark day | "Benchmark today. Warm up and stay fresh." | On |
| **Deload / new cycle** | First day of the deload week, and of the next week 1 | "Deload week: floor exercises only, half the sets, no ramp." (full rest: "Deload week: full rest, no sessions.") / "New cycle: week 1 of 3." | On |
| **Rest day** | Rest days | "Rest day · ~11 min. Full-body routine, light on the legs." With **Start**. Not once the routine is done, nor the day after | On |

**During a session** (foreground service, required by Android to keep the metronome running):
- A persistent notification shows the exercise, set and BPM, with **Pause** and **Skip** buttons on the lock screen.

**Settings:** a toggle per notification type, the reminder time per weekday, the missed-session time, and Android notification channels per type so the user can also manage them from system settings.

### 6.9 Screen off

The whole session must work with the screen off and the phone on the floor or a stand.

- **Audio engine:** one continuous audio stream from a foreground service (media playback type). Clicks, cues and silence during rests are all rendered in that stream, so timing stays sample-accurate and Android doesn't suspend the app mid-rest.
- **Audio cues**, so the user never needs to look:
  - one bar of count-in clicks before every set;
  - a distinct "set done" chime;
  - **voice prompts** (Android text-to-speech): "Floor Heel-Up. Set 2 of 3. 114." / "Long rest." / "Rate your set." (a rest held at 0:00 for the rating). On by default, can be turned off.
  - No end-of-rest cue: the rest starts the next set by itself, announced by the voice prompt and the count-in.
- **Lock-screen controls** (the session's notification, usable without unlocking):

  | Moment | Notification text | Buttons |
  |---|---|---|
  | Playing a set | Exercise · Set 2/3 · 114 BPM · 1:24 left | Pause, Skip |
  | Rest, set not rated | Short rest · rate your set · 0:14 left | Clean, Shaky, Broken |
  | Rest, set rated | Next set: 116 BPM · Short rest · 0:14 left | Pause/Resume, Ready |
  | Sit at the kit, after Ready | Starting in 7 s | Start now |
  | Session done | Rate your last set | Clean, Shaky, Broken → Summary |

- **Headphone / Bluetooth button:** one press = Pause/Resume (while playing and during a rest's countdown) or Ready (sit-down, last rest), two presses = Skip.

### 6.10 Settings

- Metronome sound (click type) and volume. Always quarter notes, accent on beat 1.
- Rest days (re-runs the week recommendation).
- Notifications: reminder time per weekday, missed-session time, one toggle per type (§6.8).
- Session: voice prompts.
- Training: prioritize weak spots, full rest in deload weeks, next deload week (earlier / later / reset, §3.12), no-pedals mode (with optional return date, and one foot at a time).
- Weakness balancing on/off.
- Backup: export everything (all but a session in progress) to one JSON file, and import it, here or on the first onboarding screen. Import checks the whole file, shows what is in it, asks, then replaces everything in one go. Files from a newer app version are refused.

### 6.11 Guide

A reference page with every rule of the game, opened from the book icon in Today's header (next to Settings); back returns to Today.

- One collapsible section per topic, closed by default: Form decides · True BPM and levels · Day types · Your week · A session · The ramp · Week review · The cap · At the cap: harder, not faster · Weak spots · Boss fight · Step back and comeback test · Cycle and deload · Skipped days · No-pedals mode · Interrupted sessions.
- Each section gives the rule in a few lines and an **Example** box with fixed numbers (not the user's own data), e.g. "Endurance, start 112: set 1 Clean → 114, set 2 Clean again → 118".
- The level table and the ramp / week-review steps are read from the engine, so the guide can't drift from the rules the app plays by. The rest of the text follows this document and must be updated with it.

---

## 7. Visual style

Matches the course material: dark theme, electric blue as the primary color, slanted HUD-style cards like a video game, condensed uppercase type.

| Use | Color |
|---|---|
| Speed | Blue `#4C9BFF` |
| Hybrid | Green `#37C77F` |
| Endurance | Gold `#F0B840` |
| Rest | Warm white `#E9E4D4` |
| Background | Night blue `#0F141C` |

---

## 8. Technical architecture (proposal)

| Area | Choice | Why |
|---|---|---|
| Language / UI | Kotlin + Jetpack Compose | Native Android, declarative UI |
| Metronome | `AudioTrack` streaming pre-rendered clicks, scheduled at sample level | A timer/Handler metronome drifts; sample accuracy is mandatory at 200+ BPM |
| Background | Foreground Service (media playback type) | Metronome keeps running with the screen off; lock-screen controls |
| Scheduled notifications | WorkManager / inexact AlarmManager | Reminders don't need to-the-second precision; no exact-alarm permission needed |
| Storage | Room (SQLite) | Calendar and history offline |
| Training engine | Pure Kotlin module | Rules testable in isolation |
| Charts | Vico (or a Compose equivalent) | |

No backend: the app works fully offline.

---

## 9. Open questions

None right now.

Settled: 3 Endurance days; app-recommended week (no templates); app-recommended weekly progression (§3.8); one cap per level (a stepped-back exercise uses its lower level's cap); no day conversion: Speed and Hybrid days never turn into Endurance, at the cap they get harder by stages; ramp per set set by the ratings, steeper on Speed and Hybrid (§3.7: Endurance +0/+2/+4, Hybrid −3/+0/+3/+6, Speed −4/+0/+4/+8; the weekly progression uses the same steps); rests as timers that start the next set by themselves (20 s between sets, 1:00 between exercises, every day type; the rating is still required), sit-down = Ready then a 10 s countdown; warm-up = squats, then 2:00 + 2:00 of Hand–Foot 16ths at the True BPM (floor version, 1:00 + 1:00 at 85%, in deload weeks and no-pedals mode); Endurance days use the normal ramp; form rated after every set and averaged per exercise; benchmark locked until every exercise hits the cap on Endurance days, suggested on the next fresh day; 3+1 cycle managed by the app, deload = floor exercises only, half the sets with no ramp (full rest optional); a week with fewer than 3 sessions counts as an unplanned deload; skipped days count as rest and the app suggests make-up days; busy-week priority S H E E E → S H E E → S H E → H E → E; notifications per §6.8 (per-weekday reminder times, missed-session at 21:00); full session usable with the screen off (§6.9); interrupted sessions resume within the day, with a re-warm-up after 15 min (§6.3b); the boss fight plays every exercise of the level for 4:00, all or nothing, ending at the first failed one (§3.11); at the cap, an exercise gets harder by stages instead of faster: Speed longer bursts, Hybrid half-bar switches then 75% 16ths, Endurance longer sets (§3.9b); one exercise can step back on its own, with its own cap, and returns one level at a time through a comeback test (§3.11c; stored as a level offset per exercise, rather than a free BPM cap, so the test BPM and "back at the level" follow from the level table).
