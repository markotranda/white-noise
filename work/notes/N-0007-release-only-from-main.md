---
id: N-0007
title: Release workflow should refuse v* tags not on main
kind: idea
status: planned
priority: low
seen_in: W-0002
created: 2026-11-29
planned_as: [W-0005]
---

## Problem
The W-0002 workflow builds and publishes any `v*` tag, even on a commit outside main.

## Wanted outcome
M-0002's release workflow fails a `v*` tag whose commit isn't reachable from origin/main (e.g. `git merge-base --is-ancestor "$GITHUB_SHA" origin/main` with `fetch-depth: 0`). `spike-v*` tags stay exempt.

## Context
Agent-filed, not yet interviewed.
