---
id: L-0002
title: AndroidAudioFocusTest drops its main-looper pause/unPause lines; AndroidAudioFocus stays as it is
asked_by: W-0011
type: test-dispute
kind: implementation
outcome: answer
decided_by: lead-developer
status: decided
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

## Decision
The test is wrong; the code stays as it is. A fresh test writer deletes only lines 120 and 123 (`shadowOf(Looper.getMainLooper()).pause()` and `.unPause()`) in `a loss posted before abandon but delivered after is dropped`, and changes nothing else.

## Reasoning
- **The throw:** Robolectric 4.18.1, the pinned version, throws "main looper cannot be unpaused" in the default PAUSED mode, so the test can't pass against any implementation.
- **The test stays meaningful:** without the lines, the listener's `handler.post` is still held until `idle()`. The loss is queued before `abandon()` and runs after it, and only the `current === request` check drops it. An implementation without that check would fail.
- **It's an implementation decision:** nothing a user sees changes, and it's two lines to reverse.
- **Not a repeat dispute:** L-0001 was about another file.
