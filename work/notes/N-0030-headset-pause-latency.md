---
id: N-0030
title: A pause with the screen off reaches silence about 2 s after the press
kind: flaw
status: dismissed
priority: low
seen_in: W-0011
created: 2026-11-29
---

## Problem
With the screen off, W-0011 uses the deep 1 s buffer, so a pause from a headset button reaches silence about 2 s after the press, against F-0003.2's 'about 1 s'. The in-app and lock-screen controls have the screen on and are fast.

## Wanted outcome
The user decides whether that's acceptable. If not, switch to the interactive buffer on any command, at a small battery cost.

## Context
Agent-filed.

## Dismissed
2026-11-29, sprint-0003 review: the user accepts about 2 s for a screen-off headset pause, which saves battery all night.
