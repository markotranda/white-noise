---
id: N-0034
title: A write failure mid-play cuts the sound with no fade and leaves a paused notification
kind: bug
status: planned
priority: normal
seen_in: sprint-0003
created: 2026-11-29
planned_as: [W-0018]
---

## Problem
If writing audio fails while playing, the controller hard-stops (`stopNow`, PlaybackController.kt:127, 175) and the service leaves a paused notification (PlaybackService.kt:90-97). F-0001's edge case only defines failure at start.

## Wanted outcome
Mid-play failure is handled deliberately: no crash, the state shows paused, and the notification behaves as for a pause (or is removed), with a defined rule. If the behavior changes, F-0001's edge case says so.

## Context
From the sprint-0003 definition check; the user agreed to file it for M-0004.
