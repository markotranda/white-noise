---
id: W-0003
title: Noise spike APK for on-phone checks, published as a CI pre-release
type: prototype
status: done
effort: medium
priority: normal
sprint: sprint-0001
covers: [Q-0002, Q-0003, Q-0005]
from_notes: []
depends_on: [W-0001, W-0002]
files: [spike/app/src/main/kotlin/io/github/markotranda/whitenoise/EventLog.kt, spike/app/src/main/kotlin/io/github/markotranda/whitenoise/FocusPolicy.kt, spike/app/src/main/kotlin/io/github/markotranda/whitenoise/NoisePlayer.kt, spike/app/src/main/kotlin/io/github/markotranda/whitenoise/PlaybackService.kt, spike/app/src/main/kotlin/io/github/markotranda/whitenoise/MainActivity.kt, spike/app/src/main/kotlin/io/github/markotranda/whitenoise/SpikeApp.kt, spike/app/src/main/AndroidManifest.xml, spike/app/build.gradle.kts, spike/build.gradle.kts, spike/gradle/libs.versions.toml, .github/workflows/release.yml]
---

A throwaway app the user installs on the Samsung Galaxy S24 FE (Android 17 / One UI) to answer the questions that only the device can answer. Build it with the stack, audio path and generators from W-0001's findings, and sign it the way W-0002's findings describe. It lives on `proto/W-0003-noise-spike` and is never merged.

## What the spike does
- Plays white, pink or brown noise, generated in real time, from a foreground service of type `mediaPlayback`, with a MediaSession and a media notification that has a play/pause control.
- Has a minimal screen: type buttons, play/pause, and an **on-screen event log** (kept across screen-off). The log records with timestamps every audio-focus change (with its type, e.g. `AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK`), playback start and stop, service start and stop, and any audio underrun or stream error. The user must be able to read what the alarm requested without adb.
- On focus loss, ducks or pauses as the log shows, so the alarm behavior can be judged.
- Asks for notification permission at start, so the user can deny it and see whether the media notification still appears.

## Publishing
Push a `spike-v0.0.1` tag (from the proto branch) to `markotranda/white-noise`. A workflow builds the signed APK and creates a **pre-release** with the APK attached. Report the release URL in `DONE:`.

## Demo checks (the user runs these on the S24 FE; the feedback goes in `## Feedback` at the sprint review)
1. **Q-0002:** an 8-hour run with the screen off, battery setting at its default. Does it play all night? Any gaps in the event log? Battery % for the app in battery settings.
2. **Q-0003:** a Samsung Clock alarm during playback. Is it clearly audible over the ducked noise? Which focus change did the log show?
3. **Q-0005:** with notification permission denied, does the media notification or lock-screen control still appear?

## Acceptance criteria
- The pre-release exists with a signed APK that installs on Android 13+.
- `DONE:` lists the release URL and the demo checks above in a form the user can follow on the phone.

## Plan

### Approach
Start from W-0002's scratch branch, which already holds W-0001's `spike/` Gradle project with W-0002's contract changes (blank `WN_*` = missing, `-PappIdSuffix`) and the tested `release.yml` (`PROJECT_DIR: spike`). Branch `proto/W-0003-noise-spike` is cut from `main` and gets `spike/` and `.github/workflows/release.yml` copied from `explore/W-0002-ci`. Never merged.

On top of that skeleton the spike adds: a real playback service (play/pause/stop, type switch, focus handling with app-side ducking), a persistent on-screen event log, the diagnostics N-0003 asks for, a notification-permission request, and a wake-lock toggle. All platform APIs, no AndroidX, so the APK stays tiny and the manifest keeps W-0001's four permissions.

**Event log.** A pure-Kotlin `EventLog` (no Android imports, unit-tested) appends timestamped lines to a text file in `filesDir` and flushes each line, so the log survives screen-off, the activity being destroyed **and the process being killed overnight**: a kill shows up as a gap followed by a new `process start` entry, plus the platform's own exit reason (`ActivityManager.getHistoricalProcessExitReasons`), logged at the next start. A heartbeat line every 10 minutes while playing (battery % from `BatteryManager.BATTERY_PROPERTY_CAPACITY`, underruns, frames written, write errors), driven by `elapsedRealtime` checks in the render thread (awake every 250 ms anyway, unlike a Handler under Doze), makes gaps visible. The audio thread never writes the file itself: the app's log calls go to a single-thread executor. The file is trimmed to the last 3000 lines at process start. The screen shows the log (newest at the bottom, auto-scrolled) and refreshes live while visible; it has **Copy log** (clipboard) and **Clear log** buttons so the user can paste it into feedback.

**Playback.** `NoisePlayer` keeps W-0001's AudioTrack path (float, stereo, native rate, POWER_SAVING, ~1 s buffer, 250 ms blocking writes) and adds: type switch while playing (swaps the generator at the next chunk), a duck gain applied in the render loop, pause/resume of the same track, underrun polling per chunk (every increase logged), negative `write()` codes logged and the track re-created once on `ERROR_DEAD_OBJECT` (stop and log if that fails), and a routing-change listener. Output gain is fixed at 1.0 of the K-matched level (no in-app volume), so the ear checks judge the real ceiling against the phone's media volume.

**Service and focus.** `PlaybackService` (foreground, type `mediaPlayback`) owns the player, a platform `MediaSession` (metadata title "White Noise spike - Pink", actions play/pause/stop) and a `Notification.MediaStyle` notification with a Play/Pause action and a Stop action. Focus: `AUDIOFOCUS_GAIN` with `setWillPauseWhenDucked(true)`, so every duck reaches the app. Policy, following I-0002: `LOSS_TRANSIENT_CAN_DUCK` → duck to 0.2 (-14 dB); `LOSS_TRANSIENT` → duck to 0.2 **unless a call is active** (`AudioManager.mode` is `MODE_IN_CALL`, `MODE_IN_COMMUNICATION`, `MODE_RINGTONE` or `MODE_CALL_SCREENING`), then pause and keep focus; `GAIN` → restore full level, and resume if paused by focus; `LOSS` → pause and abandon focus (no auto-resume). `AUDIO_BECOMING_NOISY` → pause. A user pause abandons focus (I-0002). The policy is a pure function (`FocusPolicy`), unit-tested. Every focus change is logged with `AudioManager.mode`; an `AudioPlaybackCallback` logs the set of active playback usages (e.g. `ALARM`, `VOICE_COMMUNICATION`) whenever it changes, so the log shows what the alarm or call actually played; focus request results are logged.

**Foreground rules.** `onStartCommand` calls `startForeground(...)` first for **every** action (the activity and the notification start the service with `startForegroundService`/`PendingIntent.getForegroundService`), then acts; if there's nothing to play (focus refused, Stop) it stops the foreground state and `stopSelf()`s, so no `ForegroundServiceDidNotStartInTimeException`. `START_NOT_STICKY`: after a kill there's no restart, which is intended (the log shows the kill). While paused the service stays foreground (notification shows Play), the wake lock is released and the render thread waits on a condition instead of writing; Stop ends the service and removes the notification. The wake lock is `setReferenceCounted(false)` and released only if held.

**Session and notification.** `MediaSession.Callback.onPlay/onPause/onStop` route to the same code as the intents (shade and lock-screen controls on Android 13+ are built from `PlaybackState` actions and call the session, not the notification actions). `PlaybackState` actions `PLAY|PAUSE|PLAY_PAUSE|STOP`, state `PLAYING`/`PAUSED` updated on every change, metadata title set. Notification actions use explicit intents, `FLAG_IMMUTABLE` and distinct request codes. Screen on/off, becoming-noisy and the receivers are registered at runtime in the service with `RECEIVER_NOT_EXPORTED` and unregistered in `onDestroy`.

**Q-0005 evidence.** After every `startForeground` the log records `areNotificationsEnabled()` and whether `getActiveNotifications()` contains the playback notification. The permission is requested on the **first play** (I-0001), and playback starts without waiting; the result is logged.

**Q-0002 evidence.** Exit reasons from `getHistoricalProcessExitReasons` newer than the last-seen timestamp (stored in SharedPreferences) are logged at process start (reason, sub-reason, importance, description, time). Each play start also logs `ActivityManager.isBackgroundRestricted()` (One UI's "Restricted" battery setting).

**Diagnostics logged at each play start:** sample rate, `isOffloadedPlaybackSupported(format, attrs)`, requested buffer and `bufferCapacityInFrames`, actual performance mode, routed output device type, wake lock on/off, notification permission state, `isIgnoringBatteryOptimizations`, app standby bucket, battery %, app version and package.

**Activity.** Plain Views: header (package + version), status line (state, type, underruns), buttons White / Pink / Brown, Play/Pause, Stop, a "Wake lock while playing" switch (default on, stored in SharedPreferences, takes effect at next play), the log view, Copy log, Clear log. Handles window insets (edge-to-edge, targetSdk 37). On the first Play tap it requests `POST_NOTIFICATIONS` (once, I-0001) and starts playback at the same time; the result is logged and the status shows granted/denied.

**Publishing.** The workflow is used as tested, with one addition: the verify step fails if the APK requests `android.permission.INTERNET` or `ACCESS_NETWORK_STATE` (NF-0003.1). Build locally first (unit tests, `assembleRelease` with a throwaway key in the scratchpad, `aapt2 dump permissions`), then push the branch, then `git push origin spike-v0.0.1` on its own. Verify by downloading the APK from the release: `apksigner verify --print-certs` digest = `b9dea39e…1ad907`, `aapt2 dump badging` (package `io.github.markotranda.whitenoise.spike`, 0.0.1 / 1, minSdk 33), no INTERNET.

**Left out:** timer, fades, settings screen, crossfade, volume slider, icons, Robolectric/instrumented tests, offload playback (only its support is logged), any brown-corner variant.

### Interface
- `dsp/` unchanged from W-0001 (`NoiseType`, `StereoNoise`, `Levels`).
- `EventLog(file: java.io.File, clock: () -> Long = System::currentTimeMillis, zone: java.time.ZoneId = ZoneId.systemDefault(), maxLines: Int = 3000)`, all methods `@Synchronized`, synchronous:
  - `fun add(message: String)`: appends `yyyy-MM-dd HH:mm:ss.SSS  message` (time in `zone`), creating parent folders, and flushes; then calls listeners on the caller's thread with the formatted line. Never throws (I/O errors swallowed).
  - `fun lines(): List<String>` (empty if the file is missing); `fun text(): String` (lines joined by `\n`); `fun clear()` empties the file (it stays, zero length); `fun trim()` rewrites the file with the last `maxLines` lines.
  - `fun addListener(l: (String) -> Unit)` / `fun removeListener(l: (String) -> Unit)`.
  - A new instance on the same file sees the earlier lines (persistence).
  - The app wraps it: `SpikeApp.log(msg)` submits `add` to a single-thread executor; the activity posts listener calls to the main thread.
- `FocusPolicy.decide(change: Int, inCall: Boolean): FocusAction`, with `FocusAction` = `Duck(gain = 0.2f)`, `Pause(transient: Boolean)`, `Restore`, `Ignore`:
  - `-3` (CAN_DUCK) → `Duck(0.2f)` regardless of `inCall`; `-2` (TRANSIENT) → `Pause(true)` if `inCall`, else `Duck(0.2f)`; `-1` (LOSS) → `Pause(false)`; `1` (GAIN) → `Restore`; anything else → `Ignore`.
  - `FocusPolicy.isCallMode(mode: Int): Boolean`: true for 2 (`MODE_IN_CALL`), 3 (`MODE_IN_COMMUNICATION`), 1 (`MODE_RINGTONE`), 4 (`MODE_CALL_SCREENING`).
  - `FocusPolicy.name(change: Int): String` → `AUDIOFOCUS_GAIN`, `AUDIOFOCUS_LOSS`, `AUDIOFOCUS_LOSS_TRANSIENT`, `AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK`, else `UNKNOWN(<n>)`. Integer values, so it runs on the JVM.
- `NoisePlayer(context, log: (String) -> Unit)` (untested, Android): `start(type): Boolean`, `setType(type)`, `setDuck(gain)`, `pause()`, `resume()`, `stop()`, `isPaused`, `underruns()`. One render thread; pause makes it wait on a lock condition; stop is safe during a write. It logs diagnostics, underruns, write errors, routing changes and the heartbeat itself through `log`.
- Service intent actions: `PLAY` (extra `type`), `PAUSE`, `TOGGLE`, `STOP`, `TYPE` (extra `type`), prefixed with the package.
- Gradle/CI contract unchanged from W-0002 §5/§6.

### Files
- `spike/app/src/main/kotlin/io/github/markotranda/whitenoise/{EventLog,FocusPolicy}.kt`: new, pure Kotlin
- `…/NoisePlayer.kt`, `…/PlaybackService.kt`, `…/MainActivity.kt`: rewritten as above
- `…/SpikeApp.kt`: new `Application` (process-start entry, exit reasons, log trim)
- `spike/app/src/main/AndroidManifest.xml`: application class, label "White Noise spike"
- `spike/app/src/test/kotlin/io/github/markotranda/whitenoise/{EventLogTest,FocusPolicyTest}.kt`: new
- `spike/app/src/test/kotlin/…/RobolectricProbeTest.kt` and the Robolectric dependency: removed (W-0001 probe only)
- `spike/app/build.gradle.kts`, `spike/build.gradle.kts`, `spike/gradle/libs.versions.toml`: drop Robolectric and the unused Compose plugin/libraries
- `spike/gradle.properties`: N-0002 memory settings (already present; kept)
- `.github/workflows/release.yml`: from W-0002, plus the no-INTERNET check

### Tests
- `EventLogTest`: line format with a fixed clock; persistence across instances; `trim` keeps the last N; `clear`; listener called.
- `FocusPolicyTest`: each focus constant, in and out of a call, maps to the action above; call modes; names.
- Existing DSP tests (`NoiseTest`) still pass.
- Build checks (not unit tests): `./gradlew testDebugUnitTest assembleRelease` locally; `aapt2 dump permissions` lists exactly the four permissions; CI's signer/version/permission checks; the downloaded APK checked again locally.
- On-device behavior is the user's demo checks (no emulator here).

### How the user runs it
Download `white-noise-spike-0.0.1.apk` from the pre-release on the phone, install it (allow installs from the browser), and follow the numbered demo checks in `DONE:` (install, overnight run, alarm, notification permission denied, ear checks, reading the log). adb commands are given as optional extras.

### Decisions
- Base on `explore/W-0002-ci`'s `spike/` and workflow; the project stays in `spike/` (`PROJECT_DIR: spike`). *convention*
- N-0002 (Xmx1536m, in-process Kotlin), N-0006 (tag pushed alone), N-0008 (blank-as-missing, `.spike` suffix) applied as given; all N-0003 items included, with the `dumpsys` checks only as optional adb extras (phone-only demo). *given by the orchestrator*
- Log persisted to a file (not memory only), so a process kill is visible; heartbeat every 10 min; exit reasons from `ApplicationExitInfo`. *convention (serves Q-0002's "any gaps")*
- Focus policy follows the definition's I-0002 table (duck on any transient loss outside a call, pause during a call, pause for good on permanent loss or becoming-noisy), so the alarm check judges the planned behavior. *definition I-0002 (plan review)*
- Notification permission asked on the first Play, playback not waiting (I-0001). *definition I-0001 (plan review)*
- `startForeground` first on every start command; `START_NOT_STICKY`. *convention (plan review)*
- Tests written by this agent rather than a separate test-writer agent: a throwaway prototype with two small pure-Kotlin units. *convention*
- Paused = still foreground with a Play action, wake lock released; Stop ends the service. *convention*
- Fixed full app gain, no slider, so the loudness-ceiling ear check is meaningful. *convention*
- Wake-lock toggle defaults to on (W-0001 recommendation); a second night without it is optional. *convention*
- Workflow gains a no-INTERNET guard: cheap, reusable, matches NF-0003. *convention*
- Robolectric probe and Compose leftovers removed: the spike doesn't need them. *convention*

### Risks
- Untested at runtime until the user installs it: a crash at start is possible. Keep code simple, catch and log exceptions around audio and focus calls.
- Resuming from the notification while paused relies on the service staying foreground; if One UI kills a paused service, the log shows it.
- 7 GB laptop: local Gradle runs may need `--no-daemon`.

## Result
Prototype built on `proto/W-0003-noise-spike` (pushed, never merged) and published by the release workflow: **pre-release https://github.com/markotranda/white-noise/releases/tag/spike-v0.0.1** (run https://github.com/markotranda/white-noise/actions/runs/46295311368). Asset `white-noise-spike-0.0.1.apk` (83 KB) plus `.sha256`.

**Checked on the downloaded APK:** v2 signer `CN=White Noise`, SHA-256 `b9dea39e6aea2aa8106cb740144949e9c65d8f17de26d2733e8bef226c1ad907` (same as W-0002); package `io.github.markotranda.whitenoise.spike`, versionName 0.0.1, versionCode 1, minSdk 33, targetSdk 37; permissions exactly `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `POST_NOTIFICATIONS`, `WAKE_LOCK` (no INTERNET, no ACCESS_NETWORK_STATE); checksum OK. Unit tests: NoiseTest 9 (2 slow skipped), EventLogTest 6, FocusPolicyTest 8, all green; lint warnings only (orientation lock, no icon, wake lock without timeout, allowBackup). **Nothing has run on a device.**

**What's in it:** white/pink/brown noise at the W-0001 K-matched levels and full app gain; a foreground `mediaPlayback` service with a platform MediaSession and a MediaStyle notification (Play/Pause, Stop); focus handling per I-0002 (duck to 0.2 on any transient loss outside a call, pause during a call, pause for good on permanent loss or headphones unplugged); an on-screen event log kept in a file (it survives screen-off and process death), with Copy log / Clear log; diagnostics at each play (offload support, buffer capacity, performance mode, output device, wake lock, battery %, battery-optimisation and background-restricted state, standby bucket, notification permission); per-chunk underrun logging, `write()` errors, track re-creation on a dead object, routing changes, screen on/off, active playback usages from other apps (alarm, call), exit reasons of earlier processes, crashes, and a heartbeat every 10 minutes; a wake-lock toggle.

**Deviations from the plan:**
- The plan review moved the plan to I-0002's focus table, asking for notification permission on the first Play (I-0001), and calling `startForeground` first on every command. It also added logging of the audio mode and playback usages, exit reasons, and `isBackgroundRestricted`.
- The code review led to these fixes: while call-paused, the controls do a real pause and never resume; a race between pause and play; stopping if `startForeground` fails; a delayed check that the notification is showing; a dismissed permission dialog is logged as dismissed; underrun counts reset when the track is re-created.
- Tests were written by this agent, not a separate test-writer agent. The Robolectric probe and Compose leftovers were removed. The workflow got a no-network-permission guard.
- The item file was edited in the worktree copy, because the guard refused the main-checkout path.

**How to run it:** see the demo checks in the `DONE:` report (install, overnight, alarm, call, notification denied, ear checks, reading the log). Known limit: ducking takes effect behind about 1 s of buffered audio, so the log's "ducked" line comes about 1 s before you hear it.

## Waiting
On its demo: the user runs the steps below on the S24 FE. The sprint-0001 review collects the feedback into `## Feedback`.

## Demo steps (from the builder's DONE report)
1. **Install:** open the release link on the phone, tap `white-noise-spike-0.0.1.apk`, and allow the browser to install apps. Open "White Noise spike". The header shows `0.0.1` and `io.github.markotranda.whitenoise.spike`.
2. **First play / notification (Q-0005):** tap Pink, then Play, and choose **Don't allow** in the permission dialog.
   - Is there a media control in the shade, and on the lock screen? Does Play/Pause there work?
   - The log shows `areNotificationsEnabled=false, playback notification active=…`. `active=true` means the notification shows despite the denial.
   - To retest with notifications allowed: App info > Notifications > on, then Stop and Play.
3. **Ear checks:** at full media volume, on the speaker and on headphones.
   - Do White, Pink and Brown sound equally loud?
   - Is it loud enough to sleep with?
   - Over 10 minutes, are there any clicks or dropouts? The underrun count in the status line should stay at 0.
4. **Alarm (Q-0003):** set a Samsung Clock alarm 2 minutes ahead, play Brown at 50% media volume, and lock the phone.
   - Is the alarm clearly audible?
   - Does the noise return to full after you dismiss it?
   - Copy the log: which focus change did the alarm cause (with `mode …`)? Look for `active playback usages: [ALARM, MEDIA]`, `ducked to 0.2`, then `AUDIOFOCUS_GAIN` and `duck restored to 1.0`.
5. **Phone call (optional):** expect `AUDIOFOCUS_LOSS_TRANSIENT` with `MODE_RINGTONE`/`MODE_IN_CALL`, then a pause, and a resume after hanging up.
6. **Overnight (Q-0002):** default battery settings, wake-lock switch on, Pink, phone locked, about 8 h.
   - Is it still playing in the morning?
   - What battery % does the app show in Settings > Battery?
   - In the log, check:
     - the `context:` line at play start
     - a `heartbeat` about every 10 minutes (a gap means it stopped)
     - any underrun, `write() error`, `routing changed`, `CRASH`, `service destroyed`, or `previous process ended … reason …` lines
   - Paste the copied log into the feedback.
7. **Optional second night without the wake lock:** switch it off, then Stop and Play. Compare the battery % and heartbeat gaps with night one.

Optional adb (while playing, screen off): `adb shell dumpsys power | grep -i -E "wake|whitenoise"`, `adb shell dumpsys audio | grep -i -A3 focus`, `adb shell dumpsys media.audio_flinger | grep -i -E "underrun|deep|offload"`.

## Feedback
2026-11-29, at the sprint-0001 review. The user passed the demo:
- The app installs and plays audio.
- Notifications work. It wasn't said whether this was with the permission denied, so Q-0005 is not confirmed.
- **Not tested yet:** the alarm (Q-0003), a phone call, the overnight run (Q-0002) and the ear checks. Deferred by the user to later, tracked in N-0011.
