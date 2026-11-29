---
id: W-0004
title: Empty dark-screen app as a Gradle project with Kotlin and platform Views
type: build
status: todo
effort: medium
priority: normal
sprint: sprint-0002
covers: [NF-0003.1, NF-0003.2, NF-0004.1, NF-0005.1, NF-0006.1]
from_notes: [N-0001, N-0002, N-0005, N-0008, N-0009]
depends_on: []
files: [settings.gradle.kts, build.gradle.kts, gradle.properties, gradle/, gradlew, gradlew.bat, app/, .gitignore, README.md]
---

The walking skeleton's app: an Android project at the repo root that builds an empty app showing one dark, soft-blue screen (S-0001's colors, no controls yet). It follows the stack in W-0001's findings: Kotlin and platform Views, no AndroidX, no third-party libraries.

## Requirements
- **App:**
  - Application ID `io.github.markotranda.whitenoise`; this is permanent (N-0005).
  - `minSdk 33`, `targetSdk 37`, `compileSdk { version = release(37) { minorApiLevel = 2 } }` with build-tools 36.0.0 (N-0001).
  - App name "White Noise".
- **Versions:** the version name and code come from `-PversionName` / `-PversionCode`, with sensible local defaults (W-0001 Findings §7).
- **Release signing:**
  - Reads the `WN_*` environment variables, treating blank values as missing (`.takeIf { it.isNotBlank() }`).
  - The release build fails without them.
  - `-PappIdSuffix` sets `applicationIdSuffix`, which spike builds use (N-0008, W-0002 Findings §5).
- **Gradle memory:** `gradle.properties` uses `org.gradle.jvmargs=-Xmx1536m` and `kotlin.compiler.execution.strategy=in-process`, so builds fit this 7 GB laptop (N-0002).
- **Lint fixes from the spike (N-0009):**
  - a real launcher icon (a simple adaptive icon is fine)
  - `dataExtractionRules` and `fullBackupContent` (or `allowBackup` set deliberately)
  - no locked orientation
  - edge-to-edge insets handled
- **Tests:** JVM unit tests run with `./gradlew testDebugUnitTest`, with one trivial test to prove the setup. Robolectric is wired up, as W-0001 verified.
- **`.gitignore`:** covers the build outputs, `local.properties`, `.gradle/`, `.idea/` and `.claude/`.
- **`README.md`:** what the app is, how to build it (JDK 21, Android SDK, commands), and how to run the tests.

## Acceptance criteria
- The merged manifest of the release build declares **no permissions at all**: no `INTERNET` or `ACCESS_NETWORK_STATE` (NF-0003.1). The skeleton needs none yet.
- The dependency list has no ads, analytics, crash-reporting or account SDKs (NF-0003.2). The goal is no library dependencies beyond the test ones.
- `minSdk` is 33 and `targetSdk` is 37 (NF-0004.1).
- Every build tool and library is free and open-source (NF-0005.1).
- The release APK is ≤10 MB (NF-0006.1); expected well under 100 KB.
- `./gradlew testDebugUnitTest lint assembleDebug` passes. `assembleRelease` fails without the `WN_*` variables and succeeds with a throwaway local keystore.
- No keystore or password is committed.

## Look at
- W-0001 Findings (§1, §6, §7) and the scratch code on local branch `explore/W-0001-spike`.
- W-0002 Findings §5, and local branch `explore/W-0002-ci`.
- `proto/W-0003-noise-spike` for a working build setup.
