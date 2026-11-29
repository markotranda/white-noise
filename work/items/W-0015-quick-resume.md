---
id: W-0015
title: Quick resume, where a play within 1 minute of a pause uses the short fade-in
type: build
status: todo
effort: low
priority: normal
sprint: sprint-0004
covers: [F-0004.5]
from_notes: [N-0036]
depends_on: []
files: [app/src/main/kotlin/io/github/markotranda/whitenoise/playback/PlaybackController.kt, app/src/test/kotlin/io/github/markotranda/whitenoise/playback/PlaybackControllerTest.kt, app/src/main/kotlin/io/github/markotranda/whitenoise/playback/Ports.kt, app/src/test/kotlin/io/github/markotranda/whitenoise/playback/FakePorts.kt]
---

F-0004 behavior 1 (changed after the user's v0.0.3 test): a play within 1 minute of a pause always uses the short fade (about 3 s), even with the 1-minute toggle on. After more than 1 minute paused, the 1-minute fade applies again. Play during the 1 s pause fade still fades up from the current level (unchanged).

## Requirements
- **Where it lives:** the controller records when playback became paused (monotonic clock through a port, so tests can fake it). On play, if less than 60 s have passed, it starts the fade-in with the short length.
- **Pause sources:** applies to any pause (manual, notification, and later F-0011/F-0012) and any play source (button, notification).
- **Toggle:** the long fade-in setting itself doesn't change; only that one fade-in is short.
- **Engine API:** use the level engine's existing API where possible. If it can't take a per-play length, add the smallest change to `LevelEngine` and say so in the Result. W-0016 is changing `LevelEngine` in parallel, so coordinate by keeping such a change minimal, or by avoiding it (e.g. `setLongFade(false)` around the play, then restore).

## Acceptance criteria
- Controller tests with the toggle on:
  - pause, then play after 30 s: the fade-in is 2–4 s (F-0004.5);
  - pause, then play after 61 s: about 60 s;
  - the long-fade setting is unchanged afterwards.
- Existing controller tests stay green.
