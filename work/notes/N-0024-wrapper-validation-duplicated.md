---
id: N-0024
title: The Gradle wrapper validation script is copied three times
kind: idea
status: draft
priority: low
seen_in: W-0013
created: 2026-11-29
---

## Problem
The `Validate Gradle wrapper` step is duplicated in two ci.yml jobs and in release.yml, so a future fix could miss a copy.

## Wanted outcome
One copy: a small script in the repo, or a local composite action.

## Context
Agent-filed.
