---
id: W-0018
title: Interruptions covering calls, alarms and ducking, other apps, and disconnected outputs
type: build
status: todo
effort: high
priority: normal
sprint: sprint-0004
covers: [I-0002, F-0003.5, F-0009, F-0010, F-0011, F-0012]
from_notes: [N-0034]
depends_on: [W-0017]
files: [app/src/main/kotlin/io/github/markotranda/whitenoise/playback/, app/src/test/kotlin/io/github/markotranda/whitenoise/playback/, app/src/main/AndroidManifest.xml]
---

I-0002's table, in the playback layer. Today, transient focus losses are ignored, only a permanent loss pauses, and nothing listens for outputs becoming noisy.

## Requirements
- **Transient loss during a phone or VoIP call (F-0009):**
  - Tell a call from an alarm by the audio mode (`MODE_RINGTONE`, `MODE_IN_CALL`, `MODE_IN_COMMUNICATION`), without the phone-state permission unless that proves impossible (NF-0003.3).
  - Fade to silence over about 1 s, then enter **call-interrupted**: it counts as playing, keeps the focus request, and the countdown keeps running.
  - On focus gain, resume with a full fade-in from silence (W-0016's variant), at the current fade-in length.
  - The timer's interplay with calls:
    - at or under 30 s left when the call starts, or reaching 30 s during the call: the session ends like a timer completion: paused, focus released, notification removed, nothing resumes (F-0009.3, F-0009.6);
    - pause during the call: a normal pause (F-0009.4);
    - a permanent loss or noisy output during the call: a normal pause.
- **Transient loss outside a call, and "may duck" losses (F-0010):** the duck factor goes to about 0.2 over about 1 s and back to 1 over about 3 s on gain. The fades, the slider and the timer run underneath. A pause while ducked resets the duck factor for the next play.
- **Permanent loss (F-0011):** pause with the 1 s fade, cancel the timer, keep the notification paused, never resume. This partly exists; make it complete.
- **Becoming noisy (F-0012):**
  - On `ACTION_AUDIO_BECOMING_NOISY` while playing, pause **immediately** with no fade on the speaker: hard stop and flush, cancel the timer.
  - Reconnecting doesn't resume. A new output device while playing just moves the audio.
- **I-0002.2, never resume a user pause:** while paused, the media session must not start playback from a headset or car PLAY on its own, unless that's the lock-screen control the user presses. Review `MediaSessionBridge`; the definition wants a paused app with no focus request never to resume automatically.
- **Refused focus on play (F-0003.5):** keep that behavior.
- **Mid-play write failure (N-0034):** handle it deliberately. No crash, the state shows paused, the notification behaves as after a pause, and the rule is stated in the Result.
- **Logging:** log each focus change with its type and the audio mode, so the Samsung Clock alarm's request is recorded on the device (completes Q-0003).

## Acceptance criteria
- Controller tests with fake focus, mode and noisy events, one per I-0002 table row (I-0002.1, logic part), plus:
  - a call during the fade-out ends the session (F-0009.6);
  - a call past the timer's end leaves it paused with no notification (F-0009.3);
  - pause during a call stays paused (F-0009.4);
  - a duck during a 1-minute fade-in doesn't shorten it (F-0010.5);
  - noisy pauses with no fade (F-0012);
  - a permanent loss never resumes (F-0011.2);
  - no event starts playback while paused (I-0002.2).
- Manual checks at the review on the S24 FE:
  - an incoming call: silent while ringing, resumes after (F-0009.1, F-0009.2);
  - the alarm is audible and ducked, then restored (F-0010.1–F-0010.3);
  - a notification sound ducks briefly (F-0010.4);
  - music in another app pauses it, and stopping the music doesn't resume (F-0011);
  - Bluetooth or wired headphones off pauses with no speaker sound, and reconnecting doesn't resume (F-0012).
