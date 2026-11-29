---
id: N-0001
title: Builds need compileSdk 37.2 and build-tools 36.0.0
kind: idea
status: planned
priority: normal
seen_in: W-0001
created: 2026-11-29
planned_as: [W-0004]
---

## Problem
Current AndroidX libraries need compileSdk 37.1 or later; android-37.0 fails AGP's AAR metadata check.

## Wanted outcome
CI (W-0002), the spike (W-0003) and the real project use `compileSdk { version = release(37) { minorApiLevel = 2 } }`, and install `platforms;android-37.2` plus `build-tools;36.0.0` (AGP 9.5's default) on the runner.

## Context
Found by W-0001 (Findings §1, §6). Agent-filed, not yet interviewed.

## Seen again
- 2026-11-29, during W-0002: confirmed on the GitHub runner. sdkmanager installs platforms;android-37.2 and build-tools;36.0.0 in the workflow; a whole run takes about 1.5 minutes.
