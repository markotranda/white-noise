---
id: N-0027
title: Level engine handover for W-0011's latency, and room left for M-0004
kind: idea
status: planned
priority: normal
seen_in: W-0009
created: 2026-11-29
planned_as: [W-0011, W-0016, W-0017]
---

## Problem
The level engine applies commands at once, but W-0011 renders each 250 ms block ahead, behind about 1 s of AudioTrack buffer. A pause could reach silence about 2 s after the tap, against "about 1 s" (F-0003.2, F-0006.3). Slider moves and ducking could be heard up to about 1.25 s late, against "immediately" (F-0007 behavior 4).

## Wanted outcome
- **W-0011:**
  - use smaller writes or a smaller buffer (`setBufferSizeInFrames`) while `!engine.isSteady`;
  - call `render` before generating each block;
  - drain the track with `stop()`, not `flush()`, when `isStopped`;
  - use `engine.stop()` for a hard cut on output failure or refused focus;
  - drive the UI from its own playing/paused state, not from `LevelEngine.State`, because a fifth `FADING_OUT` state comes in M-0004.
- W-0011: construct the engine as `LevelEngine(rate, typeCount = NoiseType.entries.size, initialType = type.ordinal)`; `gains[type.ordinal]` pairs with `NoiseGenerator.fill`; skip silent types with `isActive` (NF-0001).
- For the review: the volume range is 40 dB (`VolumeCurve.RANGE_DB`), deliberately below the item's "e.g. 50-60 dB", so that 1% stays audible (F-0007.1). It is judged by ear.
- **M-0004:**
  - the timer fade-out as a fifth state, falling from `min(1, uCur/uVol)` to 0 over the time left;
  - F-0005's 3 s return to the set volume, as a fade-in with an explicit length;
  - F-0009 behavior 3, a full fade-in from silence after a call, via `play(fromSilence)` or `stop()` then `play()`;
  - the engine clock runs about 1 s ahead of what's heard, which matters for the timer's end.

## Context
From W-0009's report. Passed to W-0011 directly. Agent-filed.
