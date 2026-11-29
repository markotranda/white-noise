---
id: W-0012
title: Main screen with type picker, play button, static timer, volume slider and fade-in toggle, wired to playback and settings
type: build
status: todo
effort: medium
priority: normal
sprint: sprint-0003
covers: [S-0001.1, S-0001.2, S-0001.3, S-0001.4, S-0001.5, S-0001.7, F-0007.1, F-0007.3, F-0008.3, F-0013.1, NF-0001.3, NF-0007.1]
from_notes: []
depends_on: [W-0010, W-0011]
files: [app/src/main/kotlin/io/github/markotranda/whitenoise/MainActivity.kt, app/src/main/kotlin/io/github/markotranda/whitenoise/ui/, app/src/main/res/layout/, app/src/main/res/values/, app/src/main/res/drawable/, app/src/test/kotlin/io/github/markotranda/whitenoise/MainActivityTest.kt, app/src/test/kotlin/io/github/markotranda/whitenoise/ui/, app/src/androidTest/]
---

The real S-0001 screen, in platform Views, replacing the empty skeleton screen. It's wired to the playback service (W-0011) and the settings store (W-0010).

## Requirements
- **Controls, top to bottom:**
  - **Type picker:** white, pink and brown, with the selected one clearly marked.
  - **Play/pause button:** big and round, centered, with a play or pause icon.
  - **Timer display:** shows a static "Off" for now. It's non-interactive; the timer comes in M-0004.
  - **Volume slider:** 1–100%, can't go below 1.
  - **Fade-in toggle:** a labeled switch, "1-minute fade-in".
- **Look (S-0001):**
  - near-black navy background and soft blues; no element above 75% HSL lightness, including text (set text colours explicitly, because `Theme.Material` defaults to white);
  - rounded shapes;
  - no animations while playing;
  - always dark, portrait, edge-to-edge.
- **Behavior:**
  - The controls reflect and drive the service: type, volume, toggle, play/pause.
  - The button always reflects the actual state, including pauses from the notification.
  - Settings load at start and save on every change (F-0013).
  - Reopening while playing shows the pause icon and the current type (F-0008.3; time left comes in M-0004).
- **Notification permission:** asked once on the first play, without delaying playback (I-0001 errors).
- **Phone volume:** the slider only changes the set volume and never touches the phone's media volume (F-0007.3).
- **TalkBack (NF-0007.1):** meaningful labels and state for every control, e.g. "Play", "Pink noise, selected", "Volume, 50 percent", "Timer, off", "One-minute fade-in, off".
- **Redraws (NF-0001.3):** nothing redraws while playing, apart from state changes.

## Acceptance criteria
- Robolectric tests:
  - all five controls are present on the one screen (S-0001.1);
  - the colour lightness limits hold (S-0001.2);
  - the screen stays dark under the light system theme (S-0001.4);
  - the orientation is locked to portrait (S-0001.5);
  - the play button is at least 96 dp and the largest element, and other touch targets are at least 48 dp (S-0001.7);
  - the slider's minimum is 1 (F-0007.1);
  - controls carry content descriptions and state (NF-0007.1);
  - saved settings show at start (F-0013.1, UI part);
  - the playing state shows the pause icon and the current type (F-0008.3, logic part).
- The CI emulator launch test still passes (update it for the new screen).
- Manual checks at the review:
  - nothing moves while playing (S-0001.3, NF-0001.3);
  - the phone's volume keys work and the slider doesn't move (F-0007.3);
  - force-stop and reopen keeps the settings (F-0013.1);
  - TalkBack reads every control.
