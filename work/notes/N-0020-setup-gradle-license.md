---
id: N-0020
title: Check whether setup-gradle@v6 caching is closed-source, and replace it if so
kind: bug
status: planned
priority: normal
seen_in: sprint-0002
created: 2026-11-29
planned_as: [W-0013]
---

## Problem
`gradle/actions/setup-gradle@v6`, used in ci.yml and release.yml, may rely on a closed-source caching component under separate terms. That would break NF-0005.1. Unverified.

## Wanted outcome
Verify the license. If it's not open-source, switch to `actions/cache` for the Gradle cache (or an open-source alternative), and keep CI and release runs green.

## Context
From the sprint-0002 definition check (W-0005, W-0006).
