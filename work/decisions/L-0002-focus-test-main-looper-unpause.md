---
id: L-0002
title: May AndroidAudioFocusTest drop its main-looper pause/unPause lines?
asked_by: W-0011
type: test-dispute
status: open
files: [app/src/test/kotlin/io/github/markotranda/whitenoise/playback/AndroidAudioFocusTest.kt]
used_by: [W-0011]
created: 2026-11-29
---

## Question
The test `a loss posted before abandon but delivered after is dropped` (lines 115–126) calls `shadowOf(Looper.getMainLooper()).pause()` and later `unPause()`. In Robolectric's PAUSED looper mode, `unPause()` on the main looper always throws `UnsupportedOperationException: main looper cannot be unpaused`, so the test can't pass against any implementation.

Options:
- (a) Delete the two lines and change nothing else. The main looper already holds posted work until `idle()`, so the test still checks that a loss fired before `abandon()` and delivered after it is dropped.
- (b) Keep the test as it is; it fails on every run.

The asker recommends (a).
