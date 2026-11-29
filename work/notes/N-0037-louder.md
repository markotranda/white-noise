---
id: N-0037
title: The noise is too quiet at full phone volume
kind: bug
status: planned
priority: high
seen_in: user
created: 2026-11-29
planned_as: [W-0014]
---

## Problem
On the S24 FE at full media volume, v0.0.3 isn't loud enough. The generators target -24 dB(K) (`TARGET_DBK`), and brown's 8-hour peak (-2.4 dBFS) leaves only about 1.4 dB of room.

## Wanted outcome
As loud as cleanly possible: raise brown's corner from 20 Hz to 30–40 Hz (keeping its rumble character), then raise the common target for all three as far as the no-clip margin allows, likely 6–9 dB louder. Keep the level match, the linear crossfade's no-clip guarantee and the 8-hour stability tests. The user judges the result by ear on a test release.

## Context
From the user's v0.0.3 test, 2026-11-29. W-0001 and W-0008 flagged this risk. The 40 dB volume curve (F-0007.1: 1% audible) may need a look once the top level moves.
