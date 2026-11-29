---
id: N-0025
title: The AVD cache saves from every branch
kind: flaw
status: draft
priority: low
seen_in: W-0013
created: 2026-11-29
---

## Problem
ci.yml's emulator job saves the AVD cache from every branch, unlike the Gradle cache (main only). Per-branch entries can push useful caches out of the 10 GB repo limit.

## Wanted outcome
A restore/save split for the AVD cache, saving only on main.

## Context
Agent-filed.
