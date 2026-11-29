---
id: N-0005
title: Choose the permanent applicationId before the first release
kind: question
status: planned
priority: high
seen_in: W-0001
created: 2026-11-29
planned_as: [W-0004]
---

## Problem
The applicationId becomes permanent at the first release: updates over an older install depend on it (DL-0003.2).

## Wanted outcome
The user confirms the applicationId before v0.1. Suggested: `io.github.markotranda.whitenoise`. The spike uses a `.spike` suffix so it never collides with the real app.

## Context
From W-0001. Agent-filed, not yet interviewed.

Decided at sprint-0002 planning: `io.github.markotranda.whitenoise`.
