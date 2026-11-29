---
status: approved
review_rounds: 3
approved: 2026-11-29
updated: 2026-11-29
---

# White Noise: Definition

A minimal, offline Android app that plays generated white, pink or brown noise all night with very little battery use, fades in gently and stops on a timer. Everything is on one dark, soft-blue screen.

**Terms used throughout:**
- **Set volume:** the level chosen on the in-app volume slider (F-0007).
- **Output level:** the level the app is actually producing at a given moment (0 = silence, set volume = full). Fades move the output level; the phone's own media volume applies on top of it.
- **Playing / paused:** the two playback states. "Playing" includes any fade in progress except the pause fade itself (F-0003).
- **Call-interrupted:** a sub-state of playing. A phone call has silenced the noise, and it will fade back in when the call ends (F-0009). The UI shows it as playing: the pause icon, and the time left if a timer runs.
- **Fade-in length:** about 3 s by default, or 1 min when the fade-in toggle is on (F-0004).
- **Duck factor:** a temporary multiplier on the output level: 1 normally, about 0.2 while ducked (F-0010). It applies on top of every fade and slider change, and never changes them.

## Features

### F-0001 Noise generation
The app produces white, pink and brown noise by generating it in real time, not by playing recordings. This keeps the app tiny, avoids loop seams and keeps the CPU cost low.

**Behavior:**
1. White noise has a flat spectrum; pink noise falls by about 3 dB per octave; brown noise falls by about 6 dB per octave.
2. Generation is continuous: there are no repeating loops, so there are no seams.
3. The three types are level-matched so switching between them at the same set volume doesn't produce a big jump in perceived loudness.
4. The generated signal never clips at any set volume.

**Edge cases and errors:**
- Brown noise generation must not drift into DC offset or low-frequency runaway over long sessions (8 h, see NF-0002).
- If the audio output can't be opened (e.g. a system audio error), playback doesn't start, the button returns to (or stays in) its "play" look, and no crash occurs. Any audio focus taken is released, the timer doesn't start, and no notification is shown (or, if one was already showing in its paused state, it stays as it was).

**Acceptance criteria:**
1. Each of white, pink and brown plays and is clearly distinguishable by ear (white: hiss, pink: softer, brown: deep rumble). (F-0001.1)
2. Listening to each type for 10 minutes on headphones reveals no clicks, pops, dropouts or audible repetition. (F-0001.2)
3. A spectrum analysis of a recording of each type shows approximately flat, −3 dB/octave and −6 dB/octave slopes respectively. (F-0001.3)
4. The APK contains no audio sample files for the noises. (F-0001.4)
5. At 100% set volume and full phone volume, a recording of each type shows no clipping. (F-0001.5)

**Links:** F-0002, NF-0002, Q-0001, Q-0002

### F-0002 Noise type picker
The user picks white, pink or brown. Exactly one is selected at any time.

**Behavior:**
1. While paused, selecting a type only changes the selection; the next play uses it.
2. While playing, selecting a different type crossfades from the old noise to the new one over about 1 s, at the current output level, without restarting playback or any fade. The crossfade is linear (gains a and 1−a), so the sum never exceeds either type's peak and brown can't clip.
3. If a fade-in or the timer fade-out is in progress, the crossfade happens and the fade continues undisturbed.
4. Selecting the already-selected type does nothing.
5. The selection is remembered (F-0013).

**Edge cases and errors:**
- Tapping types rapidly while playing: each new selection starts a crossfade from whatever is currently audible to the newest choice; there is never silence or a click.

**Acceptance criteria:**
1. While paused, selecting brown and pressing play plays brown noise. (F-0002.1)
2. While playing, switching from white to brown produces a smooth blend of about 1 s with no gap, click or volume jump. (F-0002.2)
3. Switching type during a 1-minute fade-in doesn't restart the fade; the level keeps rising on schedule. (F-0002.3)
4. Tapping all three types rapidly while playing produces no silence or click. (F-0002.4)
5. At the same set volume, the three types sound similarly loud by ear; none is startlingly louder than the others. (F-0002.5)

**Links:** S-0001, F-0001, F-0013

### F-0003 Play/pause
A big round button in the middle of the screen toggles playback.

**Behavior:**
1. While paused, pressing it starts playback with a fade-in (F-0004) and starts the sleep timer if one is set (F-0005). The button switches to its "pause" look immediately.
2. While playing (including during a fade-in or the timer fade-out), pressing it pauses: the output level fades from its current value to silence over about 1 s, then audio stops. The button switches to its "play" look immediately.
3. Pausing cancels the sleep timer countdown (F-0005).
4. Pressing play during the 1 s pause fade starts a new fade-in from the current output level, not from silence.
5. The notification's play/pause control (I-0001) and system pauses (F-0011, F-0012) drive the same state; the button always reflects the current state.
6. While call-interrupted (F-0009), the button shows the pause icon. Pressing it turns the interruption into a normal pause: the app becomes paused, the timer is cancelled, and nothing resumes after the call.

**Edge cases and errors:**
- Rapid repeated taps never leave the app in a state where the button and the audio disagree.
- If audio focus is refused when play is pressed (e.g. play pressed while paused during a phone call), playback doesn't start. The button doesn't switch to "pause", or switches back at once.

**Acceptance criteria:**
1. Pressing play while paused starts sound with a fade-in, and the button shows the pause icon. (F-0003.1)
2. Pressing pause while playing fades to silence in about 1 s with no click, and the button shows the play icon. (F-0003.2)
3. Pressing pause halfway through a 1-minute fade-in fades out from the current (partial) level in about 1 s. (F-0003.3)
4. Tapping the button 10 times rapidly ends in a state where the button icon matches whether sound is playing. (F-0003.4)
5. Pressing play while paused during an active phone call doesn't start playback. (F-0003.5)

**Links:** S-0001, I-0001, F-0004, F-0005

### F-0004 Fade-in
Every start of playback fades in from silence to the set volume, so it never starts with a jolt.

**Behavior:**
1. Every play (from the button, the notification, or resuming after a call per F-0009) fades the output level from silence up to the set volume. Exceptions: pressing play during the 1 s pause fade (F-0003) fades up from the current output level; and a play within 1 minute of a pause always uses the short fade (about 3 s), even with the 1-minute toggle on.
2. Fade length is about 3 s by default; with the fade-in toggle on it is 1 minute. A fade-in that starts above silence takes the matching share of that length (e.g. starting from half the set volume on the perceptual scale takes half the time).
3. The fade rises in perceptually even steps (no sudden loud start followed by a slow crawl).
4. Changing the toggle while playing takes effect on the next play; a fade already in progress keeps its length.
5. Changing the set volume during a fade makes the fade aim at the new set volume, finishing at the originally scheduled time.
6. The toggle state is remembered (F-0013).

**Edge cases and errors:**
- If the timer fade-out (F-0006) starts while a fade-in is still in progress, the fade-in stops and the fade-out takes over from the current output level.

**Acceptance criteria:**
1. With the toggle off, pressing play reaches the set volume in about 3 s (2–4 s). (F-0004.1)
2. With the toggle on, pressing play reaches the set volume in about 1 minute (55–65 s), rising smoothly with no audible steps. (F-0004.2)
3. Turning the toggle on during a 3 s fade doesn't lengthen it; the next play uses 1 minute. (F-0004.3)
4. Raising the volume slider midway through a 1-minute fade results in the fade ending at the new level at the original end time. (F-0004.4)
5. With the toggle on, pausing and pressing play again within 1 minute reaches the set volume in about 3 s; after more than 1 minute paused, the 1-minute fade applies again. (F-0004.5)

**Links:** S-0001, F-0003, F-0006, F-0007, F-0009, F-0013

### F-0005 Sleep timer
Optionally stops playback after a chosen duration.

**Behavior:**
1. The timer is either **Off** (play until stopped) or a duration from 1 minute to 12 hours, chosen with an hours (0–12) and minutes (0–59) picker like the phone's Timer app. 0 h 0 min is not a valid duration: the confirm button is disabled while it's selected. Choosing 12 hours sets the minutes to 0, and they can't be changed.
2. The picker opens when the user taps the timer display on the main screen (S-0001). It offers a way to choose Off and a way to confirm or cancel; cancel leaves the timer unchanged.
3. The countdown starts when playback starts (including the fade-in) and runs on wall-clock time, also with the screen off.
4. While playing with a timer set, the display shows the time left:
   - `h:mm`, rounded up to the next minute, while 1 minute or more is left (e.g. `1:23`, `0:05`).
   - Seconds only, in the last minute (e.g. `45 s`).
5. While paused, or while playing with the timer Off, the display shows the set duration in `h:mm` or "Off". While call-interrupted it keeps showing the time left, since the countdown keeps running.
6. Changing the timer while playing restarts the countdown from the new duration; choosing Off while playing cancels the countdown and playback continues.
7. Pausing (manually or by F-0011 / F-0012) cancels the countdown; the next play starts the full set duration again.
8. During a phone-call pause (F-0009) the countdown keeps running.
9. When the countdown reaches 30 s left, the timer fade-out starts (F-0006). At 0 the app is paused and the display shows the set duration again.
10. The set duration (or Off) is remembered (F-0013).

**Edge cases and errors:**
- Timer of 1 minute with the 1-minute fade-in: the fade-in is cut short at 30 s left and the fade-out takes over (F-0004, F-0006).
- If the timer is changed during the fade-out (to a new duration or to Off), the countdown restarts from the new duration, or is cancelled for Off, and the output level returns to the set volume over about 3 s.
- If the phone reboots or the app process is killed, the countdown is lost along with playback; nothing resumes on its own.

**Acceptance criteria:**
1. The picker allows any duration from 0 h 1 min to 12 h 0 min and Off, and rejects 0 h 0 min. (F-0005.1)
2. With a 5-minute timer, playback is silent and paused 5:00 (±5 s) after pressing play, with the screen locked. (F-0005.2)
3. While playing, the display shows `h:mm` rounded up, and switches to seconds (`59 s` … `1 s`) in the last minute. (F-0005.3)
4. Pausing at 2 min left and pressing play again restarts the countdown from the full duration. (F-0005.4)
5. Changing a running 30-minute timer to 10 minutes makes the display show `0:10` and playback stops 10 minutes later. (F-0005.5)
6. Choosing Off while playing cancels the countdown and playback continues. (F-0005.6)
7. With timer Off, playback continues indefinitely (checked over at least 1 h). (F-0005.7)

**Links:** S-0001, F-0006, F-0009, F-0013, I-0001

### F-0006 Timer fade-out
When the sleep timer ends, the sound fades out instead of cutting off.

**Behavior:**
1. The fade-out starts when 30 s are left on the timer and brings the output level from its current value to silence, reaching silence when the timer hits 0.
2. At 0, playback stops and the app is in the paused state. Unlike a manual pause, the notification is removed (I-0001).
3. During the fade-out the app counts as playing: pressing pause pauses (1 s fade from the current level, F-0003). Moving the volume slider scales the remaining fade proportionally: it still ends in silence at 0, starting from a level scaled by the new set volume.

**Acceptance criteria:**
1. With a 5-minute timer, the noise starts fading at about 4:30 and is silent at 5:00, with no abrupt cut. (F-0006.1)
2. After the fade-out completes, the play button shows the play icon and the notification is gone. (F-0006.2)
3. Pressing pause during the fade-out stops the sound within about 1 s. (F-0006.3)

**Links:** F-0005, F-0003, F-0004, I-0001

### F-0007 Volume slider
An in-app slider sets the set volume: the level the fade-in rises to.

**Behavior:**
1. The slider ranges from 1% to 100%; 0 is not allowed.
2. Steps are perceptually even (moving the slider by the same distance changes loudness by a similar amount anywhere along it).
3. While paused, moving the slider only changes the set volume for the next play.
4. While playing at full level, the output level follows the slider immediately and smoothly, without zipper noise or clicks.
5. During a fade-in, the fade's target changes (F-0004). During the timer fade-out, the remaining fade is scaled (F-0006). While ducked, the duck factor still applies on top (F-0010).
6. The phone's media volume still applies on top of the set volume; the app doesn't change the phone's volume.
7. The set volume is remembered (F-0013).

**Acceptance criteria:**
1. The slider can't be moved below 1%; at 1% the noise is quiet but audible at a medium phone volume. (F-0007.1)
2. Dragging the slider while playing changes loudness live, with no clicks. (F-0007.2)
3. The phone's volume buttons still change loudness, and the app's slider doesn't move when they're pressed. (F-0007.3)

**Links:** S-0001, F-0004, F-0006, F-0013

### F-0008 Background playback
Playback continues with the screen off, the phone locked, or the app in the background or swiped away from recents.

**Behavior:**
1. While playing, the app runs as a foreground media playback service with the notification from I-0001.
2. Playback continues when the screen turns off, the phone locks, the user switches apps, or the app is swiped away from recents.
3. The app doesn't keep the screen on; the screen sleeps on its normal timeout.
4. Reopening the app while playing shows the current state (playing, noise type, time left).
5. While paused, the app doesn't hold any wake lock or audio resources.

**Edge cases and errors:**
- If the system kills playback anyway (e.g. aggressive battery optimization), see Q-0002; the app shows the paused state when reopened.

**Acceptance criteria:**
1. Playback continues for 30 minutes with the screen locked. (F-0008.1)
2. Swiping the app away from recents while playing doesn't stop the sound. (F-0008.2)
3. Reopening the app while playing shows the pause icon, the current noise type and the correct time left. (F-0008.3)
4. The screen turns off on its normal timeout while the app is open and playing. (F-0008.4)

**Links:** I-0001, NF-0001, NF-0002, Q-0002

### F-0009 Phone call interruption
A phone call pauses the noise; it fades back in when the call ends.

**Behavior:**
1. When a call starts (incoming ringing or outgoing) while playing, the noise fades to silence over about 1 s and the app enters the **call-interrupted** state. It keeps its audio focus request, so it is told when the call ends.
2. While call-interrupted, the button and the notification show the pause icon (it still counts as playing), and the timer display keeps showing the time left.
3. When the call ends and the app regains audio focus, the noise resumes with a full fade-in from silence, using the current fade-in length (F-0004).
4. The timer countdown keeps running during the call (F-0005). If the countdown is at or below 30 s left when the call starts (the timer fade-out was in progress), or reaches 30 s left during the call, the session ends (any sound still audible fades out over about 1 s): the app becomes paused, focus is released and the notification is removed, as when a timer completes (F-0006). Nothing resumes after the call.
5. If the user presses pause during the call (button or notification), the app becomes a normal pause (F-0003): the timer is cancelled, focus is released and nothing resumes after the call.
6. Call-interrupted counts as playing, so a permanent focus loss (F-0011) or an output disconnect (F-0012) during the call turns it into a normal pause, and nothing resumes after the call.

**Edge cases and errors:**
- A missed or declined incoming call counts as a call ending: the noise resumes.
- VoIP calls that request audio focus as a call behave the same way where Android reports them as a call (see I-0002).

**Acceptance criteria:**
1. An incoming call while playing silences the noise before or as the phone rings, and the button keeps showing the pause icon. (F-0009.1)
2. After hanging up, the noise fades back in automatically. (F-0009.2)
3. With a 10-minute timer, a call that lasts past the timer's end leaves the app paused afterwards, with no notification. (F-0009.3)
4. Pressing pause during a call (the in-app button shows play afterwards) keeps the app paused after the call. (F-0009.4)
5. During a call with a timer running, the screen keeps showing the time left, counting down. (F-0009.5)
6. A call that starts during the timer fade-out (under 30 s left) leaves the app paused with no notification after the call, and the noise doesn't come back. (F-0009.6)

**Links:** I-0002, F-0003, F-0004, F-0005

### F-0010 Alarm coexistence
The morning alarm must be clearly audible. The noise keeps playing quietly underneath it.

**Behavior:**
1. When an alarm (or another short sound that takes audio focus temporarily outside a call, see I-0002) starts while playing, the duck factor moves from 1 to about 0.2 over about 1 s and playback continues. The audible level is the output level times the duck factor.
2. When the alarm is dismissed or snoozed and focus returns, the duck factor moves back to 1 over about 3 s.
3. Short "duck" requests (notification sounds, brief navigation prompts) are handled the same way.
4. Ducking never changes the fades or the set volume. A fade-in or timer fade-out keeps running on schedule underneath, and the slider keeps working. So a duck during a 1-minute fade-in doesn't shorten the fade, and a duck during the fade-out doesn't undo it.
5. If Q-0003 shows the alarm isn't clearly audible over the lowered noise on the target phone, the noise instead pauses for the alarm (the details are then settled by revising the definition).
6. The timer keeps running throughout. Pausing while ducked works as normal, and the duck factor resets to 1 for the next play.

**Acceptance criteria:**
1. With noise playing at 100% set volume and the phone's media volume at 50%, the Samsung Clock alarm (at its default volume) is clearly audible over the noise, from the speaker and with Bluetooth headphones. (F-0010.1)
2. While the alarm rings, the noise is audibly quieter but still playing. (F-0010.2)
3. After dismissing the alarm, the noise returns to its previous level. (F-0010.3)
4. A notification sound while playing briefly lowers the noise, which then returns to its level. (F-0010.4)
5. A notification sound halfway through a 1-minute fade-in doesn't shorten the fade: the level is back on the fade's curve after the sound and reaches the set volume at the original end time. (F-0010.5)

**Links:** I-0002, F-0004, F-0005, F-0007, Q-0003

### F-0011 Other-app audio
When another app starts playing audio (music, video, a podcast), the noise pauses and stays paused.

**Behavior:**
1. When another app takes audio focus permanently while playing, the noise pauses with the 1 s pause fade and the timer countdown is cancelled.
2. The noise doesn't resume when the other app stops; the user presses play.
3. The notification stays in its paused state (I-0001).

**Acceptance criteria:**
1. Starting music in another app while the noise plays pauses the noise. (F-0011.1)
2. Stopping the music doesn't restart the noise. (F-0011.2)

**Links:** I-0002, F-0003, F-0005, I-0001

### F-0012 Output disconnect
When headphones or a Bluetooth audio device disconnects, the noise pauses so it doesn't suddenly play from the speaker.

**Behavior:**
1. When the audio output becomes "noisy" (wired headphones unplugged, Bluetooth audio disconnected) while playing, the noise pauses immediately (no fade on the speaker) and the timer countdown is cancelled.
2. Reconnecting the device doesn't resume playback.
3. Connecting a new output device while playing just moves the audio to it.

**Acceptance criteria:**
1. Disconnecting Bluetooth headphones while playing pauses the noise without any sound from the phone's speaker. (F-0012.1)
2. Reconnecting them doesn't restart the noise. (F-0012.2)
3. Unplugging wired headphones (or a USB-C adapter) while playing pauses the noise. (F-0012.3)

**Links:** I-0002, I-0001, F-0003, F-0005

### F-0013 Remembered settings
The last noise type, set volume, timer duration and fade-in toggle are restored whenever the app opens.

**Behavior:**
1. Each setting is saved as soon as it changes.
2. On every launch (including after the process was killed or the phone restarted), the main screen shows the saved values.
3. Before anything has been saved, defaults apply: pink noise, 50% volume, timer Off, fade-in toggle off.
4. Playback state is not remembered: the app always opens paused unless playback is currently running in the background.

**Edge cases and errors:**
- Missing, unreadable or out-of-range stored values fall back to the defaults for those values without a crash (D-0001).
- Settings survive an app update installed over the previous version (DL-0003).

**Acceptance criteria:**
1. After setting brown, 70%, 1 h 30 min and toggle on, force-stopping and reopening the app shows exactly those values. (F-0013.1)
2. A fresh install shows pink, 50%, Off, toggle off. (F-0013.2)
3. After installing a newer APK over the old one, the settings are kept. (F-0013.3)

**Links:** D-0001, S-0001, F-0002, F-0004, F-0005, F-0007

## Screens

### S-0001 Main screen
The only screen. There are no menus, settings pages or navigation.

**Elements (top to bottom, roughly):**
- **Noise picker:** three options, white / pink / brown, with the selected one clearly marked (F-0002).
- **Play/pause button:** big and round, centered, showing a play or pause icon (F-0003).
- **Timer display:** shows "Off", the set duration (`h:mm`), or the time left while playing (F-0005). Tapping it opens the hours/minutes picker (a dialog or bottom sheet) with Off, confirm and cancel.
- **Volume slider:** 1–100% (F-0007).
- **1-minute fade-in toggle:** a labeled switch (F-0004).

**Look:**
- Near-black navy background (dark pixels save battery on OLED).
- Soft, muted blues for the controls; low contrast; no pure or bright white anywhere, including text.
- Rounded, calm shapes.
- No animations while playing (no pulsing, spinning or visualizers). Brief state transitions on tap (e.g. the icon change) are allowed but not required.
- Always dark, regardless of the system light/dark setting.
- Portrait only.
- The status and navigation bars blend into the dark background.

**States:**
- **Paused:** play icon; timer shows the set duration or Off.
- **Playing:** pause icon; timer shows the time left, or Off.
- There is no loading or error state; an audio start failure leaves it in the paused state (F-0001).

**Acceptance criteria:**
1. All five controls are on one screen, with no menus, overflow buttons or extra pages. (S-0001.1)
2. The background is near-black navy (lightness ≤ 10% in HSL), and no element is brighter than 75% HSL lightness, so there's no pure white (#FFFFFF). This applies to the app's own drawing; the system status and navigation bar icons use Android's light-icon style and are exempt. (S-0001.2)
3. Nothing on screen moves while playing, except the timer text changing once a minute (or once a second in the last minute). (S-0001.3)
4. The screen stays dark with the phone's system theme set to light. (S-0001.4)
5. Rotating the phone doesn't rotate the screen. (S-0001.5)
6. Tapping the timer opens the hours/minutes picker; cancelling leaves the timer unchanged. (S-0001.6)
7. The play button is the largest element on screen, at least 96 dp across, and every other control's touch target is at least 48 dp. (S-0001.7)

**Features:** F-0002, F-0003, F-0004, F-0005, F-0006, F-0007, F-0008, F-0009, F-0013
**Links:** NF-0001, NF-0007

## Interfaces

### I-0001 Playback notification and lock-screen control
Kind: event (system media notification / media session).

**Contract:**
- Shown when playback starts. Shows the app name, the noise type and, when a timer runs, the time left (e.g. "Brown noise · 1:23 left"), updated at most once a minute. In the last minute it shows "<1 min left".
- One control: play/pause, which does exactly what the main button does (F-0003).
- Appears in the notification shade and as the lock-screen media control.
- While playing it can't be swiped away.
- While call-interrupted (F-0009) it shows the playing state with the pause control; pressing it does what the in-app button does (F-0003).
- After a pause (manual, F-0011 or F-0012) it stays, showing the paused state, so playback can be resumed from the lock screen; it can then be swiped away.
- It is removed when the timer completes (F-0006, including during a call per F-0009), or when swiped away while paused.
- Tapping the notification body opens the main screen.
- No other actions (no skip, no stop, no timer controls).

**Errors:**
- If notifications are blocked by the user, playback still works in the foreground and background. The media control still appears in the shade and on the lock screen (Q-0005). On the first play, the app asks for notification permission once. Playback starts at the same time and doesn't wait for the answer.

**Acceptance criteria:**
1. While playing, the notification and lock screen show play/pause, and the noise type. (I-0001.1)
2. With a timer running, the notification shows the time left, within a minute of the on-screen value. (I-0001.2)
3. Pausing from the lock screen pauses the noise and the in-app button shows play; pressing play there resumes with a fade-in. (I-0001.3)
4. After the timer completes, the notification is gone. (I-0001.4)
5. With notification permission denied, playback still starts and continues with the screen locked. (I-0001.5)

**Features:** F-0003, F-0005, F-0006, F-0008, F-0009, F-0011, F-0012
**Links:** Q-0005

### I-0002 System audio events
Kind: event (Android audio focus and output-device changes).

**Contract:** how the app reacts to system audio events while playing.

| Event | Reaction |
|---|---|
| Permanent focus loss (another app plays media) | Pause, stay paused (F-0011) |
| Transient focus loss while a phone or VoIP call is active | Pause, resume with fade-in when focus returns (F-0009) |
| Transient focus loss outside a call (alarm, timer) | Duck factor to ~0.2, back to 1 when focus returns (F-0010) |
| Transient "may duck" focus loss (notification, nav prompt) | Duck factor to ~0.2, back to 1 when focus returns (F-0010) |
| Audio becoming noisy (headphones / Bluetooth disconnected) | Pause immediately, stay paused (F-0012) |
| Focus request refused on play | Don't start (F-0003) |

- The app requests audio focus as media playback each time play starts. It holds that request while playing, including while call-interrupted, and releases it when the app becomes paused.
- Because a paused app holds no focus request, it gets no focus-regained events and never resumes on its own. The only automatic resume is the call-interrupted case (F-0009).

**Acceptance criteria:**
1. Each event in the table produces the listed reaction on the S24 FE. (I-0002.1)
2. No event ever starts playback while the user had paused it. (I-0002.2)

**Features:** F-0003, F-0009, F-0010, F-0011, F-0012

## Data

### D-0001 Stored settings
Four values stored locally on the phone in the app's private storage, with no network, accounts or sync.

| Field | Type | Values | Default |
|---|---|---|---|
| `noiseType` | enum | `white`, `pink`, `brown` | `pink` |
| `volume` | integer | 1–100 (percent) | 50 |
| `timerMinutes` | integer | 0 = Off, or 1–720 | 0 |
| `longFadeIn` | boolean | true / false | false |

- Written on every change; read at startup.
- Excluded from cloud backup (no network, no sync).
- **Versioning:** the store carries a schema version (starting at 1). Unknown or invalid values fall back to their default individually; future versions migrate from older ones without losing valid values.

**Acceptance criteria:**
1. The four fields are stored with the listed types, ranges and defaults. (D-0001.1)
2. On a debug build, manually corrupting a stored value (e.g. volume = 500 via `adb shell run-as`) makes the app start with that value's default and the other values intact. (D-0001.2)

**Features:** F-0013

## Non-functional

### NF-0001 Battery
All-night playback must be light on the battery.

**Acceptance criteria:**
1. An 8-hour session with the screen off, timer Off, at 50% set volume and 50% media volume on the S24 FE uses no more than 5% of the battery, as shown for the app in Android's battery settings. (NF-0001.1)
2. While paused, the app holds no wake lock, open audio stream or running countdown (checked with `adb shell dumpsys power` and `dumpsys audio`), and 1 hour paused shows 0% for the app in battery settings. (NF-0001.2)
3. Nothing on the playing screen redraws more than once per second (once per minute outside the last minute). (NF-0001.3)

**Links:** F-0001, F-0008, S-0001, Q-0001

### NF-0002 Audio stability
Playback must run all night without glitches or being killed.

**Acceptance criteria:**
1. An 8-hour session with the screen off plays continuously, with the app's battery setting at its default, or at a setting documented in the README and the release notes if Q-0002 shows one is required. (NF-0002.1)
2. A recording of at least 1 hour, made with the screen off, has no dropouts, clicks or level jumps. (NF-0002.2)
3. Brown noise played for 8 hours keeps a stable level and character, with no drift or growing rumble. (NF-0002.3)

**Links:** F-0001, F-0008, Q-0002

### NF-0003 Privacy: no network
The app has no network access and collects nothing.

**Acceptance criteria:**
1. The merged manifest declares no `INTERNET` or `ACCESS_NETWORK_STATE` permission; App info lists no network permission. (NF-0003.1)
2. The app includes no ads, analytics, crash-reporting or account SDKs (checked against the dependency list). (NF-0003.2)
3. The app requests only the permissions playback needs: foreground media service, notifications, wake lock if needed, and phone-state access only if Q-0003 shows it's needed to tell a call from an alarm. (NF-0003.3)

**Links:** Q-0003

### NF-0004 Platform
The phone and Android versions the app runs on.

**Acceptance criteria:**
1. The app targets Android 17 and its minimum version is Android 13. (NF-0004.1)
2. It installs and passes the feature checks on the Samsung Galaxy S24 FE with Android 17 / One UI. (NF-0004.2)
3. It installs and plays on an Android 13 emulator. (NF-0004.3)

### NF-0005 Free and open-source tooling
No paid tools or services are needed to build or ship the app.

**Acceptance criteria:**
1. Every build tool, library and service used is free and open-source, except the user's own GitHub account and its free Actions minutes, and the Android SDK platform and build-tools (free, under the Android SDK License, no account needed). (NF-0005.1)
2. Building the APK needs no paid service or account other than GitHub. (NF-0005.2)

### NF-0006 APK size
The app stays tiny.

**Acceptance criteria:**
1. The release APK is 10 MB or smaller. (NF-0006.1)

### NF-0007 Accessibility
The screen works with TalkBack.

**Acceptance criteria:**
1. With TalkBack on, every control on S-0001 announces a meaningful label and state (e.g. "Play", "Pink noise, selected", "Volume, 50 percent", "Timer, 1 hour 30 minutes", "One-minute fade-in, off"). (NF-0007.1)

**Links:** S-0001

## Delivery

### DL-0001 GitHub release workflow
The code lives in a repo on the user's GitHub. A GitHub Actions workflow builds and publishes the APK on release.

**Behavior:**
1. Pushing a tag of the form `v<X.Y.Z>` triggers the workflow.
2. It builds a signed release APK (DL-0002), with the version name taken from the tag and a version code that increases with each release: X*1000000 + Y*1000 + Z for `v<X.Y.Z>`.
3. It creates the GitHub release for that tag (or uses it if it exists) and attaches the APK.
4. If the build fails, no APK is attached and the workflow run shows the failure.
5. A tag of the form `spike-v<X.Y.Z>` builds the same way, but creates a pre-release, and the APK's application ID gets a `.spike` suffix, so it installs next to the real app.
6. A `v*` tag whose commit isn't on main fails the run; `spike-v*` tags are exempt.
7. Tags must be strict `X.Y.Z`: no leading zeros, Y and Z at most 999 (so version codes never overlap), and not 0.0.0.
8. Before publishing, the workflow checks the APK's application ID and version against the tag, and that it requests no network permission.
9. The release carries a `.sha256` checksum file next to the APK, and GitHub's generated release notes.

**Acceptance criteria:**
1. Pushing a `v<X.Y.Z>` tag produces a GitHub release with the APK attached, without any manual step. (DL-0001.1)
2. The installed app's version (App info) matches the tag. (DL-0001.2)
3. A failing build doesn't publish an APK. (DL-0001.3)

**Links:** DL-0002, Q-0004

### DL-0002 APK signing
Release APKs are signed with one stable key, so each update installs over the previous one.

**Behavior:**
1. The keystore and its passwords are kept in GitHub secrets, never in the repo.
2. Every release is signed with the same key.
3. If the secrets are missing, the workflow fails instead of producing an unsigned or debug-signed APK.
4. The workflow pins the release certificate's SHA-256 digest and refuses any APK signed with a different or additional certificate.

**Acceptance criteria:**
1. The repo contains no keystore or passwords. (DL-0002.1)
2. Two consecutive releases are signed with the same certificate (e.g. checked with `apksigner verify --print-certs`). (DL-0002.2)
3. Removing the signing secrets makes the workflow fail. (DL-0002.3)

**Links:** Q-0004

### DL-0003 Sideload install
The user downloads the APK from the release and installs it by hand.

**Acceptance criteria:**
1. The APK downloaded from a GitHub release installs on the S24 FE via the system installer. (DL-0003.1)
2. Installing a newer release's APK over an older one succeeds without uninstalling, and keeps the settings (F-0013.3). (DL-0003.2)

## Success criteria
From `idea.md`, each mapped to the entries that satisfy it.

| Success criterion | Entries |
|---|---|
| The APK from the GitHub release installs on the S24 FE. | DL-0001, DL-0003, NF-0004 |
| Each noise type plays and sounds distinct, with no clicks or loop seams. | F-0001, F-0002 |
| Pressing play fades in over about 3 s, or about 1 minute with the toggle on. | F-0004 |
| A 5-minute timer fades out and stops on time with the screen locked. | F-0005, F-0006, F-0008 |
| Playback survives 8 hours with the screen off and uses ≤5% battery, as shown in Android's battery settings. | NF-0001, NF-0002 |
| A phone call pauses the noise and it resumes afterwards. The morning alarm is clearly audible. Unplugging headphones pauses playback. | F-0009, F-0010, F-0012, I-0002 |
| After the app restarts, the last noise type, volume, timer duration and fade-in setting are restored. | F-0013, D-0001 |
| App info shows no internet permission. | NF-0003 |

## Out of scope
From `idea.md`:
- Recorded or nature sounds (rain, ocean, fan).
- Timer presets, or stopping at a clock time.
- A home-screen widget.
- Settings pages and menus.
- A Play Store release.
- Accounts, ads, analytics and any network access.
- Decorative visuals (starry sky, moon) and animations.

Excluded while writing the definition:
- Landscape orientation and a light theme.
- Timer or noise-type controls in the notification (play/pause only).
- Auto-resume after headphones reconnect or after another app's audio stops.
- Layout support for the largest system font sizes (TalkBack labels only).
- Remembering playback across reboots or process death.

## Open questions

### Q-0001 Which stack and audio approach keeps all-night playback lightest on battery?
E.g. Kotlin with a low-latency/low-power audio path (AAudio/Oboe with large buffers, or AudioTrack), and how the noise is generated cheaply.
**Affects:** F-0001, F-0008, NF-0001, NF-0006
**Resolved:** Kotlin with platform Views and no AndroidX (the release APK is about 31 KB). Audio is AudioTrack with `PERFORMANCE_MODE_POWER_SAVING`, float stereo at the native rate, about 1 s of buffer filled in 250 ms blocking writes. AAudio/Oboe gives no power gain. Generation is pure Kotlin: xorshift white, Kellet pink, leaky-integrator brown, level-matched by K-weighting. Background playback is a `mediaPlayback` foreground service with a platform MediaSession. Tests: JVM unit tests for the DSP, Robolectric for the service, and manual checks on the device. (W-0001)

### Q-0002 Can generated noise run 8 hours without glitches, and will Samsung's battery optimization kill the background playback?
Includes whether the user must set the app's battery usage to "Unrestricted" on One UI.
**Affects:** F-0008, NF-0002
**Resolved:** yes. On the S24 FE (One UI, Android 17), the app played all night with the screen off at the default battery setting; no "Unrestricted" setting is needed. (W-0003 spike and v0.0.3, user check 2026-11-29)

### Q-0003 On Android 17 / One UI, does the alarm stay clearly audible over the lowered noise, or must the noise pause?
Also: what audio focus the Samsung Clock alarm actually requests, so I-0002 can tell an alarm from a call.
**Affects:** F-0009, F-0010, I-0002, NF-0003
**Resolved:** the Samsung Clock alarm is clearly audible over the noise on the S24 FE, even at full noise level (v0.0.3 doesn't duck yet), so the noise doesn't need to pause for alarms; ducking per F-0010 stays. The exact focus type the alarm requests isn't recorded yet; M-0004's focus handling logs it and tells a call from an alarm by the audio mode. (user check 2026-11-29)

### Q-0004 How should the release workflow sign the APK so updates install over the previous version?
E.g. a base64 keystore in GitHub secrets decoded at build time.
**Affects:** DL-0001, DL-0002
**Resolved:** a PKCS12 release keystore kept outside the repo (backed up by the user), stored base64-encoded with its passwords in GitHub secrets (`WN_*`). The workflow decodes it at build time, and fails if a secret is missing or the APK's signer differs from the pinned certificate. (W-0002)

### Q-0005 Does the media notification still appear when notification permission is denied?
On Android 13+, media-session notifications may be exempt from the notification permission. The answer decides whether I-0001's control survives a denied permission, and whether the app needs to ask at all.
**Affects:** I-0001, NF-0003
**Resolved:** yes. With notification permission denied, the media control still appears in the shade and on the lock screen. The app asks once on first play and doesn't depend on the answer. (v0.0.3, user check 2026-11-29)
