---
id: N-0010
title: The release workflow should fail an APK that asks for network permissions
kind: idea
status: planned
priority: normal
seen_in: W-0003
created: 2026-11-29
planned_as: [W-0005]
---

## Problem
Nothing in the planned release workflow stops a network permission from slipping into a release (NF-0003.1).

## Wanted outcome
M-0002's `release.yml` carries the guard added on `proto/W-0003-noise-spike`: the build fails if the APK requests INTERNET or ACCESS_NETWORK_STATE.

## Context
Agent-filed, not yet interviewed.
