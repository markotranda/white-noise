---
id: W-0017
title: Sleep timer with countdown, fade-out at 30 s, end of timer, and time left in the notification
type: build
status: todo
effort: high
priority: normal
sprint: sprint-0004
covers: [F-0005.2, F-0005.4, F-0005.5, F-0005.6, F-0005.7, F-0006.1, F-0006.2, F-0006.3, I-0001.2, I-0001.4]
from_notes: [N-0028, N-0029, N-0033]
depends_on: [W-0015, W-0016]
files: [app/src/main/kotlin/io/github/markotranda/whitenoise/playback/, app/src/test/kotlin/io/github/markotranda/whitenoise/playback/, app/src/main/res/values/strings.xml, app/src/main/res/values/plurals.xml]
---

F-0005 and F-0006 in the playback layer: the controller, the service and the notification. The screen side (picker, display) is W-0019.

## Requirements
- **Timer setting:** the controller holds the timer setting (Off, or 1–720 minutes; initial value from `SettingsStore.timerMinutes`). It exposes `setTimer(minutes or Off)` and, in `PlayerState`, the set duration and the time left while counting. The screen saves the setting (as with the other settings).
- **Countdown (F-0005 behavior 3–9):**
  - Starts when playback starts, on wall-clock time, also with the screen off (no per-second wakeups while the screen is off; schedule only what's needed).
  - Changing the timer while playing restarts it; Off cancels it, and playback continues.
  - Any pause cancels it, and the next play starts the full duration.
  - At 30 s left, start the engine's timer fade-out (W-0016) so it reaches silence at 0.
  - At 0: paused, focus released, the wake lock and service released, and **the notification removed** (F-0006.2, I-0001.4).
  - The timer changed during the fade-out: restart or cancel, and the level returns to the set volume over about 3 s.
  - A 1-minute timer with the 1-minute fade-in: the fade-in is cut at 30 s left.
  - The engine clock runs about 1 s ahead of what's heard (buffering, N-0027); keep "silent at 0" honest within about 1 s.
- **Notification (I-0001):**
  - Shows "<Type> noise · h:mm left", updated at most once a minute, and "<1 min left" in the last minute.
  - Also fix N-0029: a type change while paused updates the paused notification's title while it's still showing.
- **Drain watchdog (N-0028):** about 5 s after a pause, if the render loop is still open and the app is paused, hard-stop it.
- **N-0033:** replace the deprecated `ServiceController.withIntent` in `PlaybackServiceTest`.
- **Calls:** F-0009's timer interplay is W-0018, but design the countdown so it keeps running during a call-interrupted state (a hook W-0018 uses).

## Acceptance criteria
- Controller tests on a fake clock:
  - a 5-minute timer pauses at 5:00 ±5 s; the fade starts at 4:30 and is silent at 5:00 (F-0005.2, F-0006.1);
  - pause at 2 min left, then play: the full duration again (F-0005.4);
  - 30 min changed to 10 min: it stops 10 min later (F-0005.5);
  - Off while playing: it continues (F-0005.6);
  - timer Off: no countdown (F-0005.7, logic part);
  - after the end: paused, notification removed (F-0006.2, I-0001.4);
  - pause during the fade-out: silent in about 1 s (F-0006.3);
  - the notification text shows the time left within a minute of the screen value (I-0001.2);
  - the watchdog hard-stops a stuck drain.
- Manual checks at the review on the S24 FE:
  - a 5-minute timer with the screen locked (F-0005.2, F-0006.1);
  - lock-screen time left (I-0001.2);
  - 1 h with timer Off (F-0005.7).
