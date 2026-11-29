---
id: W-0001
title: Pick the stack, audio path and test strategy, and set up a local toolchain
type: explore
status: planned
effort: medium
priority: normal
sprint: sprint-0001
covers: [Q-0001]
from_notes: []
depends_on: []
files: []
---

Answer Q-0001: which stack and audio approach keeps all-night playback lightest on battery. Also settle the test strategy and a local build toolchain that the later items can rely on.

This machine has no JDK and no Android SDK, only `adb`. Install them **under the user's home folder, without sudo** (e.g. a JDK under `~/.local/` or `~/.jdks/`, SDK command-line tools in `~/Android/Sdk`). Everything must be free and open-source (NF-0005). Targets: target SDK Android 17, min SDK Android 13 (NF-0004.1). The APK must stay ≤10 MB (NF-0006).

## Questions to answer
- **Language and UI stack:** Kotlin, plus Compose or Views. Which keeps the APK tiny and the playing screen cheap (NF-0001.3, NF-0006)?
- **Audio path:** AudioTrack (e.g. `PERFORMANCE_MODE_POWER_SAVING`, large buffers, write-blocking thread) vs AAudio/Oboe (needs the NDK). Compare battery-relevant factors: buffer size and wakeups per second, CPU per second of audio, deep-buffer/offload eligibility, complexity. Measure on the emulator where possible.
- **Generators:** cheap white, pink (e.g. Paul Kellet / Voss-McCartney) and brown (leaky integrator) generation that doesn't clip (F-0001.4), is level-matched (F-0001.3), and whose brown noise doesn't drift over 8 hours (NF-0002.3). Float or 16-bit, sample rate, mono vs stereo.
- **Background:** foreground service type `mediaPlayback` with a MediaSession. Is a wake lock needed alongside AudioTrack?
- **Test strategy:** what's unit-tested on the JVM (DSP: spectrum slope, level, no clipping, long-run stability), what needs Robolectric or instrumented tests (service, focus handling), what stays manual on the device. Name the test commands.
- **Build:** Gradle/AGP/Kotlin versions, and the exact commands to build a debug and a release APK from the command line.

## Acceptance criteria
- `## Findings` in this file gives a recommendation for each question above, with the reason and any measurements.
- Findings include the exact toolchain setup (what's installed where, environment variables), so later items and CI can reproduce it.
- Findings include a minimal project skeleton layout (Gradle files, module structure) that W-0003 can start from. Code stays in the scratch worktree; anything worth keeping becomes a `NOTE:`.

## Plan

### Approach
Answer each question with the cheapest evidence that settles it: version lookups against the live Maven/SDK repositories, a real install of the toolchain, a scratch Gradle project in the worktree (`spike/`) that builds debug and release APKs, and JVM measurements of the generators (CPU per second of audio, spectrum slope, level, peak, 8-hour brown stability). Platform behavior that can't be measured here (wakeups, deep-buffer routing, Samsung battery behavior) is answered from AOSP/Android docs and handed to W-0003 as on-device checks.

**Emulator:** this machine has no `/dev/kvm`, so an x86_64 emulator would run unaccelerated and is useless for CPU or battery measurement. No emulator measurements; the APK is checked by building only. (NF-0004.3 needs an emulator later: CI runners have KVM.)

### Questions, how each is answered, when to stop
1. **Language and UI stack.** Build the same minimal screen twice in the scratch project, once with plain platform Views (no AppCompat/Material) and once with Compose, both release-built with R8, and compare APK sizes. Reason about redraw cost (NF-0001.3) from how each redraws. Stop when both sizes are measured.
2. **Audio path.** Compare AudioTrack (`PERFORMANCE_MODE_POWER_SAVING`, `MODE_STREAM`, large buffer, blocking writes on a dedicated thread) with AAudio/Oboe on: buffer size and app wakeups per second, CPU per second of audio, deep-buffer/offload eligibility, complexity, APK size, NDK need. Evidence: AOSP/Android docs (how AAudio's non-MMAP path is implemented, which output flags power-saving tracks get) and the JVM CPU measurement from Q3. Write a minimal AudioTrack player in the skeleton so the recommended path is shown to compile against API 37. Stop when there is a recommendation with buffer/chunk sizes.
3. **Generators.** Implement white (uniform from a 64-bit xorshift PRNG, so no repetition within 8 h), pink (Paul Kellet's refined filter) and brown (leaky integrator plus DC blocker) in pure Kotlin, float, stereo-decorrelated, at the device's native rate (48 kHz assumed). JVM tests check: octave-band slope (0, -3, -6 dB/oct within tolerance), level-matched gains, peak < 1.0 over long runs, brown RMS/DC stable over a simulated 8 h. A micro-benchmark gives ns per frame. Stop when tests pass and gains/headroom are fixed.
4. **Background.** Foreground service type `mediaPlayback` + MediaSession: platform `android.media.session.MediaSession` + `Notification.MediaStyle` vs AndroidX Media3. Wake lock: check whether AudioFlinger holds a wake lock for active tracks, and what the countdown needs. Stop at a recommendation plus the manifest/permission list; the on-device proof is W-0003's (Q-0002).
5. **Test strategy.** Decide the split JVM unit / Robolectric / instrumented / manual, and name the commands; prove the JVM tier runs (`./gradlew testDebugUnitTest`). Check Robolectric's support for SDK 37.
6. **Build.** Install a JDK and the Android SDK under `~`, pick current stable Gradle/AGP/Kotlin, build `assembleDebug` and `assembleRelease` from the command line, record sizes and exact commands, including how a release build gets signed (a local throwaway key; real signing is W-0002's).

### Additions from the plan review
- Toolchain findings record download URLs with checksums, the exact SDK package list (platform + build-tools, which W-0002 needs for `apksigner`), license handling, `JAVA_HOME`/`ANDROID_HOME`/`PATH`, and the Gradle wrapper version with its distribution checksum.
- The skeleton reads `versionName`/`versionCode` from Gradle properties (DL-0001 takes the version from the tag) and the release signing config from environment variables, failing when they are missing (DL-0002.3). Permissions are checked with `aapt2 dump permissions` (NF-0003).
- Mono vs stereo is answered with the benchmark's cost difference; the sample rate is the device's native rate, read from `AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE`, to avoid the mixer's resampler.
- W-0003 handover: underrun detection (`getUnderrunCount()`, write return codes), focus logging (`setWillPauseWhenDucked(true)`, so the app sees every duck rather than the system ducking silently), and a `dumpsys power` / `dumpsys audio` check while playing and paused.
- Robolectric's SDK 37 support is checked, with a fallback named.

### Files
Scratch only (worktree, discarded): `spike/` (settings.gradle.kts, build.gradle.kts, gradle/libs.versions.toml, gradle wrapper, `app/` module with a Views screen, a generator package with JVM tests, a minimal AudioTrack player; a `compose/` variant module for the size comparison). Outside the repo: JDK and Android SDK under `~` (recorded in Findings). Item file: this Plan and `## Findings`.

### Tests
JVM unit tests in the scratch project for the generators (slope, level match, no clipping, brown 8-h stability) and a benchmark. They serve the findings, not the code base; the test approach becomes a NOTE for the build items.

### Decisions
- JDK: Temurin 21 LTS (AGP needs 17+; 21 is the standard `setup-java` choice for CI). *convention*
- Install locations: JDK in `~/.local/opt/`, SDK in `~/Android/Sdk` (as the item suggests); reuse the existing `~/.local/opt/platform-tools` adb, no second copy. *convention*
- Versions: latest stable Gradle, AGP and Kotlin at the time of the build. *convention*
- Scratch applicationId: `io.github.markotranda.whitenoise` (from the GitHub owner). The final ID is fixed at the first release and is only recommended here. *convention, flagged in Findings*
- Level matching metric: A-weighted RMS (a simple, standard proxy for perceived loudness), with the gains recorded and flagged for the ear check in W-0003. *convention*
- No-clipping: headroom set from each generator's computed worst-case peak, so that a crossfade (sum of two types, F-0002) at 100% stays below 1.0; also tested empirically. *convention*
- Brown state precision: float vs double compared in the 8-h test, then decided. The 8-h test runs only on request (a system property), not in the default test task. Slopes are checked between about 50 Hz and 10 kHz with a +/-1 dB/oct tolerance. *convention*
- Benchmark numbers are x86 JVM, relative only; the phone's figure comes from W-0003. *convention*
- Recommendations are findings for the sprint review, not decisions the build items must follow silently; anything a build item needs fixed becomes a NOTE.

### Risks
- No KVM: no emulator measurements; battery/wakeup numbers come from W-0003 on the phone.
- 7 GB RAM: Gradle + Kotlin daemons may need a capped heap (`org.gradle.jvmargs`).
- Brand-new API 37 / AGP 9.x combinations may have rough edges; record any workaround.
