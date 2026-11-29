---
id: W-0003
title: Noise spike APK for on-phone checks, published as a CI pre-release
type: prototype
status: todo
effort: medium
priority: normal
sprint: sprint-0001
covers: [Q-0002, Q-0003, Q-0005]
from_notes: []
depends_on: [W-0001, W-0002]
files: []
---

A throwaway app the user installs on the Samsung Galaxy S24 FE (Android 17 / One UI) to answer the questions that only the device can answer. Build it with the stack, audio path and generators from W-0001's findings, and sign it the way W-0002's findings describe. It lives on `proto/W-0003-noise-spike` and is never merged.

## What the spike does
- Plays white, pink or brown noise, generated in real time, from a foreground service of type `mediaPlayback`, with a MediaSession and a media notification that has a play/pause control.
- Has a minimal screen: type buttons, play/pause, and an **on-screen event log** (kept across screen-off). The log records with timestamps every audio-focus change (with its type, e.g. `AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK`), playback start and stop, service start and stop, and any audio underrun or stream error. The user must be able to read what the alarm requested without adb.
- On focus loss, ducks or pauses as the log shows, so the alarm behavior can be judged.
- Asks for notification permission at start, so the user can deny it and see whether the media notification still appears.

## Publishing
Push a `spike-v0.0.1` tag (from the proto branch) to `markotranda/white-noise`. A workflow builds the signed APK and creates a **pre-release** with the APK attached. Report the release URL in `DONE:`.

## Demo checks (the user runs these on the S24 FE; the feedback goes in `## Feedback` at the sprint review)
1. **Q-0002:** an 8-hour run with the screen off, battery setting at its default. Does it play all night? Any gaps in the event log? Battery % for the app in battery settings.
2. **Q-0003:** a Samsung Clock alarm during playback. Is it clearly audible over the ducked noise? Which focus change did the log show?
3. **Q-0005:** with notification permission denied, does the media notification or lock-screen control still appear?

## Acceptance criteria
- The pre-release exists with a signed APK that installs on Android 13+.
- `DONE:` lists the release URL and the demo checks above in a form the user can follow on the phone.
