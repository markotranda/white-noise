---
id: N-0026
title: The no-audio-assets check scans source sets, not the APK
kind: idea
status: draft
priority: low
seen_in: W-0008
created: 2026-11-29
---

## Problem
F-0001.4 is about the APK, but `NoAudioAssetsTest` scans only the module's source sets. Audio arriving through a dependency AAR's `res/raw` or `assets` would only be caught by an APK-level check.

## Wanted outcome
CI lists the release APK's `res/raw` and `assets` and fails on audio files.

## Context
There are no runtime dependencies today, so this is low priority. Agent-filed.
