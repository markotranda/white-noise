---
id: W-0008
title: Noise generators for white, pink and brown that are level-matched, never clip and stay stable for 8 hours
type: build
status: planned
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
Port the spike's `dsp/Noise.kt` (branch `explore/W-0001-spike`) into the app's `audio` package as one final class, `NoiseGenerator`, plus the `NoiseType` enum. The class is pure Kotlin with no Android imports. Unlike the spike, which used one virtual `Generator.next()` per sample, it keeps all the state in primitive fields: two xorshift64* states (L and R), seven Kellet poles per channel for pink, and one integrator per channel for brown. `fill` picks the type once per call and then runs a tight loop for that type. That way the fill loop can't allocate or box anything.

- **Random source:** xorshift64* as in the spike, top 24 bits mapped to uniform [-1, 1). Its period is 2^64−1, so nothing repeats (F-0001 behavior 2). The two channel seeds are derived from the one `seed` with splitmix64 and forced non-zero, so L and R are decorrelated (stereo, as W-0001 §3 recommends).
- **Algorithms:** white is uniform; pink is Kellet's "refined" 7-pole filter (the spike's coefficients); brown is the leaky integrator `y = a·y + (1−a)·w` with `a = exp(−2π·20/fs)`, in float state (W-0001 found float and double identical over 8 h). The leak bounds the DC gain, so no extra DC blocker is needed.
- **Level matching:** the gain is part of the generator: `gain = 10^((TARGET_DBK − RAW_DBK[type]) / 20) · rateFactor(type, fs)`. `RAW_DBK` is each raw generator's K-weighted level at 48 kHz. It's measured once by a calibration test (the spike gives white about −0.95, pink about +5.27, brown about −39.54 dB(K); re-measured on the ported code and written in as constants). `TARGET_DBK = −24.0` is the one named constant that the ear check (N-0011) tunes.
- **Any sample rate:** per-Hz power in the audible band changes with fs differently for each type. For uniform white, and for brown driven by it, it scales as 1/fs. For Kellet pink, whose poles sit at fixed digital frequencies, it's independent of fs. So white and brown get `rateFactor = sqrt(fs / 48000)` and pink gets 1. Their audible-band spectra, and with that the K-weighted level, then match the 48 kHz calibration at 44.1, 96 kHz and so on. Without it, white and brown would sit 3 dB below pink at 96 kHz.
- **Headroom:** brown sets the ceiling (W-0001: −2.7 dBFS over 8 h). The tests assert the peak stays below −1 dBFS (0.891), which is stricter than the AC's 1.0. A linear 50/50 crossfade can't exceed the larger of the two peaks, and the tests check that on real streams too. The generator doesn't clamp: a clamp would hide a headroom regression from the tests.
- **Slow tests:** `app/build.gradle.kts` passes `-Pslow=true` into the test JVM as the system property `slow`, as the spike did (one line in `testOptions.unitTests.all`).

### Interface
```kotlin
package io.github.markotranda.whitenoise.audio

enum class NoiseType { WHITE, PINK, BROWN }

class NoiseGenerator(val type: NoiseType, val sampleRate: Int, seed: Long = DEFAULT_SEED) {
    // require(sampleRate > 0)

    /**
     * Writes [frames] stereo frames, interleaved L,R, into out[offset until offset + 2*frames].
     * Level-matched (K-weighted level = TARGET_DBK at any rate), volume not applied.
     * Continues the stream from the previous call. No allocation.
     * require(frames >= 0 && offset >= 0 && offset + 2*frames <= out.size)
     */
    fun fill(out: FloatArray, frames: Int, offset: Int = 0)

    companion object {
        const val CHANNELS = 2
        const val TARGET_DBK = -24.0          // one constant for the ear check (N-0011)
        const val BROWN_CORNER_HZ = 20.0
        const val CALIBRATION_RATE = 48_000
        const val DEFAULT_SEED = 0x5EED_1234L
        /** Level-match gain for [type] at [sampleRate] (already applied inside fill). */
        fun gain(type: NoiseType, sampleRate: Int): Float
    }
}
```
Generators of the same type, rate and seed produce identical streams, which keeps the tests deterministic. W-0011 keeps one generator per type and mixes the buffers with W-0009's gains.

### Files
- `app/src/main/kotlin/io/github/markotranda/whitenoise/audio/NoiseType.kt`: the enum.
- `app/src/main/kotlin/io/github/markotranda/whitenoise/audio/NoiseGenerator.kt`: the generator, the PRNG and the gains.
- `app/src/test/kotlin/io/github/markotranda/whitenoise/audio/NoiseAnalysis.kt`: test helpers ported from the spike's `Analysis.kt` (FFT, Welch PSD, octave-band slope, K-weighted level with an optional upper band limit), reading one channel of a `NoiseGenerator` through `fill`.
- `app/src/test/kotlin/io/github/markotranda/whitenoise/audio/NoiseGeneratorTest.kt`: spectral, level, peak, stability, decorrelation, determinism, allocation and argument tests.
- `app/src/test/kotlin/io/github/markotranda/whitenoise/audio/NoAudioAssetsTest.kt`: F-0001.4 check.
- `app/build.gradle.kts`: pass the `slow` system property to unit tests.

### Tests
- **F-0001.3, slopes:** the octave-band least-squares slope from 50 Hz to 12.8 kHz on the left channel is 0, −3 and −6 dB/oct ±0.5 for white, pink and brown at 48 kHz. Also at 44.1 kHz and 96 kHz.
- **F-0002.5, level match:** the K-weighted levels at 48 kHz are within 0.5 dB of each other, and each is within 0.5 dB of `TARGET_DBK`. Across rates: at 44.1 kHz and 96 kHz, each type's K-weighted level, band-limited to 20 kHz, is within 0.5 dB of the same type's band-limited level at 48 kHz.
- **Calibration report:** prints the raw dB(K) per type. Its assertion is that the hard-coded `RAW_DBK` values are within 0.2 dB of the measured ones, so a filter change without recalibration fails.
- **F-0001.5, peaks (default):** 10 minutes at 48 kHz, in 250 ms `fill` chunks, of all three types run side by side. The peak of each type, and of `0.5·a + 0.5·b` for every pair, sample by sample on both channels, is < 0.891. Also 1 minute each at 44.1 kHz and 96 kHz.
- **F-0001.5, peaks (slow, `-Pslow=true`):** the same over 8 hours at 48 kHz.
- **NF-0002.3, brown stability (slow):** 8 hours of brown at 48 kHz. The spread of the hourly K-unweighted RMS level on each channel is < 0.1 dB, and |hourly DC mean| < 0.002. The expected hourly DC noise is about 0.0003, so this is about 7σ.
- **F-0001.4, no audio assets:** run from the module directory, `src/main/res/raw` and `src/main/assets` have no files, or none with an audio extension (wav, mp3, ogg, oga, opus, flac, m4a, aac, amr, mid, midi, 3gp, mp4, webm) or an audio magic number (RIFF/WAVE, ID3, OggS, fLaC, ftyp). The test also scans all of `src/main` for audio extensions, and fails if `src/main` itself isn't found (so a wrong working directory can't pass silently).
- **Requirements:** L/R correlation |r| < 0.02 over 1 M frames for each type (decorrelated stereo). Same seed gives identical output and a different seed gives different output. `fill` in chunks equals one big `fill` (continuity across calls). `fill` with an offset writes only its range. Bad arguments throw `IllegalArgumentException`. **Allocation-free:** after warm-up, 400 `fill` calls of 250 ms allocate < 1 KB on the current thread (`com.sun.management.ThreadMXBean.getThreadAllocatedBytes`); skipped via `assumeTrue` if the JVM doesn't support the measurement.

### Decisions
- Stereo, two decorrelated channels: per W-0001 §3 (*convention*, the item says to follow W-0001).
- Sample-rate compensation `sqrt(fs/48000)` for white and brown, none for pink, so "any sample rate" keeps the level match: *convention* (it follows from the maths, and the cross-rate test checks it). Calibration stays at 48 kHz, because the K-weighting coefficients are for 48 kHz.
- The target is kept as `TARGET_DBK` with raw per-type levels, not three hard-coded gains, so changing one constant retunes all three types (requirement). *Convention.*
- The headroom assertion is −1 dBFS (0.891), stricter than the AC's 1.0, following W-0001's margin. *Convention.*
- No clamp inside the generator: *convention*. A safety clamp, if any, belongs in W-0011's final mix.
- `fill` doesn't apply volume. Volume, fades and crossfade gains are W-0009's job and are applied by W-0011. *Convention*, per the item split.
- Fixed default seed, so output is deterministic: *convention*. W-0011 may pass any seed.
- The `-Pslow` wiring in `app/build.gradle.kts` is added to `files`. The AC requires it, and it's a one-line change.

### Risks
- If the ear check raises `TARGET_DBK` by more than about 1.5 dB, brown's 8-hour peak passes −1 dBFS. The peak tests will then fail, as intended. W-0001's remedy is to raise the brown corner to 30–40 Hz.
- The 8-hour slow tests take minutes. They run only with `-Pslow=true`.
- W-0010 (settings) stores the noise type in parallel and may want this `NoiseType` enum, which isn't on main yet.
