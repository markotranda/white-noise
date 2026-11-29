---
id: W-0011
title: Playback service with AudioTrack output, foreground media service, MediaSession notification, audio focus and wake lock
type: build
status: todo
effort: high
priority: normal
sprint: sprint-0003
covers: [F-0001.1, F-0002.1, F-0003.1, F-0003.4, F-0003.5, F-0008.1, F-0008.2, F-0008.4, I-0001.1, I-0001.3, I-0001.5, NF-0001.2, NF-0003.3]
from_notes: []
depends_on: [W-0008, W-0009]
files: [app/src/main/kotlin/io/github/markotranda/whitenoise/playback/, app/src/main/AndroidManifest.xml, app/src/main/res/values/strings.xml, app/src/main/res/drawable/ic_notification.xml, app/src/test/kotlin/io/github/markotranda/whitenoise/playback/]
---

The playback core. Combine W-0008's generators and W-0009's level engine into continuous audio, in a foreground media service. Follow W-0001's findings (§2, §4) and the spike on local branch `proto/W-0003-noise-spike`.

## Requirements
- **Output:**
  - `AudioTrack` with `PERFORMANCE_MODE_POWER_SAVING`, float stereo at the native rate, about 1 s of buffer filled in 250 ms blocking writes, on a dedicated thread.
  - Allocation-free render loop: generators × level-engine gains, mixed for crossfades.
- **Playback state machine (F-0003):** paused or playing.
  - Play starts a fade-in.
  - Pause runs the 1 s pause fade, then stops the track and releases audio resources.
  - Play during the pause fade fades in from the current level.
  - Rapid commands always end consistent, and the state is exposed for the UI and the notification.
- **Commands** from the UI: play, pause, toggle, set type, set volume, set long fade-in.
- **Foreground service:** type `mediaPlayback`, started on play.
  - The platform `MediaSession` and a `Notification.MediaStyle` notification (I-0001) show the app name and noise type, with one play/pause action.
  - The notification can't be swiped away while playing; it stays in its paused state after a pause and can then be swiped away.
  - Tapping it opens `MainActivity`.
  - No timer text yet (M-0004).
- **Audio focus:** request `AUDIOFOCUS_GAIN` (`USAGE_MEDIA`) with `setWillPauseWhenDucked(true)` before starting.
  - If focus is refused, don't start, and report paused (F-0003 edge case, F-0003.5).
  - Abandon focus on pause.
  - Focus loss handling (calls, alarms, other apps, I-0002) is M-0004. For now, a permanent loss pauses, and transient losses are logged and ignored.
- **Wake lock:** a partial wake lock only while playing, released on pause (NF-0001.2). No screen wake lock (F-0008 behavior 3).
- **Output can't open (F-0001 edge case):**
  - don't start, stay or return to paused;
  - release focus;
  - show no new notification;
  - don't crash.
- **Permissions:** only `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `POST_NOTIFICATIONS` and `WAKE_LOCK` (NF-0003.3). The no-network guard stays green.
- **Notification permission:** this item declares it. The first-play request is made by the UI (W-0012). Playback must work with it denied (I-0001.5).
- **State on reopen:** the service's state (playing, type) can be read by a newly started activity (F-0008.3 is checked in W-0012).

## Acceptance criteria
- Robolectric or JVM tests for the state machine:
  - play, then fade-in;
  - pause, then fade, then stop and release;
  - play during the pause fade;
  - 10 rapid toggles end consistent (F-0003.4);
  - focus refused means no start (F-0003.5);
  - an AudioTrack failure leaves it paused, with focus released and no crash;
  - the wake lock is held only while playing (NF-0001.2, logic part).
- The merged manifest has exactly the four permissions above (NF-0003.3).
- Manual checks at the review, on the S24 FE:
  - each type plays and is distinguishable (F-0001.1);
  - the selected type plays (F-0002.1);
  - play fades in (F-0003.1);
  - 30 min with the screen locked (F-0008.1);
  - swiping it away from recents keeps playing (F-0008.2);
  - the screen times out normally (F-0008.4);
  - the lock-screen control shows the type, and pauses and resumes with a fade-in (I-0001.1, I-0001.3);
  - with notifications denied, it still plays locked (I-0001.5).
