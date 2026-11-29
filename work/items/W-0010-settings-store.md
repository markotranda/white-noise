---
id: W-0010
title: Settings store for the four remembered values, with defaults, validation and a schema version
type: build
status: done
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

## Plan

### Approach
One small class, `SettingsStore`, wraps a private `SharedPreferences` file named `settings` (platform API, no AndroidX). Reads go through `prefs.all` and check each value's type and range on its own, so a wrong type or an out-of-range value never throws. It becomes that field's default, and the other fields keep their stored values. Each setter validates its argument with `require`, so a caller bug fails loudly. It then writes just that key with `apply()`, so every change is saved as soon as it happens.

The noise type is stored as the string `white`, `pink` or `brown`, through a settings-local enum `StoredNoiseType`. W-0012 maps it to `audio/NoiseType` later, so this item doesn't depend on W-0008.

The schema version is stored under `schemaVersion`. The constructor runs `migrate()`. A missing version (fresh install or pre-versioned file) or an older one is brought up to `CURRENT_SCHEMA_VERSION = 1` through a `when` over the stored version: that is the hook for future steps. A version newer than the app knows is left as it is, and the values are still read field by field. Nothing needs migrating yet, so the version-1 step only writes the version.

Backup: the manifest has `allowBackup="false"`, and `data_extraction_rules.xml` excludes the `sharedpref` domain (and every other domain) from `<cloud-backup>`. That covers `shared_prefs/settings.xml`, so no resource change is needed.

### Interface
Package `io.github.markotranda.whitenoise.settings`.

```kotlin
enum class StoredNoiseType(val key: String) {
    WHITE("white"), PINK("pink"), BROWN("brown");
    companion object { fun fromKey(key: String?): StoredNoiseType? }
}

data class Settings(
    val noiseType: StoredNoiseType = StoredNoiseType.PINK,
    val volume: Int = 50,          // VOLUME_RANGE = 1..100
    val timerMinutes: Int = 0,     // TIMER_OFF = 0, or 1..TIMER_MAX_MINUTES (720)
    val longFadeIn: Boolean = false,
) {
    companion object {
        val DEFAULTS: Settings
        val VOLUME_RANGE: IntRange          // 1..100
        const val TIMER_OFF: Int            // 0
        const val TIMER_MAX_MINUTES: Int    // 720
        fun isValidVolume(volume: Int): Boolean
        fun isValidTimerMinutes(minutes: Int): Boolean   // 0 or 1..720
    }
}

class SettingsStore(context: Context) {
    fun load(): Settings
    fun setNoiseType(type: StoredNoiseType)
    fun setVolume(volume: Int)            // IllegalArgumentException outside 1..100
    fun setTimerMinutes(minutes: Int)     // IllegalArgumentException unless 0 or 1..720
    fun setLongFadeIn(enabled: Boolean)
    companion object {
        const val PREFS_NAME = "settings"
        const val CURRENT_SCHEMA_VERSION = 1
        const val KEY_SCHEMA_VERSION = "schemaVersion"   // Int
        const val KEY_NOISE_TYPE = "noiseType"            // String
        const val KEY_VOLUME = "volume"                   // Int
        const val KEY_TIMER_MINUTES = "timerMinutes"      // Int
        const val KEY_LONG_FADE_IN = "longFadeIn"         // Boolean
    }
}
```

The prefs file is `context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)`, so tests can corrupt values directly.

### Files
- `app/src/main/kotlin/io/github/markotranda/whitenoise/settings/StoredNoiseType.kt`
- `app/src/main/kotlin/io/github/markotranda/whitenoise/settings/Settings.kt`
- `app/src/main/kotlin/io/github/markotranda/whitenoise/settings/SettingsStore.kt`
- `app/src/test/kotlin/io/github/markotranda/whitenoise/settings/SettingsStoreTest.kt`

### Tests
Robolectric (`@Config(sdk = [37])`), in `SettingsStoreTest`:
- A fresh store loads pink, 50, 0, false (F-0013.2) and writes `schemaVersion = 1`.
- Round trip (D-0001.1):
  - each setter followed by `load()` returns the value;
  - each noise type round-trips;
  - the boundaries are accepted: 1 and 100 for volume, 0, 1 and 720 for the timer;
  - the values are stored as String, Int, Int and Boolean under their keys.
- The setters reject volume 0 and 101, and timer -1 and 721.
- Brown, 70, 90, true written, then a new `SettingsStore` instance loads exactly those (F-0013.1, persistence part).
- Corruption (D-0001.2), each case with the other three fields set to non-defaults and checked intact:
  - volume = 500, and volume stored as a String;
  - timer = 721 and -5;
  - noise type `"purple"`, and noise type stored as an Int;
  - long fade-in stored as a String.
- Migration:
  - a file with values but no `schemaVersion` keeps its values and gets version 1;
  - a file with `schemaVersion = 99` keeps 99 and still loads its valid values.

### Decisions
- **Noise type** is stored as its own string values through a settings-local enum, not `audio/NoiseType`: per the orchestrator's brief (W-0008 runs in parallel; W-0012 maps them).
- **`apply()` rather than `commit()`:** *convention*. The in-memory write is immediate, and the platform flushes pending writes when the activity stops. `commit()` on the main thread is discouraged.
- **Invalid stored values** are read as defaults but not rewritten; the next change overwrites them: *convention* (it keeps reads free of side effects).
- **Setters throw** `IllegalArgumentException` for out-of-range input rather than clamping: *convention*. An out-of-range value is a caller bug, since the UI only offers valid ones.
- **A newer stored schema version** is left alone, and the values are still read field by field: *convention*. Android can't downgrade an app without uninstalling it, except for debug reinstalls.
- **Naming:** the file is `settings`, and the keys equal the D-0001 field names: *convention*.

### Risks
- None of note. The force-stop check (F-0013.1 end to end) and the update check (F-0013.3) stay manual at the review, once W-0012 is wired.

## Result

Branch `w/W-0010-settings-store` (2 commits). The settings store is in `settings/`:
- `StoredNoiseType`: `white`, `pink` and `brown`, settings-local.
- `Settings`: the defaults, the ranges and the validators.
- `SettingsStore`: a private platform `SharedPreferences` file named `settings`. Each setter validates its value (`IllegalArgumentException`) and writes only its own key with `apply()`. `load()` checks each field on its own through `prefs.all`, so a missing, wrongly typed or out-of-range value becomes that field's default and the others are kept. The constructor runs `migrate()`, which steps from the stored `schemaVersion` up to 1 through a `when`. A newer version is left alone.

**Backup:** `allowBackup="false"` plus the `sharedpref` exclusion in `<cloud-backup>` covers `shared_prefs/settings.xml`, so nothing needed to change.

**Checks (all run):**
- `./gradlew testDebugUnitTest lint` passes: 36 tests, 24 of them new in `SettingsStoreTest`. Lint finds "No issues found" with `warningsAsErrors`, and the compiler gives no warnings.
- **Red check:** 20 of the 24 new tests failed against a `TODO()` stub of `SettingsStore`. The 4 that passed test the `Settings` constants, the validators and the `StoredNoiseType` keys. Those were written in full as part of the stub, because the tests need them to compile.
- **Coverage:**
  - defaults (F-0013.2);
  - round trip with the boundaries and the stored types (D-0001.1);
  - setter rejection;
  - a new instance reading brown, 70, 90, true (F-0013.1, persistence part);
  - seven corruption cases with the other fields kept (D-0001.2);
  - migration from an unversioned file, and a newer version left alone.
- **Review:** one reviewer accepted, with no must-fix findings.

**Deviations from the plan:** none. F-0013.1 end to end and F-0013.3 stay manual checks at the review, once W-0012 is wired.
