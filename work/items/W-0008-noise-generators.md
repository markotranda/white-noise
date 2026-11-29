---
id: W-0008
title: Noise generators for white, pink and brown that are level-matched, never clip and stay stable for 8 hours
type: build
status: done
effort: medium
priority: normal
sprint: sprint-0003
covers: [F-0001.3, F-0001.4, F-0001.5, F-0002.5]
from_notes: []
depends_on: []
files: [app/src/main/kotlin/io/github/markotranda/whitenoise/audio/NoiseGenerator.kt, app/src/main/kotlin/io/github/markotranda/whitenoise/audio/NoiseType.kt, app/src/test/kotlin/io/github/markotranda/whitenoise/audio/NoiseAnalysis.kt, app/src/test/kotlin/io/github/markotranda/whitenoise/audio/NoiseGeneratorTest.kt, app/src/test/kotlin/io/github/markotranda/whitenoise/audio/NoAudioAssetsTest.kt, app/build.gradle.kts]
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

## Plan

### Approach
Port the spike's `dsp/Noise.kt` (branch `explore/W-0001-spike`) into the app's `audio` package as one final class, `NoiseGenerator`, plus the `NoiseType` enum. The class is pure Kotlin with no Android imports. Unlike the spike, which used one virtual `Generator.next()` per sample, it keeps all the state in primitive fields:
- two xorshift64* states (L and R);
- for pink, seven state variables per channel (Kellet's six poles plus the one-sample delayed tap `b6`);
- for brown, one integrator per channel.

`fill` picks the type once per call and then runs a tight loop for that type, so the loop can't allocate or box anything. A generator is used from one thread only (the audio thread) and isn't thread-safe.

- **Random source:** xorshift64* as in the spike, with the top 24 bits mapped to uniform [-1, 1). Its period is 2^64−1, so nothing repeats (F-0001 behavior 2). The two channel seeds are derived from the one `seed` with splitmix64 and forced non-zero, so L and R are decorrelated (stereo, as W-0001 §3 recommends).
- **Algorithms:**
  - White: uniform.
  - Pink: Kellet's "refined" filter, with the spike's coefficients.
  - Brown: the leaky integrator `y = a·y + (1−a)·w`, `a = exp(−2π·20/fs)`, in float state (W-0001 found float and double identical over 8 h). The leak bounds the DC gain, so no extra DC blocker is needed.
- **Level matching:** the gain is part of the generator: `gain = 10^((TARGET_DBK − rawDbk(type)) / 20) · rateFactor(type, fs)`.
  - `rawDbk(type)` is the raw (gain 1) generator's K-weighted level at 48 kHz, **band-limited to the audible band, ≤ 20 kHz**. It's measured once by a calibration test, about −1.78 / +5.05 / −39.70 dB(K) for white, pink and brown, and written in as constants.
  - `TARGET_DBK = −24.0` is the one named constant that the ear check (N-0011) tunes.
- **Any sample rate:** per-Hz power in the audible band scales differently with fs for each type.
  - White, and brown driven by it: as 1/fs.
  - Kellet pink: independent of fs, because its poles sit at fixed digital frequencies.

  So white and brown get `rateFactor = sqrt(fs / 48000)` and pink gets 1. Their audible-band K-weighted levels then match the 48 kHz calibration at any rate whose Nyquist is ≥ 20 kHz. The plan reviewer checked this numerically: the levels agree within 0.02 dB at 44.1, 48 and 96 kHz.
- **Headroom:** brown sets the ceiling (W-0001: −2.7 dBFS over 8 h). The tests assert the peak stays below −1 dBFS (0.891), stricter than the AC's 1.0, for:
  - each type;
  - every 50/50 pair;
  - an equal three-way mix (W-0009 may fade more than two types at once).

  A mix whose gains sum to 1 can't exceed the largest single peak. The generator doesn't clamp, because a clamp would hide a headroom regression from the tests.
- **Mixing** stays out of this class. `fill` writes one type's level-matched stream. W-0011 owns the per-type scratch buffers and multiplies them by W-0009's gains.
- **Slow tests:** in `app/build.gradle.kts`, `testOptions.unitTests.all` gets `it.systemProperty("slow", providers.gradleProperty("slow").getOrElse("false"))`, as in the spike. Run them with `./gradlew testDebugUnitTest -Pslow=true`. Plain `test` would run them twice, for debug and release.

### Interface
```kotlin
package io.github.markotranda.whitenoise.audio

enum class NoiseType { WHITE, PINK, BROWN }

/** Not thread-safe: one audio thread. */
class NoiseGenerator(val type: NoiseType, val sampleRate: Int, seed: Long = DEFAULT_SEED) {
    // require(sampleRate in MIN_SAMPLE_RATE..MAX_SAMPLE_RATE) else IllegalArgumentException

    /**
     * Writes [frames] stereo frames, interleaved L,R, into out[offset until offset + 2*frames].
     * Level-matched: the K-weighted level up to 20 kHz equals TARGET_DBK (±0.5 dB) at any rate
     * from 44.1 kHz up. Volume is not applied. Continues the stream from the previous call.
     * No allocation.
     * require(offset in 0..out.size && frames in 0..(out.size - offset) / 2), overflow-safe
     */
    fun fill(out: FloatArray, frames: Int, offset: Int = 0)

    companion object {
        const val CHANNELS = 2
        const val TARGET_DBK = -24.0          // one constant for the ear check (N-0011)
        const val LEVEL_BAND_HZ = 20_000.0    // level matching is over the audible band
        const val BROWN_CORNER_HZ = 20.0
        const val CALIBRATION_RATE = 48_000
        const val MIN_SAMPLE_RATE = 8_000
        const val MAX_SAMPLE_RATE = 384_000
        const val DEFAULT_SEED = 0x5EED_1234L
        /** Level-match gain for [type] at [sampleRate], already applied inside fill. */
        fun gain(type: NoiseType, sampleRate: Int): Float
        /** Raw (gain 1) K-weighted level of [type] at 48 kHz, ≤ 20 kHz, in dB. For the calibration test. */
        internal fun rawDbk(type: NoiseType): Double
    }
}
```
Generators with the same type, rate and seed produce identical streams. A test measures a raw level as `measured(fill output) − 20·log10(gain(type, fs))`.

### Files
- `app/src/main/kotlin/io/github/markotranda/whitenoise/audio/NoiseType.kt`: the enum.
- `app/src/main/kotlin/io/github/markotranda/whitenoise/audio/NoiseGenerator.kt`: the generator, the PRNG and the gains.
- `app/src/test/kotlin/io/github/markotranda/whitenoise/audio/NoiseAnalysis.kt`: test helpers ported from the spike's `Analysis.kt`:
  - FFT and Welch PSD on one channel of `fill` output;
  - octave-band slope;
  - K-weighted level with an upper band limit. The 48 kHz biquads are evaluated at the physical frequency, so `require(upperHz <= 24000)`, because their response repeats every 48 kHz.
- `app/src/test/kotlin/io/github/markotranda/whitenoise/audio/NoiseGeneratorTest.kt`: spectral, level, peak, stability, decorrelation, determinism, allocation and argument tests.
- `app/src/test/kotlin/io/github/markotranda/whitenoise/audio/NoAudioAssetsTest.kt`: the F-0001.4 check.
- `app/build.gradle.kts`: passes the `slow` system property to unit tests.

### Tests
- **F-0001.3, slopes:** the octave-band least-squares slope from 50 Hz to 12.8 kHz on the left channel is 0, −3 and −6 dB/oct ±0.5 for white, pink and brown. It's checked at 44.1, 48 and 96 kHz.
- **F-0002.5, level match:** at 48 kHz, the K-weighted levels up to 20 kHz are within 0.5 dB of each other, and each is within 0.5 dB of `TARGET_DBK`. The same holds at 44.1 kHz and 96 kHz.
- **Calibration:** prints each type's raw dB(K), full band and ≤ 20 kHz, and asserts that `rawDbk(type)` is within 0.2 dB of the measured value, so a filter change without recalibration fails.
- **F-0001.5, peaks (default):** all three types run side by side in 250 ms `fill` chunks, checked sample by sample on both channels:
  - 10 minutes at 48 kHz: each type, `0.5·a + 0.5·b` for every pair, and `(a + b + c)/3`, all have a peak < 0.891.
  - 1 minute each at 44.1 kHz and 96 kHz, with the same checks.
- **F-0001.5, peaks (slow, `-Pslow=true`):** the same over 8 hours at 48 kHz.
- **NF-0002.3, brown stability (slow):** 8 hours of brown at 48 kHz, on each channel:
  - The spread of the hourly RMS level is < 0.1 dB. Brown's power is almost all below 100 Hz, so this also catches growing rumble.
  - |hourly DC mean| < 0.002. The expected noise is about 0.00026, so this is about 7σ.
- **F-0001.4, no audio assets:** run from the module directory, it fails if `src` isn't found. It walks every source set under `src` except `test` and `androidTest`. It fails on any file that either:
  - has an audio extension (wav, mp3, ogg, oga, opus, flac, m4a, aac, amr, awb, mid, midi, xmf, mxmf, rtttl, rtx, ota, imy, 3gp, mp4, mkv, webm); or
  - lies under a `res/raw*` or `assets` directory and starts with an audio signature: RIFF…WAVE, ID3, OggS, fLaC, MThd, or `ftyp` at offset 4.
- **Requirements:**
  - **Decorrelated stereo:** for white, |r(L, R)| < 0.01 over 1 M frames (σ ≈ 0.001). For pink and brown, which are strongly autocorrelated, the same bound is applied to the first differences of L and R.
  - **Determinism:** the same seed gives identical output, and a different seed gives different output.
  - **Continuity:** a `fill` in chunks equals one big `fill`.
  - **Offset:** `fill` with an offset writes only its range.
  - **Bad arguments:** a rate outside 8 k to 384 k, a negative offset or frames, a range past the end, and a huge `frames` that would overflow `2*frames` all throw `IllegalArgumentException`.
  - **Allocation-free:** for each type, after warm-up, 400 `fill` calls of 250 ms allocate < 1 KB on the current thread, measured with `com.sun.management.ThreadMXBean.getThreadAllocatedBytes`. The test is skipped with `assumeTrue` unless the measurement is supported and enabled.

### Decisions
- **Stereo**, two decorrelated channels, per W-0001 §3. *Convention:* the item says to follow W-0001.
- **Level is measured over the audible band, ≤ 20 kHz, not full-band BS.1770.** Two reasons:
  - Full-band K-weighting counts inaudible ultrasonic content under its high-shelf boost. At 48 kHz that makes white read 0.8 dB louder than it sounds, and 3 dB louder at 96 kHz.
  - A band-limited measure is the only one that stays comparable across sample rates.

  The spike's full-band 48 kHz gains change by about +0.8 dB for white and negligibly for pink and brown. *Convention*: the gains are constants, so this is cheap to reverse, and the ear check judges it at the review anyway.
- **Sample-rate compensation:** `sqrt(fs/48000)` for white and brown, none for pink. *Convention*: it follows from the maths, and a cross-rate test checks it. Calibration stays at 48 kHz, because the K-weighting coefficients are for 48 kHz.
- **Accepted rates are 8 k to 384 k**, a sanity range that doesn't throw on a real device rate. The level match is guaranteed and tested from 44.1 kHz up. Below that, the audible band is cut and white comes out quieter. *Convention.*
- **`TARGET_DBK` plus raw per-type levels**, instead of three hard-coded gains, so changing one constant retunes all three types (requirement). *Convention.*
- **Splitmix64 channel-seed derivation** replaces the spike's `seed*31+7`. The streams differ from the spike's, so W-0001's −2.7 dBFS brown peak is re-measured, not assumed. *Convention.*
- **Headroom is asserted at −1 dBFS (0.891)**, stricter than the AC's 1.0, following W-0001's margin. *Convention.*
- **No clamp in the generator**, and no volume or mixing: those belong to W-0009 (gains) and W-0011 (final mix and any safety clamp). W-0011 owns the scratch buffers. *Convention*, per the item split.
- **Fixed default seed**, so output is deterministic. *Convention*; W-0011 may pass any seed.
- **NF-0002.3 is not added to `covers`.** It's an 8-hour on-device listening criterion. This item's slow test supports it, but doesn't cover it.
- **The `-Pslow` wiring** in `app/build.gradle.kts` is in `files`, because the AC requires it.

### Risks
- If the ear check raises `TARGET_DBK` by more than about 1.4 dB (measured 8-hour brown peak: −2.40 dBFS), brown's 8-hour peak passes −1 dBFS. The peak tests then fail, as intended. W-0001's remedy is to raise the brown corner to 30–40 Hz.
- The 8-hour slow tests take minutes. They run only with `-Pslow=true`.
- W-0010 (settings), built in parallel, stores the noise type and may want this `NoiseType` enum, which isn't on main yet.

## Result

Branch `w/W-0008-noise-generators` (3 commits). It merges cleanly onto the current main.

**What was built:**
- `audio/NoiseType.kt` and `audio/NoiseGenerator.kt`: pure Kotlin stereo generators.
  - **Random source:** xorshift64*, with L and R seeded through splitmix64.
  - **Types:** pink is the Kellet refined filter; brown is a 20 Hz leaky integrator.
  - **Level matching:** K-weighted over the audible band (≤ 20 kHz) to `TARGET_DBK = −24`. White and brown get `sqrt(fs/48k)` sample-rate compensation.
  - **`fill`:** allocation-free, and overflow-safe in its argument checks.
- Tests in `app/src/test/.../audio/`:
  - `NoiseAnalysis.kt` (helpers);
  - `NoiseGeneratorTest.kt` (21 tests);
  - `NoAudioAssetsTest.kt` (2 tests).
- `app/build.gradle.kts` passes `-Pslow=true` to the tests (run with `./gradlew testDebugUnitTest -Pslow=true`).

**Checks, all run:** `testDebugUnitTest lint assembleDebug` passes (35 tests, 2 slow ones skipped), and lint reports no issues. The red check before the implementation gave 19 failed, 2 passed (the no-audio check and its detector self-test) and 2 skipped. The slow run (2 min) passes.

| Check | Measured |
|---|---|
| Slopes, 50 Hz–12.8 kHz | white 0.02, pink −3.00, brown −5.91 dB/oct at 48 kHz; within 0.05 of these at 44.1 and 96 kHz |
| K-weighted levels ≤ 20 kHz | −24.00 / −23.98 / −23.89 dB at 48 kHz; same within 0.02 dB at 44.1 and 96 kHz |
| Peak, 8 h at 48 kHz | white −22.2, pink −9.0, brown −2.40 dBFS |
| Peak, worst mix over 8 h | pink+brown 50/50, −5.3 dBFS |
| Brown, 8 h | hourly RMS spread 0.03 dB; worst hourly DC 0.0004 |
| Allocation in 400 fills | 0 bytes |

**Deviations and notes:**
- The calibration constants are the exact transfer-function values. The build reviewer computed them independently and they agree within 0.01 dB. The test's single-seed estimate differs by up to 0.11 dB for brown, which is inside its 0.2 dB tolerance.
- **Headroom:** brown's 8-hour peak of −2.40 dBFS leaves about 1.4 dB before the −1 dBFS margin. Raising `TARGET_DBK` further means raising the brown corner as well (Risks).
- `NoAudioAssetsTest` scans the module's own source sets, which is what the AC asks for. Audio coming in through dependency AARs would only show up in an APK-level check. The app has no dependencies, so this is noted rather than built.

## Merge note
Touched `app/build.gradle.kts` outside its declared `files` (it passes `-Pslow=true` to the tests). Listed for the sprint review.
