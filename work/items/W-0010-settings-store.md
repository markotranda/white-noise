---
id: W-0010
title: Settings store for the four remembered values, with defaults, validation and a schema version
type: build
status: todo
effort: low
priority: normal
sprint: sprint-0003
covers: [D-0001.1, D-0001.2, F-0013.1, F-0013.2]
from_notes: []
depends_on: []
files: [app/src/main/kotlin/io/github/markotranda/whitenoise/settings/, app/src/test/kotlin/io/github/markotranda/whitenoise/settings/]
---

Implement D-0001: noise type, volume, timer minutes and the long fade-in flag, stored in the app's private storage (platform `SharedPreferences`, no AndroidX) with a schema version starting at 1.

## Requirements
- Defaults: pink, 50, 0 (Off), false (F-0013 behavior 3).
- Every value is written as soon as it changes (F-0013 behavior 1), and read at startup.
- Each value is validated on its own: a missing, unreadable or out-of-range value falls back to its default, and the others stay intact.
- A schema version is stored, with a migration hook for future versions.
- Excluded from backup. The app already sets `allowBackup=false` and `dataExtractionRules`; confirm that it covers this file.
- `timerMinutes` is stored and validated now (0 or 1–720), even though the timer UI comes in M-0004.

## Acceptance criteria
- Robolectric tests:
  - the four fields round-trip with their types, ranges and defaults (D-0001.1);
  - a corrupted value (e.g. volume = 500, or a wrong type) falls back to its default while the others are kept (D-0001.2);
  - a fresh store gives pink, 50, Off, false (F-0013.2);
  - brown, 70, 90, true written, then a new store instance reads exactly those (F-0013.1, persistence part).
- The end-to-end force-stop-and-reopen check (F-0013.1) and the update-keeps-settings check (F-0013.3) are manual checks at the review, once W-0012 is wired.
