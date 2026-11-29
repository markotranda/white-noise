---
id: N-0002
title: Gradle gets OOM-killed on this 7 GB laptop
kind: flaw
status: planned
priority: normal
seen_in: W-0001
created: 2026-11-29
planned_as: [W-0004]
---

## Problem
Gradle with a 2 GB heap plus a separate Kotlin daemon was OOM-killed on the first Robolectric run.

## Wanted outcome
Local builds and tests run reliably on this machine.

## Context
W-0001 suggests `org.gradle.jvmargs=-Xmx1536m` and `kotlin.compiler.execution.strategy=in-process` in gradle.properties. Agent-filed, not yet interviewed.
