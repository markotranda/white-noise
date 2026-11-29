---
id: N-0016
title: The key alias secret masks every 'white-noise' in run logs
kind: flaw
status: draft
priority: low
seen_in: W-0005
created: 2026-11-29
---

## Problem
`WN_KEY_ALIAS` is `white-noise`, so GitHub masks that string everywhere in run logs (`***-X.Y.Z.apk`, `markotranda/***`).

## Wanted outcome
Leave it unless the logs become a problem; changing the alias means re-keying. It's documented in the README.

## Context
Cosmetic. From W-0005. Agent-filed.
