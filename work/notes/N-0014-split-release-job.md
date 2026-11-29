---
id: N-0014
title: Split the release workflow so signing secrets don't share a write-permission job
kind: idea
status: draft
priority: low
seen_in: W-0005
created: 2026-11-29
---

## Problem
The release job has `contents: write` throughout, and third-party actions pinned by major tag run in the same job as the signing secrets.

## Wanted outcome
A `build` job (`contents: read`) builds and verifies the APK and uploads it as an artifact. A `publish` job (`contents: write`) only runs `gh release`. Optionally, actions are pinned by commit SHA.

## Context
From the W-0005 build review. Agent-filed.
