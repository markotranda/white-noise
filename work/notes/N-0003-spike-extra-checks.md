---
id: N-0003
title: Extra logging and checks worth adding to the noise spike
kind: idea
status: dismissed
priority: normal
seen_in: W-0001
created: 2026-11-29
---

## Problem
The W-0003 spike could miss facts needed to answer Q-0001 and Q-0002 on the device.

## Wanted outcome
The spike and its demo checks also cover:
- logging `isOffloadedPlaybackSupported`, `getBufferCapacityInFrames()`, `getUnderrunCount()` and `write()` errors
- requesting focus with `setWillPauseWhenDucked(true)`, so the alarm's focus change reaches the log
- `dumpsys power` and `dumpsys audio` while playing and while paused
- an ear check that the three K-matched types sound equally loud
- an ear check that full media volume is loud enough (the ceiling is about -24 LUFS; if too quiet, raise the brown corner to 30-40 Hz, then the target level)
- optionally, a 'no wake lock' toggle for a second night

## Context
From W-0001. Passed to W-0003 as suggestions. Agent-filed, not yet interviewed.

## Dismissed
2026-11-29: already applied in the W-0003 spike (sprint-0001). Dismissed with the user's OK at sprint-0002 planning.
