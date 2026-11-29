---
id: N-0022
title: Write the release workflow's extra guarantees into DL-0001
kind: change
status: applied
priority: normal
seen_in: sprint-0002
created: 2026-11-29
applied_to: [DL-0001, DL-0002]
---

## Problem
The release workflow does more than DL-0001 says:
- `v*` tags must be on main
- a strict tag format (no leading zeros, Y/Z ≤ 999, so the version code formula can't overlap)
- a `.sha256` asset next to the APK
- generated release notes
- a pinned signing certificate, and application ID/version checks against the tag

Draft releases aren't reused; that's accepted as is.

## Wanted outcome
DL-0001 (and DL-0002 for the pinned certificate) states these guarantees, so later changes keep them.

## Context
From the sprint-0002 definition check; the user agreed to file it at the review.
