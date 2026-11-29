---
id: sprint-0003
title: Bedtime noise
status: review
focus: run items in parallel, 3 at a time
items: [W-0008, W-0009, W-0010, W-0013, W-0011, W-0012]
end_commit: 07682240868ec911070ad858dff9a206cb3aff20
---

## Goal
All of M-0003 Bedtime noise: open the app, pick white, pink or brown and a volume, and press play. It fades in, keeps playing with the screen locked, can be paused from the lock screen, and remembers the settings.
- W-0008 (generators), W-0009 (level engine) and W-0010 (settings) are independent and run first.
- W-0011 combines the generators and the level engine into the playback service.
- W-0012 builds the screen on top.
- W-0013 is a small CI-hygiene item outside the goal. There was room, and it touches no app code.

Agreed when planning:
- The timer (F-0005/F-0006) stays in M-0004. The screen shows a static, non-interactive "Off" in its place.
- The definition changes from N-0004 (linear crossfade), N-0019 (Android SDK license) and N-0022 (release guarantees) were applied.
- Calls, alarms and other interruptions are M-0004. This sprint only requests and abandons audio focus, and doesn't start when focus is refused.

## Carry-over
None: every sprint-0002 item is done.
