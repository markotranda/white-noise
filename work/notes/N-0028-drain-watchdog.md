---
id: N-0028
title: No watchdog if the audio output stalls during a pause fade
kind: flaw
status: planned
priority: normal
seen_in: W-0011
created: 2026-11-29
planned_as: [W-0017]
---

## Problem
If the audio output stops taking data while a pause fade drains, the wake lock and the foreground service stay held.

## Wanted outcome
When M-0004 adds a main-thread scheduler for the timer, a check about 5 s after a pause hard-stops a loop that is still open while the app is paused.

## Context
Agent-filed.
