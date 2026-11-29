---
id: N-0021
title: The release workflow doesn't enforce the 10 MB APK limit
kind: bug
status: planned
priority: low
seen_in: sprint-0002
created: 2026-11-29
planned_as: [W-0013]
---

## Problem
`release.yml` prints the APK size but doesn't fail above 10 MB (NF-0006.1).

## Wanted outcome
The release workflow fails before publishing if the APK is larger than 10 MB.

## Context
From the sprint-0002 definition check. The APK is about 25 KB today.
