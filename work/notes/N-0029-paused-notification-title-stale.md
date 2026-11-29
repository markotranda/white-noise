---
id: N-0029
title: The paused notification's title goes stale after a type change
kind: flaw
status: planned
priority: low
seen_in: W-0011
created: 2026-11-29
planned_as: [W-0017]
---

## Problem
A type change while paused, once the service has stopped, isn't re-posted to the detached notification. The lock-screen session metadata does update.

## Wanted outcome
The paused notification shows the current type. Fits with M-0004's notification work (the timer text); the delete intent tells whether it's still showing.

## Context
Agent-filed.
