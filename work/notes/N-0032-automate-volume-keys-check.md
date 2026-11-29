---
id: N-0032
title: Partly automate F-0007.3 (the slider never changes the media volume)
kind: idea
status: draft
priority: low
seen_in: W-0012
created: 2026-11-29
---

## Problem
F-0007.3 is only a manual check.

## Wanted outcome
A Robolectric test asserts that `ShadowAudioManager`'s STREAM_MUSIC volume is unchanged after slider changes.

## Context
Agent-filed.
