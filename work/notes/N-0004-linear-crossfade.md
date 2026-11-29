---
id: N-0004
title: F-0002's crossfade must be linear to avoid clipping brown
kind: change
status: applied
priority: normal
seen_in: W-0001
created: 2026-11-29
applied_to: [F-0002]
planned_as: [W-0009]
---

## Problem
An equal-power crossfade between noise types can push brown noise above full scale.

## Wanted outcome
The F-0002.2 crossfade uses linear gains (a and 1-a). Either the definition states this, or it becomes an implementation rule for the build item.

## Context
From W-0001 Findings §3 (brown peaks around -2.7 dBFS over 8 h). Agent-filed, not yet interviewed.
