---
status: done
updated: 2026-11-29
---

# White Noise

## Summary
A minimal, offline white noise app for the user's own Android phone (Samsung Galaxy S24 FE, Android 17). It plays generated white, pink or brown noise all night with very little battery use, fades in gently, and stops on a timer. Everything is on one dark, soft-blue screen. It replaces bloated Play Store apps.

## Problem
Play Store white noise apps are bloated, with ads, subscriptions, accounts, huge sound libraries and bright screens, and some drain the battery overnight. The user wants a tiny app that does one job well and that they control.

## Users
Just the user, on their own phone. They want to start soothing noise at bedtime, have it come in gently, and have it run all night or stop on its own, without draining the battery or lighting up the room.

## Features
All of these are needed in the first usable version.

- **Noise types:** white, pink and brown noise, generated in real time instead of played from recordings. This keeps the app tiny, avoids audible loop seams, and is cheap on the battery.
- **Play/pause:** a big round button in the middle of the screen.
- **Fade-in:** every press of play fades in from silence to the chosen volume. The default fade is short (about 3 seconds), so playback never starts with a jolt. A toggle stretches it to 1 minute, for a gentler start in bed.
- **Sleep timer:** a custom duration picker with hours and minutes, like the phone's Timer app. "Off" plays until stopped. When the timer ends, the sound fades out over about 30 seconds instead of cutting off. The screen shows the time left while playing. The last duration is remembered. There are no presets and no "stop at a clock time" mode.
- **Volume slider:** an in-app slider sets the level the fade-in rises to, and is remembered. The phone's volume still applies on top of it.
- **Background playback:** keeps playing with the screen off and the phone locked. While it plays, a notification with play/pause also works as a lock-screen control.
- **Interruption handling:**
  - Phone call: pause, then resume with a fade-in when the call ends.
  - Morning alarm: the noise keeps playing quietly underneath and the alarm is clearly audible. If the alarm turns out to be drowned out, the noise pauses instead.
  - Another app plays audio: pause, and stay paused.
  - Headphones or Bluetooth disconnect: pause, so the noise doesn't suddenly play from the speaker.
- **Remembered settings:** the last noise type, volume, timer duration and fade-in toggle are restored when the app opens.
- **Battery-light:** 8 hours of playback with the screen off uses no more than about 5% of the battery beyond idle.

## Interfaces
- **One screen**, with no menus or settings pages. It holds:
  - the play/pause button
  - the noise picker (white / pink / brown)
  - the volume slider
  - the timer, which shows the set duration or the time left (tap it to open the picker)
  - the 1-minute fade-in toggle
- **Look:** a near-black navy background (dark pixels save battery on OLED), soft muted blues for the controls, low contrast, no bright white, and rounded, calm shapes. There are no animations while playing.
- **Notification:** a play/pause control while playing, also usable from the lock screen.

## Data
Only the remembered settings (noise type, volume, timer duration, fade-in toggle), stored locally on the phone. There are no accounts, no sync and no network.

## Platform and delivery
- Runs on a Samsung Galaxy S24 FE with Android 17 (One UI). It targets that version and a few versions older.
- The code lives in a repo on the user's GitHub. A GitHub Actions workflow runs on release (pushing a version tag), builds the APK and attaches it to the GitHub release.
- The user downloads the APK and sideloads it. The user is the only tester.

## Constraints
- No internet permission at all: no ads, analytics, accounts or crash reporting.
- Free and open-source tools only. No paid services beyond the user's GitHub account.
- No stack preference beyond being a lightweight native-style app. The exact stack is settled in the exploration sprint.
- No deadline.

## Out of scope
- Recorded or nature sounds (rain, ocean, fan).
- Timer presets, or stopping at a clock time.
- A home-screen widget.
- Settings pages and menus.
- A Play Store release.
- Accounts, ads, analytics and any network access.
- Decorative visuals (starry sky, moon) and animations.

## Success criteria
- The APK from the GitHub release installs on the S24 FE.
- Each noise type plays and sounds distinct, with no clicks or loop seams.
- Pressing play fades in over about 3 s, or about 1 minute with the toggle on.
- A 5-minute timer fades out and stops on time with the screen locked.
- Playback survives 8 hours with the screen off and uses ≤5% battery, as shown in Android's battery settings.
- A phone call pauses the noise and it resumes afterwards. The morning alarm is clearly audible. Unplugging headphones pauses playback.
- After the app restarts, the last noise type, volume, timer duration and fade-in setting are restored.
- App info shows no internet permission.

## Open questions
- Which stack and audio approach keeps all-night playback lightest on battery?
- Can generated noise run 8 hours without glitches, and will Samsung's battery optimization kill the background playback?
- On Android 17 / One UI, does the alarm stay clearly audible over the noise, or must the noise pause?
- How should the release action sign the APK (keystore in GitHub secrets), so updates install over the previous version?
