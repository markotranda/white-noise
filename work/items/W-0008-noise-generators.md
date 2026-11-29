---
id: W-0008
title: Noise generators for white, pink and brown that are level-matched, never clip and stay stable for 8 hours
type: build
status: todo
effort: medium
priority: normal
sprint: sprint-0003
covers: [F-0001.3, F-0001.4, F-0001.5, F-0002.5]
from_notes: []
depends_on: []
files: [app/src/main/kotlin/io/github/markotranda/whitenoise/audio/NoiseGenerator.kt, app/src/main/kotlin/io/github/markotranda/whitenoise/audio/NoiseType.kt, app/src/test/kotlin/io/github/markotranda/whitenoise/audio/]
---

Real-time generators for the three noise types, in pure Kotlin with no Android dependencies, so they're testable on the JVM. Port them from W-0001's findings (§3) and the scratch code on local branch `explore/W-0001-spike`:
- **Random source:** xorshift64*.
- **White:** uniform.
- **Pink:** Kellet filter.
- **Brown:** leaky integrator with a 20 Hz corner.
- **Level matching:** K-weighted (BS.1770) to a common target.

## Requirements
- A `NoiseType` enum (`WHITE`, `PINK`, `BROWN`) and a generator that fills a float buffer (stereo-interleaved or mono duplicated, as W-0001 recommends) at any sample rate.
- Continuous generation, with no loops or tables that repeat (F-0001 behavior 2).
- The level-match gains are part of the generator, so all three types come out at the same loudness (F-0001 behavior 3).
- Peak headroom is large enough that the output never reaches ±1.0, including a linear crossfade of two types (F-0002 behavior 2, N-0004).
- Brown noise doesn't drift into DC offset or low-frequency runaway over 8 hours.
- Allocation-free in the fill loop (it runs on the audio thread).
- W-0001 flagged that -24 LUFS might be too quiet at full media volume. Keep the target level in one named constant, so the ear check (N-0011) can tune it.

## Acceptance criteria
- A JVM test measures the spectral slopes: white about 0 dB/oct, pink about -3 dB/oct, brown about -6 dB/oct, within ±0.5 dB/oct (F-0001.3).
- No audio sample files are in the app (F-0001.4). A test or build check confirms that `res/raw` and `assets` contain no audio.
- The peak over a long run of each type, and of a linear 50/50 crossfade of any two types, stays below 1.0 (F-0001.5). The 8-hour runs go behind `-Pslow=true`, as in W-0001; a shorter version runs by default.
- The K-weighted levels of the three types are within 0.5 dB of each other (F-0002.5, objective part; the ear check is at the review).
- Brown over 8 hours (slow test): the hourly level varies by less than 0.1 dB, and the DC mean stays near 0.
