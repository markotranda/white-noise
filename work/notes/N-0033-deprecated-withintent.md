---
id: N-0033
title: PlaybackServiceTest uses the deprecated ServiceController.withIntent
kind: flaw
status: planned
priority: low
seen_in: W-0012
created: 2026-11-29
planned_as: [W-0017]
---

## Problem
`PlaybackServiceTest.kt:66` uses the deprecated `ServiceController.withIntent`, the only Kotlin warning in the test sources.

## Wanted outcome
Replace it with the current Robolectric API, so the test sources compile without warnings.

## Context
From W-0011, seen in W-0012. Agent-filed.
