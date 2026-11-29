---
id: N-0006
title: Release tags must be pushed one at a time
kind: flaw
status: planned
priority: normal
seen_in: W-0002
created: 2026-11-29
planned_as: [W-0005]
---

## Problem
GitHub starts no workflow when more than three tags are pushed in one `git push`. The first batch of four W-0002 test tags triggered nothing.

## Wanted outcome
Every tagging step (project-release, W-0003, M-0002) pushes each release tag on its own (`git push origin vX.Y.Z`), and never uses `git push --tags`.

## Context
Agent-filed, not yet interviewed.
