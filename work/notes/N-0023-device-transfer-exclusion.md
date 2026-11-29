---
id: N-0023
title: Settings are not excluded from phone-to-phone transfer
kind: question
status: dismissed
priority: low
seen_in: W-0010
created: 2026-11-29
---

## Problem
`data_extraction_rules.xml` has only a `<cloud-backup>` section. On Android 12+, `allowBackup="false"` doesn't stop device-to-device transfer, so the settings file could be copied to a new phone. D-0001 only asks for exclusion from cloud backup, so the current setup meets the spec.

## Wanted outcome
The user decides whether moving to a new phone should also skip the settings. If yes, add a `<device-transfer>` section with the same exclusions, and say so in D-0001.

## Context
From the W-0010 build review. Agent-filed.

## Dismissed
2026-11-29, sprint-0003 review: the user is fine with settings copying to a new phone. D-0001 only requires leaving them out of cloud backup.
