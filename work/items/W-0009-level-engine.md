---
id: W-0009
title: Level engine for fade-in, pause fade, linear crossfade, volume curve and duck factor
type: build
status: todo
effort: high
priority: normal
sprint: sprint-0003
covers: [F-0002.2, F-0002.3, F-0002.4, F-0003.2, F-0003.3, F-0004.1, F-0004.2, F-0004.3, F-0004.4, F-0007.2]
from_notes: [N-0004]
depends_on: []
files: [app/src/main/kotlin/io/github/markotranda/whitenoise/audio/LevelEngine.kt, app/src/main/kotlin/io/github/markotranda/whitenoise/audio/VolumeCurve.kt, app/src/test/kotlin/io/github/markotranda/whitenoise/audio/LevelEngineTest.kt, app/src/test/kotlin/io/github/markotranda/whitenoise/audio/VolumeCurveTest.kt]
---

The pure-Kotlin logic that decides, sample by sample (or per short block with smoothing), how loud each noise type is. It produces gains only, no audio. The playback service (W-0011) multiplies the generator output by these gains. The definition's terms apply: set volume, output level, duck factor.

## Requirements
- **Volume curve (F-0007 behavior 2):** maps slider percent 1–100 to a gain with perceptually even steps (e.g. a dB-linear curve over about 50–60 dB). 1% is quiet but audible.
- **Fade-in (F-0004):**
  - Lasts about 3 s, or 60 s with the long fade-in toggle on, rising in perceptually even steps.
  - A fade-in that starts above silence takes the matching share of the length.
  - Changing the set volume mid-fade retargets it to finish at the original end time.
  - Changing the toggle mid-fade doesn't change the running fade.
- **Pause fade (F-0003):**
  - Goes from the current output level to silence over about 1 s, then reports "silent, stop audio".
  - Play during the pause fade starts a fade-in from the current level.
- **Crossfade (F-0002):**
  - Switching type while playing makes a 1 s **linear** crossfade (gains a and 1-a) from what's audible to the new type, without disturbing any fade in progress.
  - Rapid switches start from whatever mix is currently audible, with no silence and no click.
  - Supports more than two types fading at once, or collapses them correctly.
- **Slider while playing (F-0007 behavior 4):** follows immediately, but smoothed, so there's no zipper noise.
- **Duck factor:** a multiplier, 1 normally, set by M-0004. It applies on top, never changes the fades, and is smoothed.
- **Timer fade-out:** out of scope until M-0004, but leave room for it (F-0004's edge case: the fade-out takes over from the current level).
- **Clock:** driven by sample count, not wall time, so tests are deterministic.

## Acceptance criteria (as JVM tests)
- With the toggle off, the fade-in reaches the set volume in 2–4 s (F-0004.1).
- With the toggle on, it reaches it in 55–65 s, with no step between consecutive blocks above an audible threshold (F-0004.2).
- Turning the toggle on during a 3 s fade doesn't lengthen it; the next fade-in is 60 s (F-0004.3).
- Raising the set volume midway through a 60 s fade ends at the new level at the original end time (F-0004.4).
- A pause fades from the current level to 0 in about 1 s, with no discontinuity, including halfway through a 60 s fade-in (F-0003.2, F-0003.3, logic part).
- A crossfade between two types:
  - lasts about 1 s;
  - the gains sum to 1 throughout (linear);
  - there is no discontinuity;
  - a fade-in in progress continues on schedule (F-0002.2, F-0002.3).
- Rapid switching across all three types never gives a total gain of 0 while playing, and has no discontinuity (F-0002.4).
- Slider changes while playing are smoothed, with no per-block jump above the threshold (F-0007.2, logic part).
