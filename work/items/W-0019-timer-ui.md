---
id: W-0019
title: Timer on screen, with a tap that opens the hours and minutes picker and a time-left display
type: build
status: todo
effort: medium
priority: normal
sprint: sprint-0004
covers: [S-0001.6, F-0005.1, F-0005.3, F-0009.5, NF-0001.3, NF-0007.1]
from_notes: []
depends_on: [W-0017]
files: [app/src/main/kotlin/io/github/markotranda/whitenoise/MainActivity.kt, app/src/main/kotlin/io/github/markotranda/whitenoise/ui/, app/src/main/res/layout/, app/src/main/res/values/, app/src/main/res/drawable/, app/src/test/kotlin/io/github/markotranda/whitenoise/MainActivityTest.kt, app/src/test/kotlin/io/github/markotranda/whitenoise/ui/, app/src/androidTest/]
---

The S-0001 timer display, made real: it replaces W-0012's static "Off".

## Requirements
- **Picker (F-0005 behavior 1–2):** tapping the timer display opens an hours (0–12) and minutes (0–59) picker, like the phone's Timer app, in a dialog or bottom sheet styled to S-0001 (dark, soft blues, nothing above 75% lightness).
  - It has a way to choose Off, plus confirm and cancel.
  - 0 h 0 min disables confirm.
  - 12 h forces the minutes to 0 and locks them.
  - Cancel leaves the timer unchanged (S-0001.6).
  - Confirm calls the controller's `setTimer` (W-0017) and saves `timerMinutes` in `SettingsStore`.
- **Display (F-0005 behavior 4–5):**
  - While playing with a timer: `h:mm` rounded up, and seconds only in the last minute (`59 s` … `1 s`).
  - While paused, or with the timer Off: the set duration `h:mm`, or "Off".
  - While call-interrupted: the time left, still counting (F-0009.5).
- **Redraws (NF-0001.3, S-0001.3):** the display updates once per minute, or once per second in the last minute, only while the screen is visible. Nothing else redraws.
- **TalkBack (NF-0007.1):** "Timer, 1 hour 30 minutes", "Timer, off", "Timer, 45 seconds left"; the picker's controls are labeled.

## Acceptance criteria
- Robolectric tests:
  - the picker accepts 0:01–12:00 and Off and rejects 0:00 (F-0005.1);
  - 12 h locks the minutes at 0;
  - cancel leaves the timer unchanged (S-0001.6);
  - the display formats `1:23`, `0:05`, `45 s` and "Off" from the state (F-0005.3);
  - call-interrupted shows the time left (F-0009.5, logic part);
  - the update scheduling is once a minute, then once a second in the last minute (NF-0001.3);
  - content descriptions (NF-0007.1).
- The CI emulator test still passes.
- Manual checks at the review: the picker's look and use on the S24 FE, and the countdown display while playing.
