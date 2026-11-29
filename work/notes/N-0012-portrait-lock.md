---
id: N-0012
title: Portrait lock: the definition says portrait only, but N-0009 asked to remove the lock
kind: question
status: dismissed
priority: normal
seen_in: W-0004
created: 2026-11-29
---

## Problem
W-0004 asked for 'no locked orientation' (from N-0009's lint warning), but the definition says portrait only: S-0001 'Portrait only', S-0001.5 'Rotating the phone doesn't rotate the screen', and landscape is out of scope.

## Wanted outcome
The user confirms the portrait lock, or changes the definition.

## Context
W-0004 kept `screenOrientation="portrait"` and suppressed the lint warning with a comment. Android 16+ ignores the lock only on large screens (smallest width ≥ 600 dp); phones like the S24 FE still honour it. Reversing it is one manifest attribute. For the sprint-0002 review. Agent-filed.

## Dismissed
2026-11-29, sprint-0002 review: the user keeps the portrait lock, which matches S-0001 ("Portrait only").
