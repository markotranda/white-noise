---
id: N-0009
title: The real app should fix the lint warnings the spike showed
kind: flaw
status: planned
priority: normal
seen_in: W-0003
created: 2026-11-29
planned_as: [W-0004]
---

## Problem
The spike's lint warns about:
- the locked portrait orientation (ignored from Android 16)
- the missing app icon
- `allowBackup` without `dataExtractionRules`
- the wake lock with no timeout

## Wanted outcome
The real app (M-0002 onward) handles the first three. The intended timeout-less wake lock is commented on or suppressed.

## Context
Agent-filed, not yet interviewed.
