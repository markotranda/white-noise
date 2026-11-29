---
id: W-0001
title: Pick the stack, audio path and test strategy, and set up a local toolchain
type: explore
status: done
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
- Level matching metric: A-weighted RMS (a simple, standard proxy for perceived loudness), with the gains recorded and flagged for the ear check in W-0003. *convention*. **Changed during the build:** to match brown under A-weighting, its RMS had to be about -2 dBFS, so it would clip. Switched to ITU-R BS.1770 K-weighting, the LUFS standard (see Findings §3).
- No-clipping: headroom set from each generator's computed worst-case peak, so that a crossfade (sum of two types, F-0002) at 100% stays below 1.0; also tested empirically. *convention*. **Changed during the build:** the computed bounds are uselessly loose (about 69x for pink). Headroom is set empirically from 8-hour runs, and the crossfade must be linear (Findings §3).
- Brown generator: the planned DC blocker was dropped; the leak alone keeps it stable (Findings §3).
- Brown state precision: float vs double compared in the 8-h test, then decided. The 8-h test runs only on request (a system property), not in the default test task. Slopes are checked between about 50 Hz and 10 kHz with a +/-1 dB/oct tolerance. *convention*
- Benchmark numbers are x86 JVM, relative only; the phone's figure comes from W-0003. *convention*
- Recommendations are findings for the sprint review, not decisions the build items must follow silently; anything a build item needs fixed becomes a NOTE.

### Risks
- No KVM: no emulator measurements; battery/wakeup numbers come from W-0003 on the phone.
- 7 GB RAM: Gradle + Kotlin daemons may need a capped heap (`org.gradle.jvmargs`).
- Brand-new API 37 / AGP 9.x combinations may have rough edges; record any workaround.

## Findings

All numbers come from the scratch project in the worktree (`spike/`, committed on branch `worktree-agent-ae03fa6960774fd8e` as `9095a3e`; discarded with the worktree). Nothing ran on a device or emulator. This machine has no `/dev/kvm`, so there are no runtime measurements on Android. The S24 FE checks belong to W-0003.

### 1. Language and UI stack: Kotlin + plain platform Views (no AppCompat, Material or Compose)
- **Measured:** the same minimal screen (label, button, slider), release-built with R8 and resource shrinking:
  - **Views:** **31 KB** APK. That includes a foreground service, a MediaSession and the generator code. No library dependencies at all.
  - **Compose + Material3** (BOM 2026.11.01): **1.46 MB**.
- Both fit NF-0006 easily. Views win on size and have zero dependencies, so NF-0003.2 is trivially true. A View redraws only when it's invalidated, so updating one TextView once per second (once per minute outside the last minute) meets NF-0001.3 with nothing else redrawing. Compose could match that, but it costs about 1.4 MB and pulls in AndroidX for one screen.
- **Note:** current AndroidX (Compose foundation 1.13) needs **compileSdk 37.1 or later**. `checkReleaseAarMetadata` fails at android-37.0. The skeleton uses `compileSdk { version = release(37) { minorApiLevel = 2 } }` (android-37.2), with `targetSdk = 37` and `minSdk = 33`.
- **Edge-to-edge** is enforced from targetSdk 35. The Views screen must handle window insets itself (`setOnApplyWindowInsetsListener`).

### 2. Audio path: AudioTrack, not AAudio/Oboe
**Recommendation:** `AudioTrack` with:
- `MODE_STREAM` and `PERFORMANCE_MODE_POWER_SAVING`
- `USAGE_MEDIA` / `CONTENT_TYPE_MUSIC`
- `ENCODING_PCM_FLOAT`, stereo, at the device's native rate: `AudioManager.getProperty(PROPERTY_OUTPUT_SAMPLE_RATE)`, which avoids the mixer's resampler; 48 kHz is the fallback
- a requested buffer of about 1 s (`rate * 2 ch * 4 B`), filled in **250 ms chunks** with `WRITE_BLOCKING` from one `THREAD_PRIORITY_AUDIO` thread, which means about **4 app wakeups per second**
- priming one chunk before `play()`.

Reasons:
- **AAudio gives nothing for power saving.** AAudio uses MMAP only for `PERFORMANCE_MODE_LOW_LATENCY`. Its power-saving and "none" modes run on the legacy path, which libaaudio implements *on top of AudioTrack*. So AAudio/Oboe in power-saving mode is the same pipeline, plus the NDK, JNI and a native `.so` for each ABI (Oboe adds tens to hundreds of KB). Low-latency/MMAP is the opposite of what we want: small bursts and frequent wakeups.
- **Deep buffer / offload:** a media-usage track without the FAST flag goes to the device's deep-buffer output. That lets the application processor sleep between HAL periods, which is where most of the battery cost sits (audioserver, HAL, DSP), not in our code. PCM *offload* (the DSP plays from a large buffer while the AP sleeps for longer) exists on some devices: check with `AudioManager.isOffloadedPlaybackSupported(format, attrs)`. **W-0003 should log this on the S24 FE**, along with `AudioTrack.getBufferCapacityInFrames()` and `isOffloadedPlayback`. Offload would be a later optimisation, and only worth it if the battery numbers call for it.
- **CPU per second of audio:** measured on the JVM, x86_64 laptop, JIT warmed, stereo, so treat these as relative only:

  | Noise | ns per stereo frame | Share of one core |
  |---|---|---|
  | White | 6.4 | 0.031% |
  | Brown | 14.9 | 0.072% |
  | Pink | 18.9 | 0.091% |

  Even several times slower on the phone's cores, generation is far below 1% of one core. W-0003 can read `dumpsys cpuinfo` / `top` on the phone for the real figure.
- **Underrun detection** for the W-0003 log:
  - `AudioTrack.getUnderrunCount()`, polled once per chunk, logging any increase
  - negative `write()` return codes (`ERROR_DEAD_OBJECT`: re-create the track)
  - `AudioTrack.OnRoutingChangedListener`.

### 3. Generators
All three generators are pure Kotlin with float samples, using a **xorshift64\*** PRNG. Its period is 2^64, so there is no repetition: a 32-bit PRNG at 96 k samples/s would repeat after 12.4 h, too close to 8 h. Uniform white is in [-1, 1). Stereo comes from two generators with different seeds, decorrelated.

| Type | Algorithm | Measured slope, 50 Hz to 12.8 kHz | Gain for -24 dB(K) | RMS | Peak over 8 h |
|---|---|---|---|---|---|
| White | uniform PRNG | -0.01 dB/oct | 0.070363 | -27.8 dBFS | -23.1 dBFS (bounded by the gain) |
| Pink | Paul Kellet "refined" 7-pole filter (44.1 kHz coefficients, still accurate at 48 kHz) | -3.02 dB/oct | 0.034396 | -24.4 dBFS | -9.6 dBFS |
| Brown | leaky integrator, corner **20 Hz** (`y = a*y + (1-a)*w`, `a = exp(-2π·20/fs)`) | -5.93 dB/oct | 5.98445 | -18.1 dBFS | **-2.7 dBFS** |

- **Level matching (F-0001.3):** matched by **K-weighted level** (ITU-R BS.1770, the LUFS weighting). All three land within 0.2 dB of the target. A-weighting doesn't work here: to match brown it needs an RMS of about -2 dBFS, which clips. A-weighted levels at these gains differ by up to 4 dB (white -30.5, pink -28.5, brown -32.8 dBA), so **the ear check in W-0003 should judge whether the three sound equally loud.** If they don't, retune the gains. That's cheap: three constants.
- **No clipping (F-0001.4):** brown sets the ceiling, and its 8-hour peak is -2.7 dBFS. The worst-case peaks you can compute analytically are useless: the Kellet bound is about 69x the input, because a filter's analytic bound assumes a sustained full-scale input that never happens. So headroom is set empirically from 8-hour runs, with a -1 dBFS margin, and a hard clamp in the final mix would be a safety net that never fires. The F-0002.2 **crossfade must be linear** (gains a and 1-a). A linear crossfade can never exceed the larger of the two peaks, but an equal-power crossfade could reach 1.41x, i.e. +0.3 dBFS for brown, which clips.
- **Loudness ceiling:** the maximum output is about -24 LUFS-equivalent, roughly 10 dB below loudness-normalised music. **W-0003 should check that full media volume is loud enough.** If it isn't: raise the brown corner to 30-40 Hz (less inaudible sub-bass, more headroom), then raise the target.
- **Brown drift (NF-0002.3):** simulated 8 h, RMS per hour from -18.07 to -18.05 dB (a 0.02 dB spread), DC per hour under 0.0005. Float and double state gave identical results, so **float is fine**. The leak makes the integrator unconditionally stable, so no separate DC blocker is needed.
- **Mono vs stereo:** stereo costs twice the generation, which is negligible in absolute terms (above). It sounds wider and more natural on headphones and on the S24's stereo speakers. Recommend **stereo**; switching to mono is a one-line change.
- **Float vs 16-bit:** float. AudioFlinger mixes in float anyway, and float avoids quantisation at a 1% set volume.

### 4. Background playback
- **Service:** `Service` started with `startForegroundService`, which calls `startForeground(id, notification, FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)`. Manifest: `android:foregroundServiceType="mediaPlayback"`. Permissions: `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `POST_NOTIFICATIONS`, `WAKE_LOCK`. The release APK's `aapt2 dump permissions` lists exactly these four, with no INTERNET (NF-0003.1 and NF-0003.3 hold).
- **Session and notification:** the platform `android.media.session.MediaSession` with `Notification.MediaStyle().setMediaSession(token)` and `PlaybackState` actions `ACTION_PLAY_PAUSE`. These are **platform APIs, no AndroidX/Media3.** Media3's `MediaSessionService` would add about 1 MB+ and a Player abstraction this app doesn't need. Compiled in the skeleton; not yet run.
- **Audio focus:** request `AUDIOFOCUS_GAIN` with **`setWillPauseWhenDucked(true)`**. Without it, on targetSdk 31+ the system ducks the app by itself and the app never sees the duck: F-0010 needs the app's own duck factor, and W-0003's log needs to see every event.
- **Wake lock:** while a track is active, AudioFlinger's playback thread holds its own wake lock, attributed to the client app. The CPU therefore stays up for non-offloaded playback even without one in the app.
  - Media3 still recommends a local wake lock (`WAKE_MODE_LOCAL`) for background playback.
  - **Recommendation:** hold a `PARTIAL_WAKE_LOCK` only while playing, and release it on pause (NF-0001.2). That costs almost nothing beside AudioFlinger's own lock, and it protects the generator thread and the countdown.
  - **Caveat:** if offload is ever used, an app wake lock defeats it.
  - **W-0003:** check with `adb shell dumpsys power | grep -i wake` while playing with the screen off (expect the app's lock and the `AudioMix` lock), and again while paused (expect nothing). Check `dumpsys audio` for no open stream when paused. Optionally give the spike a "no wake lock" toggle, to compare a second night.
- **Countdown:** derive it from `SystemClock.elapsedRealtime()`, checked in the audio thread (which is awake every 250 ms anyway). No AlarmManager is needed while playing.

### 5. Test strategy
| Tier | What | Command |
|---|---|---|
| JVM unit (JUnit 4.13.2) | DSP: slope (octave-band least squares on a Welch PSD), K-weighted level match within 1 dB, peak below -1 dBFS, benchmark. A **pure-Kotlin playback state machine** with an injected clock and a fake audio sink: play/pause, fades, duck factor, timer, the I-0002 event table, call-interrupted. Most of the F-0003 to F-0012 logic belongs here. | `./gradlew testDebugUnitTest` |
| JVM slow | 8-h peak and brown stability (about 75 s on this machine) | `./gradlew testDebugUnitTest -Pslow=true` |
| Robolectric 4.18.1 | Service, focus wiring, notification, settings store (D-0001). **Verified: runs at `@Config(sdk = [37])`**, builds the activity and drives `AudioManager` focus through `ShadowAudioManager`. Needs `unitTests.isIncludeAndroidResources = true`. Fallback if a later SDK isn't supported yet: `@Config(sdk = [36])`. | same command |
| Instrumented | Only an install-and-play smoke test on an Android 13 emulator (NF-0004.3). Needs KVM, so CI only, not this machine. | `./gradlew connectedDebugAndroidTest` |
| Static checks (CI) | Permissions (NF-0003.1); signer (DL-0002.2); APK size ≤10 MB (NF-0006); lint (not tried here) | `aapt2 dump permissions <apk>`, `apksigner verify --print-certs <apk>`, `stat -c %s <apk>`, `./gradlew lint` |
| Manual, S24 FE | Audibility, 10-min listening, alarm, calls, Bluetooth disconnect, 8-h battery, TalkBack | W-0003 / feature checklists |

The test helpers' K-weighting coefficients are for 48 kHz only.

### 6. Toolchain, as installed (no sudo; nothing written to shell profiles)
| What | Version | Where | Source and checksum |
|---|---|---|---|
| JDK | Temurin 21.0.13.1+2 | `~/.local/opt/jdk-21.0.13.1+2`, symlink `~/.local/opt/jdk-21` | `https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.13.1%2B2/OpenJDK21U-jdk_x64_linux_hotspot_21.0.13.1_2.tar.gz`, sha256 `bb8a93f9ae6e7a693b2b721e85dbeff26ae1a77447985a8d7afcdd9c7cf6222e` |
| SDK cmdline-tools | `latest`, Android CLI 1.1.16919734 | `~/Android/Sdk/cmdline-tools/latest` | `https://dl.google.com/android/repository/commandlinetools-linux-16111833_latest.zip`, sha1 `e025545c62a8e64c7559119566a569fb1dec5f60` |
| SDK platforms | android-37.2 (used), android-37.0 (unused, can be removed) | `~/Android/Sdk/platforms` | `android sdk install platforms/android-37.2` |
| Build tools | 36.0.0 (AGP 9.5's default, auto-installed by AGP on the first build); 37.0.0 (newest `apksigner`/`aapt2`, installed by hand) | `~/Android/Sdk/build-tools` | `android sdk install build-tools/37.0.0` |
| platform-tools | latest | `~/Android/Sdk/platform-tools` | Auto-installed by AGP. The user's own adb in `~/.local/opt/platform-tools` stays first on PATH. |
| Gradle | 9.9.3, through the wrapper | `~/.gradle/wrapper/dists` | `distributionSha256Sum=4f2135b741f272acc88c168a52202a0a63fceee0cd61ee753da79694cd2b1e4b` in `gradle-wrapper.properties` |

Disk use: SDK 825 MB, JDK 346 MB, `~/.gradle` 1.6 GB (includes Compose and Robolectric).

- **Changed cmdline-tools:** the new cmdline-tools ship an `android` CLI (`android sdk install|list|update`). `sdkmanager` still works but is deprecated and delegates to it, and `--licenses` is "no longer needed".
- **Package syntax:** the new CLI writes `platforms/android-37.2`. The old `sdkmanager` (e.g. on GitHub runners) writes `platforms;android-37.2`.

Environment for a shell, or CI's equivalent:
```sh
export JAVA_HOME=$HOME/.local/opt/jdk-21
export ANDROID_HOME=$HOME/Android/Sdk
export PATH=$JAVA_HOME/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/build-tools/37.0.0:$PATH
```
`ANDROID_HOME` is used instead of `local.properties` (which is gitignored). CI on `ubuntu-latest` needs:
- `actions/setup-java` with temurin 21
- the runner's preinstalled SDK, plus `sdkmanager "platforms;android-37.2" "build-tools;36.0.0"` (AGP otherwise downloads missing packages itself)
- for NF-0004.3, an emulator job (the runners have KVM).

**Memory:** this laptop has 7 GB RAM. With a 2 GB Gradle heap plus a separate Kotlin daemon, the first Robolectric run was OOM-killed (exit 137). The skeleton therefore uses `org.gradle.jvmargs=-Xmx1536m` and `kotlin.compiler.execution.strategy=in-process`; test JVM `maxHeapSize = "1g"`.

### 7. Build: versions and commands
- **Versions:**
  - AGP **9.5.3** (latest stable)
  - Kotlin **2.4.21**: AGP 9 has built-in Kotlin, so there is **no `org.jetbrains.kotlin.android` plugin**. The version is pinned with `buildscript { dependencies { classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.21") } }`.
  - Gradle **9.9.3**, JDK 21, Java/Kotlin target 17.
- **Debug:** `./gradlew assembleDebug`, giving `app/build/outputs/apk/debug/app-debug.apk` (2.7 MB, unminified).
- **Release:**
  ```sh
  WN_KEYSTORE_FILE=/path/key.jks WN_KEYSTORE_PASSWORD=... WN_KEY_ALIAS=... WN_KEY_PASSWORD=... \
    ./gradlew assembleRelease -PversionName=1.2.3 -PversionCode=10203
  ```
  This gives `app/build/outputs/apk/release/app-release.apk` (31 KB). R8 and resource shrinking are on, and the APK is v2-signed. Checked with `aapt2 dump badging` (versionName 0.0.1 / versionCode 1 from the properties, minSdk 33, targetSdk 37) and `apksigner verify --print-certs`, using a throwaway key in the scratchpad.
- **Missing signing:** with the env vars missing, `assembleRelease` **fails** in AGP's `validateSigningRelease` ("Keystore file not set for signing config release"). No unsigned or debug-signed release APK is produced, which covers DL-0002.3 without custom code.
- **Tests:** `./gradlew testDebugUnitTest`, plus `-Pslow=true` for the 8-h tests.

### 8. Skeleton layout for W-0003
```
settings.gradle.kts          google() + mavenCentral(), FAIL_ON_PROJECT_REPOS, include(":app")
build.gradle.kts             buildscript classpath kotlin-gradle-plugin (pins Kotlin); plugins { android.application apply false }
gradle.properties            -Xmx1536m, kotlin in-process, caching, configuration-cache
gradle/libs.versions.toml    agp 9.5.3, kotlin 2.4.21, junit 4.13.2, robolectric 4.18.1
gradle/wrapper/*             Gradle 9.9.3 + distributionSha256Sum
.gitignore                   .gradle/ .kotlin/ build/ local.properties *.jks
app/build.gradle.kts         namespace/applicationId io.github.markotranda.whitenoise; compileSdk 37.2, min 33, target 37;
                             versionName/versionCode from -P properties; release signingConfig from WN_* env vars;
                             minify + shrinkResources; JVM 17; unit tests: includeAndroidResources, -Pslow passthrough
app/src/main/AndroidManifest.xml   4 permissions, allowBackup=false, portrait, singleTask activity, mediaPlayback service
app/src/main/kotlin/.../dsp/Noise.kt     NoiseType, Rng, White/Pink/Brown, Levels (gains), StereoNoise (no Android imports)
app/src/main/kotlin/.../NoisePlayer.kt   AudioTrack path from section 2
app/src/main/kotlin/.../PlaybackService.kt  foreground service + platform MediaSession + focus + wake lock
app/src/main/kotlin/.../MainActivity.kt  plain Views
app/src/test/kotlin/.../dsp/{Analysis,NoiseTest}.kt  FFT/PSD/K- and A-weighting helpers and DSP tests
```
The source is on the worktree branch named above, if the orchestrator keeps it. Otherwise everything W-0003 needs is described above. The spike's code compiles and its unit tests pass, but **it has never run on a device**: playback, focus and the notification are untested at runtime.

**applicationId:** `io.github.markotranda.whitenoise` is a recommendation. It becomes permanent at the first release (DL-0003.2 updates depend on it). The spike could use the suffix `.spike`, so it never collides with the real app.
