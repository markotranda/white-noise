---
id: sprint-0003
title: Bedtime noise
status: review
focus: run items in parallel, 3 at a time
items: [W-0008, W-0009, W-0010, W-0013, W-0011, W-0012]
end_commit: 07682240868ec911070ad858dff9a206cb3aff20
---

## Goal
All of M-0003 Bedtime noise: open the app, pick white, pink or brown and a volume, and press play. It fades in, keeps playing with the screen locked, can be paused from the lock screen, and remembers the settings.
- W-0008 (generators), W-0009 (level engine) and W-0010 (settings) are independent and run first.
- W-0011 combines the generators and the level engine into the playback service.
- W-0012 builds the screen on top.
- W-0013 is a small CI-hygiene item outside the goal. There was room, and it touches no app code.

Agreed when planning:
- The timer (F-0005/F-0006) stays in M-0004. The screen shows a static, non-interactive "Off" in its place.
- The definition changes from N-0004 (linear crossfade), N-0019 (Android SDK license) and N-0022 (release guarantees) were applied.
- Calls, alarms and other interruptions are M-0004. This sprint only requests and abandons audio focus, and doesn't start when focus is refused.

## Carry-over
None: every sprint-0002 item is done.

## Review

### How to run it
Build and install a debug APK (`./gradlew assembleDebug`, then `adb install -r app/build/outputs/apk/debug/app-debug.apk`). Or cut a test release (`git push origin v0.0.3` from main) and install it from GitHub over v0.0.2. The release path also checks that the settings survive an update.

Manual checks on the S24 FE:
- [ ] **First open:** pink selected, volume 50, timer "Off", fade-in off (F-0013.2). The look: dark navy, soft blues, nothing bright white, portrait only (S-0001).
- [ ] **Play:** sound fades in over about 3 s; the button shows pause. The notification permission is asked once (F-0003.1, F-0004.1).
- [ ] **Types:** switch white, pink and brown while playing.
  - Each is clearly different (hiss, softer, deep rumble) (F-0001.1).
  - The switch is a smooth blend of about 1 s with no gap or click (F-0002.2).
  - Rapid taps give no silence (F-0002.4).
  - All three sound about equally loud (F-0002.5).
- [ ] **Ears, 10 min per type on headphones:** no clicks, dropouts or repetition (F-0001.2). At full phone volume, is it loud enough to sleep with? (The level can rise only about 1.4 dB before brown needs retuning; see N-0011.)
- [ ] **Pause:** fades to silence in about 1 s. Pause halfway through a 1-minute fade-in fades from that level (F-0003.2, F-0003.3). 10 rapid taps end with the icon matching the sound (F-0003.4).
- [ ] **1-minute fade-in on:** play reaches the set volume in about 1 min, smoothly. Raising the slider midway ends at the new level on time (F-0004.2, F-0004.4).
- [ ] **Slider:** 1% is quiet but audible at medium phone volume (F-0007.1). Dragging while playing changes loudness live without clicks (F-0007.2). The volume keys change loudness and the slider doesn't move (F-0007.3).
- [ ] **Background:**
  - Lock the phone for 30 min and it keeps playing (F-0008.1).
  - Swipe it away from recents and the sound continues (F-0008.2).
  - Reopening shows the pause icon and the current type (F-0008.3).
  - The screen times out normally while open (F-0008.4).
  - Nothing moves on screen while playing (S-0001.3).
- [ ] **Lock screen:**
  - The control shows the type, and pause and play work, with a fade-in (I-0001.1, I-0001.3).
  - Pause, wait 3 s, then resume from the lock screen.
  - With notifications denied (App info > Notifications off), it still plays locked (I-0001.5, and Q-0005 if the control still shows).
- [ ] **Settings:**
  - Set brown, 70% and the toggle on, force-stop, reopen: the same values (F-0013.1).
  - Install a newer APK over it: the same values (F-0013.3, DL-0003.2).
- [ ] **TalkBack:** every control announces a label and state (NF-0007.1).
- [ ] **Not expected to work yet (M-0004):** calls and alarms don't pause or duck the noise, and unplugging headphones moves the sound to the speaker.

### Summary
- **W-0008** (done): stereo white, Kellet pink and leaky brown generators.
  - K-weighted to -24 dB, within 0.1 dB of each other.
  - Peaks: brown -2.4 dBFS and the worst crossfade -5.3 dBFS over 8 h; brown's hourly level spread is 0.03 dB.
  - No allocation in the fill loop.
- **W-0009** (done): the level engine.
  - A 40 dB volume curve, and 3 s or 60 s perceptual fade-ins that retarget.
  - A 1 s pause fade and a 1 s linear crossfade.
  - A slewed slider and the duck factor.
  - 600k fuzzed commands with no step over the limit.
- **W-0010** (done): the D-0001 settings store, with validation per value and schema version 1.
- **W-0013** (done): setup-gradle replaced by `actions/cache` (setup-gradle's caching is proprietary), the 10 MB release guard, both apksigner formats, and a README tip.
- **W-0011** (done): the playback service.
  - The controller state machine and a power-saving `AudioTrack` render loop: a deep buffer when the screen is off and the level steady, an interactive buffer otherwise.
  - The foreground service, MediaSession and MediaStyle notification.
  - Audio focus and the wake lock only while active; exactly four permissions.
- **W-0012** (done): the S-0001 screen.
  - Type pills, a 144 dp play button, a static "Off" timer, the slider and the switch.
  - Wired to the controller and the settings, with TalkBack labels and the notification permission asked once.
  - 219 tests; green CI with the emulator.

**Notes filed:**
- N-0023 Settings are not excluded from phone-to-phone transfer
- N-0024 The Gradle wrapper validation script is copied three times
- N-0025 The AVD cache saves from every branch
- N-0026 The no-audio-assets check scans source sets, not the APK
- N-0027 Level engine handover for W-0011's latency, and room left for M-0004
- N-0028 No watchdog if the audio output stalls during a pause fade
- N-0029 The paused notification's title goes stale after a type change
- N-0030 A pause with the screen off reaches silence about 2 s after the press
- N-0031 The main screen clips its controls in short windows
- N-0032 Partly automate F-0007.3
- N-0033 PlaybackServiceTest uses the deprecated ServiceController.withIntent

**Framework notes:**
- FW-0002 seen again (item agents couldn't write their item file in main; now 10 items)
- FW-0004 new: test writers wrote unpassable tests (L-0001, L-0002)

**Files outside declared `files`:**
- W-0008: `app/build.gradle.kts` (the slow-test flag)
- W-0011: `MainActivityTest.kt` (the permission assertion)
- W-0012: `playback/Playback.kt` and `res/color/` (added to its files during planning)

**Unfinished:** none.

### Decisions
- **L-0001** (W-0009): VolumeCurveTest's joint bound loosened to 2e-6; the curve stays as planned. Answer, decided by the lead-developer.
- **L-0002** (W-0011): two broken main-looper lines removed from AndroidAudioFocusTest. Answer, decided by the lead-developer.

Both are implementation answers, so no verdict is needed.

### Definition check
Diff `a66e203..0768224`, excluding `work/`. There are no mismatches in M-0003 scope; the remaining criteria need the device checks above. Behavior the definition doesn't mention:
1. The noise is stereo, with independent left and right channels (F-0001).
2. A write failure **mid-play** cuts the sound with no fade and leaves a paused notification. F-0001's edge case only covers failure at start.
3. Lowering the slider during the pause fade, then pressing play, slides down to the new level instead of fading in (F-0004).
4. A fifth stored value, `notificationPermissionAsked`, in a separate `ui` preferences file (D-0001 says four). Settings also copy to a new phone via device transfer (N-0023).
5. The volume range is 40 dB (`VolumeCurve.RANGE_DB`), so that 1% stays audible (F-0007.1). This is judged by ear.

Expected gaps until M-0004:
- F-0009 and F-0010: transient focus losses and ducks are ignored.
- F-0012: no handling for headphones disconnecting.
- I-0002.2: the media session stays active while paused, so a headset or car PLAY could resume.

### Prototypes
None.

### Open questions answered
None. Q-0002, Q-0003 and Q-0005 still wait on N-0011. The lock-screen check above with notifications denied would also answer Q-0005.

### Verdicts
- **W-0008, W-0009, W-0010, W-0011, W-0012, W-0013:** accepted (code). The on-device checks run on the v0.0.3 test release.
- **Definition check:**
  - (1) stereo, (3) slider during the pause fade and (4) the extra `ui` flag: accepted as is.
  - (2) mid-play write failure: bug note N-0034 for M-0004.
  - (5) the 40 dB range: judged at the ear check.
- **N-0023** (device transfer) and **N-0030** (2 s headset pause): kept as is, both dismissed.
- **Draft notes:** interviews left for later.
