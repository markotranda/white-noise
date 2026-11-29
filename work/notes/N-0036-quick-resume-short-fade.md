---
id: N-0036
title: Resuming soon after a pause shouldn't use the 1-minute fade-in
kind: change
status: applied
priority: normal
seen_in: user
created: 2026-11-29
applied_to: [F-0004]
planned_as: [W-0015]
---

## Problem
With the 1-minute fade-in on, pausing and playing again shortly after winds up over a whole minute again.

## Wanted outcome
A play within 1 minute of a pause uses the short fade (about 3 s), even with the toggle on. After more than 1 minute paused, the 1-minute fade applies again.

## Context
From the user's v0.0.3 test, 2026-11-29. Applied to F-0004 (behavior 1 and the new criterion F-0004.5). The pause-fade exception (play during the 1 s pause fade fades up from the current level) stays.
