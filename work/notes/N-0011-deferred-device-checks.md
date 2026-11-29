---
id: N-0011
title: On-device checks deferred from the spike demo
kind: question
status: dismissed
priority: high
seen_in: sprint-0001
created: 2026-11-29
---

## Problem
The sprint-0001 spike demo passed on install, playback and notifications, but the checks that answer the remaining open questions weren't run yet.

## Wanted outcome
Run with the `spike-v0.0.1` APK (or a later build) on the S24 FE, following `## Demo steps` in W-0003, so that Q-0002, Q-0003 and Q-0005 can be resolved:
- **Q-0002:** an overnight run at default battery settings. Does it still play in the morning, what battery % does it use, any heartbeat gaps in the log?
- **Q-0003:** a Samsung Clock alarm during playback. Is it audible, which focus change did it cause, does the noise come back to full afterwards? Also a phone call: pause, then resume.
- **Q-0005:** notification and lock-screen control with notification permission **denied** (`playback notification active=…` in the log).
- The ear checks: level match between the types, loudness at full volume, clicks.

## Context
Deferred by the user at the sprint-0001 review. M-0001 can't be `done` until these are answered.

## Seen again
- 2026-11-29, during W-0008: if -24 dB(K) is too quiet at the ear check, raising `TARGET_DBK` by more than about 1.4 dB takes brown's 8-hour peak past the -1 dBFS margin. The remedy is to raise the brown corner from 20 Hz to 30-40 Hz first, then the target, and recompute the raw-level constants.

## Handled
2026-11-29: the user ran the checks. Overnight run, alarm and notification-denied checks all passed. Q-0002, Q-0003 and Q-0005 are resolved in the definition. Closed as handled (no items needed).
