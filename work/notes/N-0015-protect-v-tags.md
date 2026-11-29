---
id: N-0015
title: v* tag guard protects against mistakes, not against someone with push access
kind: idea
status: draft
priority: low
seen_in: W-0005
created: 2026-11-29
---

## Problem
The main-only guard lives in the tagged commit's own `release.yml`, so a side-branch tag with an edited workflow could still get a release-signed APK.

## Wanted outcome
If there is ever more than one maintainer: a tag ruleset restricting who can create `v*` tags, or the `WN_*` secrets in a GitHub environment with a deployment rule.

## Context
Fine with a single maintainer. From the W-0005 build review. Agent-filed.
