---
id: W-0006
title: CI on every push, with unit tests, lint and an Android 13 emulator smoke test
type: build
status: todo
effort: low
priority: normal
sprint: sprint-0002
covers: [NF-0004.3]
from_notes: []
depends_on: [W-0004]
files: [.github/workflows/ci.yml, app/src/androidTest/]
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
