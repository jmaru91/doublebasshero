# Hand Hero

The hands-only sister app of Double Bass Hero: 30 minutes, four days a week. It installs next to it (`com.handhero`) and shares no data with it.

The method follows Kevin Paradis' *Full Hand Technique Course*. Texts are our own; nothing is copied from the course.

## Rules

| Session | Weeks 1–3 | From week 4 |
|---|---|---|
| A. Open / close | quarters to 8ths, hands apart (ch. 14) | wrist and open/close sound the same (ch. 21) |
| B. Singles | starters 1 and 2 (ch. 8) | single stroke builder (ch. 18) |
| C. Pyramid | 8ths, 12ths, 16ths (ch. 15) | alternated pyramid (ch. 17) |
| D. Endurance | starter 3 (ch. 9) | five-minute runs (ch. 32) |

- **Program:** weeks 1–3 with the base exercises, then the harder ones, which go on until new material is added. The test comes back every six weeks (7, 13…) and stays due until it is done.
- **Light week:** never scheduled. The player asks for one from the Week tab, or accepts the offer after three sessions in a row with tension, a broken tempo or pain. It keeps the warm-up, the two slowest tempos and the slow ending, unrated, and puts the program off by a week.
- **Week:** D goes on a day off for the feet, A never the day after D.
- **Tempos:** all rated tempos Clean and not tense in two complete sessions in a row → +5 BPM each. Broken → −5 for that tempo. Anything else holds. The alternated pyramid clicks at half speed, so it moves by 3.
- **Pain:** ends the session, nothing goes up.
- **Mid tempos:** every exercise keeps one that never goes up (A 100, B and C 140, alternated pyramid 70, starter 3 at 120), unrated, when the growing tempos have moved above it. With a gap of 45 BPM or more a second one comes in halfway. The five-minute runs keep three tempos.
- **Pyramid tempos** start from the weaker hand's open / close in the test, not from the singles: the top one is 95% of it, half that for the alternated pyramid.
- **Length:** ladders are played once and end on their longest group, 16 bars for the starters. Nothing is added to fill the minutes, so a session lasts about half an hour, not exactly. At slow tempos, when a ladder would pass six minutes, its longest group is halved.
- **Quick groups** (up to one bar): heading, count and voice follow the phrase ("2 beats each"), and the highest click marks the start of the pattern only.
- **Gear:** tempos are kept per mix of sticks and pad. The no-rebound pad starts 20 BPM lower (10 for the alternated pyramid). Missing gear is replaced.
- **Doubles or paradiddles below 180** in the test take the second tempo of session C.
- **Test:** 8 bars, +10 BPM while clean; the last clean tempo counts. If the first one fails it goes down instead.

The progression rule, the 20 BPM drop, the mid tempos and the light week are ours, not the course's.

## Code

- `hands-engine/`: all the rules, plain Kotlin, tested in `EngineTest`.
- `hands-app/`: the Android app. The metronome, the voice, the service and the look come from `app/`. Data is one JSON file (`data/Store.kt`).

## Builds

`.github/workflows/hands.yml` runs on every push to `hands-app`: tests, a check that Double Bass Hero still builds, then the APK, under the run's *Artifacts*. A second job installs that APK on an Android 14 emulator and walks through it (`hands-app/smoke.py`): setup, tabs, test, a session with the screen off, recovery after a kill. Its screenshots are in the artifacts too.

### Signing key

Android only installs an update signed with the same key. Every build uses `hands-app/debug.keystore`, so a new APK installs over the old one and keeps the data. The workflow fails if the signature ever changes.

That key is public, like this repository: anyone could sign an APK with it. So install Hand Hero only from this repository's own builds, and don't publish it in a store with this key.

To switch to a private key (the installed app must then be removed once), on a computer with Java:

```bash
keytool -genkeypair -v -keystore hands.jks -alias hands -keyalg RSA -keysize 4096 -validity 10000
base64 -w0 hands.jks > hands.txt      # macOS: base64 -i hands.jks -o hands.txt
```

Then in the repository, Settings → Secrets and variables → Actions → New repository secret:

| Name | Value |
|---|---|
| `HANDS_KEYSTORE_BASE64` | the content of `hands.txt` |
| `HANDS_KEYSTORE_PASSWORD` | the password you chose |
| `HANDS_KEY_ALIAS` | `hands` |

Keep `hands.jks` and its password somewhere safe, never in the repository, and delete `hands.txt`.
