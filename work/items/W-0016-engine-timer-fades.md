---
id: W-0016
title: Level engine timer fade-out state, 3 s return to the set volume, and fade-in from silence
type: build
status: todo
effort: medium
priority: normal
sprint: sprint-0004
covers: [F-0006.1, F-0006.3]
from_notes: [N-0027]
depends_on: []
files: [app/src/main/kotlin/io/github/markotranda/whitenoise/audio/LevelEngine.kt, app/src/test/kotlin/io/github/markotranda/whitenoise/audio/LevelEngineTest.kt]
---

The level-engine parts M-0004 needs, in pure Kotlin, following W-0009's design and the room it left (N-0027).

## Requirements
- **Timer fade-out (F-0006):** a new state, `FADING_OUT`. It goes from the current output level to silence over a given number of frames (the time left, normally 30 s), ending exactly at 0.
  - Starting it during a fade-in stops the fade-in and takes over from the current level (F-0004 edge case).
  - A slider change during it scales the remaining fade proportionally, still ending at 0 on time (F-0006 behavior 3).
  - Pause during it does the normal 1 s pause fade from the current level (F-0006.3).
  - The duck factor still applies on top, and never undoes the fade-out (F-0010 behavior 4).
  - When it reaches silence, it reports "stopped", like the pause fade.
- **Cancel the fade-out:** returns the output level to the set volume over about 3 s (F-0005 edge case: the timer changed during the fade-out).
- **Fade-in from silence:** a variant that always starts at silence, even during the pause fade (F-0009 behavior 3: resume after a call).
- **Short fade for one play:** if W-0015 needs it, an explicit fade-in length per play; check main for what W-0015 merged.
- **Keep:** allocation-free rendering, chunk independence, and `MAX_STEP` smoothness.

## Acceptance criteria
- JVM tests:
  - the fade-out from full level reaches silence at exactly the given end, with no step above `MAX_STEP` (F-0006.1, logic part);
  - the fade-out started mid fade-in takes over from the current level;
  - a slider change mid fade-out still ends at 0 on time, scaled;
  - pause mid fade-out reaches silence in about 1 s (F-0006.3, logic part);
  - cancelling the fade-out returns to the set volume in about 3 s;
  - fade-in from silence during the pause fade starts at 0;
  - a duck during the fade-out doesn't change its schedule.
- Existing engine tests stay green.
