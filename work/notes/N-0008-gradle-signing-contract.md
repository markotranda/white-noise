---
id: N-0008
title: The app's Gradle setup needs W-0002's two signing contract changes
kind: idea
status: planned
priority: normal
seen_in: W-0002
created: 2026-11-29
planned_as: [W-0004]
---

## Problem
W-0001's `app/build.gradle.kts` treats an empty `WN_*` env var as set, and GitHub Actions passes "" for a missing secret. It also has no way to give spike builds a separate application ID.

## Wanted outcome
The spike (W-0003) and the real app read the `WN_*` env vars with `.takeIf { it.isNotBlank() }`, and set `applicationIdSuffix` from `-PappIdSuffix` (the workflow passes `.spike` for `spike-v*` tags). See W-0002 Findings §5.

## Context
This also settles part of N-0005: spike builds use `io.github.markotranda.whitenoise.spike`. Agent-filed, not yet interviewed.
