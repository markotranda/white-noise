---
id: N-0031
title: The main screen clips its controls in short windows
kind: flaw
status: draft
priority: low
seen_in: W-0012
created: 2026-11-29
---

## Problem
The fixed column is about 464 dp tall with no ScrollView, so in split-screen or a pop-up window under about 470 dp, controls (possibly the play button) are clipped.

## Wanted outcome
All controls stay reachable in short windows: wrap the column in a ScrollView, or shrink the gaps.

## Context
Agent-filed.
