---
id: N-0013
title: CI and the release workflow should run lint; it treats warnings as errors
kind: idea
status: planned
priority: normal
seen_in: W-0004
created: 2026-11-29
planned_as: [W-0005, W-0006]
---

## Problem
The app sets `lint { warningsAsErrors = true }`, so a new lint warning fails `./gradlew lint`. Version-check warnings (`GradleDependency`, `NewerVersionAvailable`) may start failing builds as newer versions come out.

## Wanted outcome
W-0005 and W-0006 run lint with the build. If version-check warnings appear, those IDs are disabled. The release workflow runs Gradle from `.` (not `spike/`) and keeps `--no-configuration-cache`.

## Context
Passed to W-0005 and W-0006 directly. Agent-filed.
