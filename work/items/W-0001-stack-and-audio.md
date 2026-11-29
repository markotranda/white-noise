---
id: W-0001
title: Pick the stack, audio path and test strategy, and set up a local toolchain
type: explore
status: todo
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
