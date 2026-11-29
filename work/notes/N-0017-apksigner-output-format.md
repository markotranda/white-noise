---
id: N-0017
title: The signer check depends on build-tools 36's apksigner output format
kind: flaw
status: planned
priority: low
seen_in: W-0005
created: 2026-11-29
planned_as: [W-0013]
---

## Problem
The workflow parses `Signer #1 certificate SHA-256 digest:`. Build-tools 37.0.0 prints `V2 Signer: certificate SHA-256 digest:` instead.

## Wanted outcome
When `BUILD_TOOLS` is bumped, update the pattern, or make it accept both formats. Until then, it fails safely with an explicit error.

## Context
From W-0005. Agent-filed.
