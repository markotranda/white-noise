---
id: N-0035
title: Run M-0003's on-device checks on v0.0.3
kind: question
status: dismissed
priority: high
seen_in: sprint-0003
created: 2026-11-29
---

## Problem
M-0003's playback, lock-screen, ear and settings criteria can only be confirmed on the S24 FE.

## Wanted outcome
The "Manual checks" list in the sprint-0003 review is run on v0.0.3 (https://github.com/markotranda/white-noise/releases/tag/v0.0.3), and any failure becomes a bug note. Then M-0003 can be marked done.

## Context
F-0013.3 (settings kept across an update) needs the next release over v0.0.3, since v0.0.2 had no settings. The lock-screen check with notifications denied also answers Q-0005 (N-0011).

## Handled
2026-11-29: the user ran the v0.0.3 checklist and everything works. Two follow-ups were filed: N-0036 (quick resume, applied to F-0004) and N-0037 (louder). F-0013.3 (settings kept across an update) is re-checked with the next release. Closed as handled.
