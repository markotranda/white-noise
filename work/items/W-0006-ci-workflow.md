---
id: W-0006
title: CI on every push, with unit tests, lint and an Android 13 emulator smoke test
type: build
status: done
effort: low
priority: normal
sprint: sprint-0002
covers: [NF-0004.3]
from_notes: []
depends_on: [W-0004]
files: [.github/workflows/ci.yml, app/src/androidTest/kotlin/io/github/markotranda/whitenoise/MainActivityLaunchTest.kt, app/build.gradle.kts, gradle/libs.versions.toml]
---

A CI workflow that runs on pushes to main, and on pull requests.

## Requirements
- Run `./gradlew testDebugUnitTest lint assembleDebug`, with the same SDK setup as the release workflow (compileSdk 37.2, build-tools 36.0.0).
- An instrumented smoke test on an **Android 13 (API 33)** emulator (e.g. `reactivecircus/android-emulator-runner` with KVM on `ubuntu-latest`). It installs the debug APK and checks that the main activity launches and shows its screen. This machine has no KVM, so this test runs only in CI.
- Keep the workflow fast and free: cache Gradle, and use a single emulator API level.

## Acceptance criteria
- The app installs and launches on an Android 13 emulator in CI (NF-0004.3; "plays" is added once audio exists, M-0003).
- A green CI run on the item branch, with its run URL in the Result.
- If the instrumented-test dependencies need a change to `app/build.gradle.kts`, keep it minimal and say so in the Result: that file belongs to W-0004.

## Plan

### Approach
One workflow, `.github/workflows/ci.yml`, with two parallel jobs on `ubuntu-latest`:
- **`check`:** checkout, Temurin JDK 21, `gradle/actions/setup-gradle@v6` (Gradle cache; read-only except on main), install `platforms;android-37.2` and `build-tools;36.0.0` with `sdkmanager` (same as W-0002 Findings §6), then `./gradlew testDebugUnitTest lint assembleDebug --no-configuration-cache`. Lint reports are uploaded as an artifact on failure.
- **`emulator`:** same setup, plus the KVM udev rule, an AVD cache (`actions/cache` on `~/.android/avd/*` and `~/.android/adb*`, key by API level), and `reactivecircus/android-emulator-runner@v2` with `api-level: 33`, `arch: x86_64`, `target: default`, no window/audio/boot animation, running `./gradlew connectedDebugAndroidTest --no-configuration-cache`. That task installs the debug APK and the test APK and runs the instrumented test. Test reports are uploaded on failure.

Triggers: `push` on all branches (`'**'`, so tags go only to `release.yml`), `pull_request`, and `workflow_dispatch`. `concurrency` per workflow and ref, cancelling superseded runs. `permissions: contents: read`. `defaults.run.shell: bash` (pipefail, W-0002 §4).

The instrumented test uses AndroidX Test (`ActivityScenario` + `AndroidJUnit4`), the conventional runner. That needs two `androidTestImplementation` deps and `testInstrumentationRunner` in `app/build.gradle.kts`; neither touches the app's runtime classpath (NF-0003.2 unchanged).

### Interface
- `app/src/androidTest/kotlin/io/github/markotranda/whitenoise/MainActivityLaunchTest.kt`, class `MainActivityLaunchTest`, `@RunWith(AndroidJUnit4::class)`:
  - `launchesAndShowsScreen()`: `ActivityScenario.launch(MainActivity::class.java)`; asserts the state reaches `RESUMED`; on the activity, the view with `R.id.root` exists, `isShown`, has non-zero width and height, and its background is a `ColorDrawable` with `R.color.background`.
  - `installedUnderAppId()`: the target context's package name is `io.github.markotranda.whitenoise` (the debug APK is what got installed).
- `app/build.gradle.kts`: `defaultConfig { testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner" }`; `androidTestImplementation(libs.androidx.test.runner)`, `androidTestImplementation(libs.androidx.test.ext.junit)`.
- `gradle/libs.versions.toml`: `androidx-test-runner` 1.7.0, `androidx-test-ext-junit` 1.3.0 (latest stable on Google Maven; ext-junit brings `androidx.test:core` for `ActivityScenario`).

### Files
- `.github/workflows/ci.yml`: new.
- `app/src/androidTest/kotlin/io/github/markotranda/whitenoise/MainActivityLaunchTest.kt`: new.
- `app/build.gradle.kts`: runner line plus two test deps (minimal, W-0004's file).
- `gradle/libs.versions.toml`: two versions, two libraries.

### Tests
- AC "installs and launches on an Android 13 emulator": `MainActivityLaunchTest`, run by the `emulator` job. Locally: `./gradlew assembleDebugAndroidTest lint --no-configuration-cache` must compile the test APK and stay lint-clean (no emulator here).
- Red check: push once with the assertion deliberately wrong (e.g. expecting a different package name) and confirm the `emulator` job fails, then fix. Record both run URLs.
- AC "green CI run": a green run of both jobs on `w/W-0006-ci-workflow`, URL in the Result.
- Existing unit tests and lint run unchanged in the `check` job.

### Decisions
- Push triggers on all branches rather than only main and `w/**`: the title says "every push", and tags stay excluded. *convention*
- Two parallel jobs rather than one: the emulator job is the slow one, and the unit/lint result shouldn't wait for it. *convention*
- AndroidX Test (runner 1.7.0, ext-junit 1.3.0, stable releases, Apache-2.0) rather than the deprecated `android.test` runner. *convention*
- Emulator image `default` (AOSP) x86_64, API 33: free, smallest, no Google services needed. *convention*
- AVD snapshot cache, as the emulator-runner README recommends, to keep the job fast. *convention*
- Actions pinned by major version, as in W-0002: `actions/checkout@v7`, `actions/setup-java@v6`, `gradle/actions/setup-gradle@v6`, `actions/cache@v6`, `actions/upload-artifact@v7`, `reactivecircus/android-emulator-runner@v2`. *convention*
- `--no-configuration-cache` on every Gradle call (N-0013). *convention*

### Risks
- The emulator image for API 33 `default` x86_64 may need its own download each run until the AVD cache is warm; the first run is slow.
- AGP may need `android.useAndroidX=true` for AndroidX test libs; if so, add it to `gradle.properties` and say so in the Result.
- Lint's version checks might flag the test deps; if so, follow N-0013 (disable the version-check IDs) and say so.

## Result

Branch `w/W-0006-ci-workflow` (4 commits). **Green run:** https://github.com/markotranda/white-noise/actions/runs/46301594431 (both jobs, about 3.5 minutes).

- **`.github/workflows/ci.yml`:** runs on pushes to every branch (not tags, which go to `release.yml`), on pull requests and on `workflow_dispatch`. Two parallel jobs on `ubuntu-latest`, each installing `platforms;android-37.2` and `build-tools;36.0.0` and running Gradle with `--no-configuration-cache`:
  - **check:** `./gradlew testDebugUnitTest lint assembleDebug`; uploads the reports on failure.
  - **emulator:** enables KVM, caches the AVD snapshot, and uses `reactivecircus/android-emulator-runner@v2` (API 33, `default`, x86_64) to run `./gradlew connectedDebugAndroidTest`, which installs the debug APK and the test APK.
  - The Gradle cache comes from `setup-gradle` (written only from main). `permissions: contents: read`. Superseded runs on the same ref are cancelled.
- **`MainActivityLaunchTest`** (`app/src/androidTest/...`), written by a separate test agent from the Interface:
  - `launchesAndShowsScreen`: the activity reaches RESUMED, and `R.id.root` is shown, has a non-zero size and has the navy background.
  - `installedUnderAppId`: the installed package is `io.github.markotranda.whitenoise`.
- **`app/build.gradle.kts` (W-0004's file), minimal change:** `testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"` plus `androidTestImplementation` for `androidx.test:runner` 1.7.0 and `androidx.test.ext:junit` 1.3.0. Both versions are in `gradle/libs.versions.toml`. They are test-APK only; the app's runtime classpath is unchanged (NF-0003.2). Both libraries are Apache-2.0, as is the emulator runner action (NF-0005.1).

**Checks:**
- Locally: `./gradlew assembleDebugAndroidTest testDebugUnitTest lint assembleDebug --no-configuration-cache` passes, and lint stays clean with the new deps.
- **Red check:** a temporary commit set the background to black. Run https://github.com/markotranda/white-noise/actions/runs/46298317654 failed in both jobs. On the API 33 emulator, `launchesAndShowsScreen` failed with `expected:<-16117728> but was:<-16777216>`. The next commit reverted the change and gave the green run above.

**Deviations from the plan:** none. `android.useAndroidX` was not needed, and lint's version checks did not fire. The first two runs missed the AVD cache: the red run failed, and `actions/cache` saves only after a successful job. The green run saved `avd-33-default-x86_64`, so later runs skip creating the AVD.


## Merge note
Touched files outside its declared `files`: `app/build.gradle.kts` and `gradle/libs.versions.toml` (instrumented-test runner and deps, as the item allowed). Listed for the sprint review.
