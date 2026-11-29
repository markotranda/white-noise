---
id: W-0009
title: Level engine for fade-in, pause fade, linear crossfade, volume curve and duck factor
type: build
status: done
effort: high
priority: normal
sprint: sprint-0003
covers: [F-0002.2, F-0002.3, F-0002.4, F-0003.2, F-0003.3, F-0004.1, F-0004.2, F-0004.3, F-0004.4, F-0007.2]
from_notes: [N-0004]
depends_on: []
files: [app/src/main/kotlin/io/github/markotranda/whitenoise/audio/LevelEngine.kt, app/src/main/kotlin/io/github/markotranda/whitenoise/audio/VolumeCurve.kt, app/src/test/kotlin/io/github/markotranda/whitenoise/audio/LevelEngineTest.kt, app/src/test/kotlin/io/github/markotranda/whitenoise/audio/VolumeCurveTest.kt]
---

The pure-Kotlin logic that decides, sample by sample (or per short block with smoothing), how loud each noise type is. It produces gains only, no audio. The playback service (W-0011) multiplies the generator output by these gains. The definition's terms apply: set volume, output level, duck factor.

## Requirements
- **Volume curve (F-0007 behavior 2):** maps slider percent 1–100 to a gain with perceptually even steps (e.g. a dB-linear curve over about 50–60 dB). 1% is quiet but audible.
- **Fade-in (F-0004):**
  - Lasts about 3 s, or 60 s with the long fade-in toggle on, rising in perceptually even steps.
  - A fade-in that starts above silence takes the matching share of the length.
  - Changing the set volume mid-fade retargets it to finish at the original end time.
  - Changing the toggle mid-fade doesn't change the running fade.
- **Pause fade (F-0003):**
  - Goes from the current output level to silence over about 1 s, then reports "silent, stop audio".
  - Play during the pause fade starts a fade-in from the current level.
- **Crossfade (F-0002):**
  - Switching type while playing makes a 1 s **linear** crossfade (gains a and 1-a) from what's audible to the new type, without disturbing any fade in progress.
  - Rapid switches start from whatever mix is currently audible, with no silence and no click.
  - Supports more than two types fading at once, or collapses them correctly.
- **Slider while playing (F-0007 behavior 4):** follows immediately, but smoothed, so there's no zipper noise.
- **Duck factor:** a multiplier, 1 normally, set by M-0004. It applies on top, never changes the fades, and is smoothed.
- **Timer fade-out:** out of scope until M-0004, but leave room for it (F-0004's edge case: the fade-out takes over from the current level).
- **Clock:** driven by sample count, not wall time, so tests are deterministic.

## Acceptance criteria (as JVM tests)
- With the toggle off, the fade-in reaches the set volume in 2–4 s (F-0004.1).
- With the toggle on, it reaches it in 55–65 s, with no step between consecutive blocks above an audible threshold (F-0004.2).
- Turning the toggle on during a 3 s fade doesn't lengthen it; the next fade-in is 60 s (F-0004.3).
- Raising the set volume midway through a 60 s fade ends at the new level at the original end time (F-0004.4).
- A pause fades from the current level to 0 in about 1 s, with no discontinuity, including halfway through a 60 s fade-in (F-0003.2, F-0003.3, logic part).
- A crossfade between two types:
  - lasts about 1 s;
  - the gains sum to 1 throughout (linear);
  - there is no discontinuity;
  - a fade-in in progress continues on schedule (F-0002.2, F-0002.3).
- Rapid switching across all three types never gives a total gain of 0 while playing, and has no discontinuity (F-0002.4).
- Slider changes while playing are smoothed, with no per-block jump above the threshold (F-0007.2, logic part).

## Plan

### Approach
Two pure-Kotlin classes in `audio/`, with no Android imports and no dependency on W-0008's `NoiseType`: noise types are plain indices `0 until typeCount` (W-0011 maps `NoiseType.ordinal`).

**Perceptual scale.** `VolumeCurve` defines one perceptual position `u` in [0, 1], shared by the slider and every fade. Slider percent p maps to `u = p / 100`. The gain is `10^(-2 (1 - u) / 0.99)` for `u >= 0.01`, which is dB-linear over 40 dB (1 % = -40 dB = 0.01, 100 % = 0 dB = 1). Below 0.01 it is `u` itself (linear in amplitude), so `gain(0) = 0` exactly and the curve is continuous and strictly increasing. The definition's "perceptual scale" (F-0004 behavior 2) is this `u`.

**Level state machine.** `LevelEngine` has four level states: `STOPPED` (silent, audio can stop), `FADING_IN`, `PLAYING`, `PAUSING`. The output position `uOut` is:
- `FADING_IN`: `uOut = f * uVol`. The fade factor `f` rises linearly in time from `f0` to 1, and `uVol` is the smoothed set-volume position. The fade length `L` (3 s or 60 s) is latched when the fade starts, and so is its end, `(1 - f0) * L` later. So the toggle never changes a running fade; a slider change mid-fade moves the target but the fade still ends at the original end time (f reaches 1 on schedule); and a fade starting at `f0 = uCur / uVol` takes the matching share of `L`. At f = 1 the state becomes `PLAYING`, where `uOut = uVol` exactly.
- `PLAYING`: `uOut = uVol`.
- `PAUSING`: `uOut` falls linearly from its value at the moment of the pause to 0 over exactly 1 s, whatever the start level (also from 0). The slider doesn't affect it. At the end the state becomes `STOPPED`.
- `STOPPED`: `uOut = 0`.

`uVol` follows the set volume at a slew rate of a full range (0 to 1) per 100 ms, so slider changes follow at once but without a step (F-0007 behavior 4). While `STOPPED` it snaps to the target.

**Crossfade.** Each type has a mix weight, and the weights always sum to 1. `setType(t)` while audible (any state but `STOPPED`) snapshots the current weights `w0` and runs a crossfade parameter `a` from 0 to 1 over 1 s: `w_i = (1 - a) * w0_i + a * [i == t]`. This is linear, continuous at the switch, works with any number of types fading at once, and never touches the level or the fade (F-0002.2, F-0002.3, F-0002.4). `setType` with the selected type does nothing. While `STOPPED`, and when `STOPPED` is reached mid-crossfade, the weights snap to the selected type.

**Duck factor.** A separate multiplier `d`. Each `setDuck` ramps from the current value to the new target, linear in dB, in exactly 1 s if the target is lower and 3 s if it is higher (F-0010 behaviors 1, 2). A new call mid-ramp restarts from the current value. The target is clamped to [0.001, 1]. It multiplies the output and never touches the fades or `uVol`. When `STOPPED` is reached, value and target reset to 1 (F-0010 behavior 6). While `STOPPED`, `setDuck` sets the value at once (nothing is audible), and the next play keeps it.

**Clock and control blocks.** The clock is the number of frames rendered, never wall time. The state advances on a global grid of 32-frame control blocks (0.67 ms at 48 kHz) that persists across `render` calls. At each block start the engine advances the state to the block end and computes the per-type gains there; the frames inside the block are linearly interpolated from the previous block's end values. So the output doesn't depend on how a span is split into `render` calls, there is no zipper noise, and `pow` runs only about 1,500 times per second. **Commands apply at once**: they change the state and the queries immediately, and are heard from the next control-block boundary (at most 31 frames later; with render sizes that are multiples of 32, exactly at the next render).

**Steady fast path (NF-0001).** When nothing moves (`PLAYING` or `STOPPED`, with no slew, crossfade or duck ramp), `render` fills constant gains and skips the per-block math. That is nearly all of a night.

**Hard stop.** `stop()` jumps to `STOPPED` with gain 0 at the next frame, for when W-0011 discards the audio anyway (output failure, focus refused after play, F-0012's output disconnect later). It is the one exception to the no-step guarantee.

**Rendering and threading.** `render(frames, gains)` fills `gains[i][0 until frames]` and allocates nothing (arrays are preallocated in the constructor). The state math uses `Double` and `Long` frame counters, so a 60 s fade doesn't drift. All public functions and property getters are synchronized, so W-0011 can send commands from the main thread and call `render` from the audio thread.

**Room left for M-0004:**
- Timer fade-out: a fifth state with a fade factor falling linearly from `min(1, uCur / uVol)` to 0 over the time left, and `uOut = f * uVol` as in the fade-in. So the slider scales the remaining fade (F-0006 behavior 3), and it takes over from the current level (F-0004 edge case).
- F-0005's edge case (timer changed during the fade-out: back to the set volume over about 3 s) is a fade-in with an explicit length; `startFadeIn` takes the length as a parameter.
- F-0009 behavior 3 (full fade-in from silence after a call, even if the call ended during its 1 s fade) needs a `play(fromSilence)` variant, or `stop()` then `play()`.
- Not built now.

### Interface
```kotlin
package io.github.markotranda.whitenoise.audio

object VolumeCurve {
    const val RANGE_DB = 40f          // 1 % is 40 dB below 100 %
    const val MIN_PERCENT = 1
    const val MAX_PERCENT = 100
    fun position(percent: Int): Float // percent clamped to 1..100; returns percent / 100f
    fun gain(position: Float): Float  // position clamped to [0, 1];
                                      // u >= 0.01: 10^(-(RANGE_DB / 20) * (1 - u) / 0.99); u < 0.01: u.
                                      // gain(0) = 0, gain(0.01) = 0.01, gain(1) = 1 (float tolerance 1e-6 relative)
    fun gainForPercent(percent: Int): Float // gain(position(percent))
}

class LevelEngine(
    sampleRate: Int,                  // > 0, e.g. 48_000 (else IllegalArgumentException)
    typeCount: Int = 3,               // >= 1 (else IllegalArgumentException)
    initialType: Int = 0,             // in 0 until typeCount (else IllegalArgumentException)
    initialVolumePercent: Int = 100,  // clamped to 1..100
    initialLongFade: Boolean = false,
) {
    /** The level state only. Playing/paused as the app shows it belongs to W-0011. */
    enum class State { STOPPED, FADING_IN, PLAYING, PAUSING }

    // Commands: apply at once, heard from the next control-block boundary.
    fun play()             // STOPPED: fade-in from silence (f0 = 0); the weights snap to selectedType; the duck is kept.
                           // PAUSING: fade-in from the current position (f0 = uCur / uVol). If uCur >= uVol, goes straight
                           //   to PLAYING with uVol = uCur, slewing to the set volume. FADING_IN / PLAYING: no-op.
    fun pause()            // FADING_IN / PLAYING: 1 s fade, linear in u, from the current position to 0, then STOPPED.
                           // PAUSING / STOPPED: no-op.
    fun stop()             // any state: STOPPED at once; gains are 0 from the next rendered frame (a hard cut);
                           // duck back to 1, weights snap to selectedType, uVol snaps to the set volume.
    fun setType(type: Int) // index in 0 until typeCount (else IllegalArgumentException). Same as selectedType: no-op.
                           // Audible (not STOPPED): 1 s linear crossfade from the current mix. STOPPED: instant switch.
    fun setVolume(percent: Int)   // clamped to 1..100. Slewed (a full range per 100 ms) while audible, instant while STOPPED.
    fun setLongFade(on: Boolean)  // length of the next fade-in: 60 s on, 3 s off. A running fade keeps its length.
    fun setDuck(factor: Float)    // target clamped to [0.001, 1]. Ramps linear in dB from the current value, in exactly
                                  // 1 s (lower target) or 3 s (higher), restarting on each call. STOPPED: set at once.
                                  // Value and target back to 1 when STOPPED is reached.

    // Per block, from the audio thread. Call it before generating the block, so isActive describes that block.
    fun render(frames: Int, gains: Array<FloatArray>)
                           // frames >= 0; gains.size >= typeCount and each gains[i].size >= frames
                           // (else IllegalArgumentException). Fills gains[i][0 until frames]. Allocates nothing.

    // Queries: the current state (commands update them at once; render advances them).
    val state: State
    val isStopped: Boolean        // state == STOPPED: the rendered audio is silent from here on; W-0011 may stop the track
    val isSteady: Boolean         // PLAYING or STOPPED with no slew, crossfade or duck ramp running
    val selectedType: Int
    val volumePercent: Int
    val longFade: Boolean
    val duckFactor: Float         // the smoothed duck value at the current clock
    fun isActive(type: Int): Boolean // the type had a non-zero gain somewhere in the last render

    companion object {
        const val SHORT_FADE_SECONDS = 3.0
        const val LONG_FADE_SECONDS = 60.0
        const val PAUSE_FADE_SECONDS = 1.0
        const val CROSSFADE_SECONDS = 1.0
        const val VOLUME_SLEW_SECONDS = 0.1 // time for a full-range slider move
        const val DUCK_DOWN_SECONDS = 1.0
        const val DUCK_UP_SECONDS = 3.0
        const val CONTROL_FRAMES = 32
        const val MAX_STEP = 0.002f         // largest per-frame gain change the engine produces (except stop())
    }
}
```

Guarantees the tests can rely on (at 48 kHz; renders in 12,000-frame blocks, a multiple of 32):
- **Level:** at every control-block end the total gain `sum_i gains[i][k]` equals `VolumeCurve.gain(uOut) * duckFactor`, split by the crossfade weights, which sum to 1. In between it is linearly interpolated. So at 100 % in `PLAYING` with no duck the total is 1 (within 1e-6) on every frame, also during a crossfade. Tolerances: 1e-6 absolute plus 1e-5 relative.
- **No step:** no per-frame change in any type's gain, or in the total, exceeds `MAX_STEP` (0.002, a 0-to-1 change over at least 500 frames, about 10 ms), across render boundaries and at every command except `stop()`. This is the "audible threshold" of the discontinuity criteria.
- **Chunking:** with no commands in between, rendering N frames in one call or in several calls gives the same gains.
- **Fade-in end:** after `play()` from `STOPPED` with set volume v, the total gain is strictly below `gainForPercent(v)` until the fade's scheduled end (`SHORT_FADE_SECONDS` or `LONG_FADE_SECONDS` later) minus one control block, and equals it (within 1e-6 relative) from the end plus one control block on. `state` is `PLAYING` after the render containing the end.
- **Pause end:** after `pause()`, the total gain first becomes 0 and stays 0 at 1 s ± one control block; `isStopped` is true after the render containing that frame.
- Gains are always in [0, 1].

### Files
- `app/src/main/kotlin/io/github/markotranda/whitenoise/audio/VolumeCurve.kt`: the curve.
- `app/src/main/kotlin/io/github/markotranda/whitenoise/audio/LevelEngine.kt`: the state machine and the render.
- `app/src/test/kotlin/io/github/markotranda/whitenoise/audio/VolumeCurveTest.kt`: curve tests.
- `app/src/test/kotlin/io/github/markotranda/whitenoise/audio/LevelEngineTest.kt`: engine tests.

### Tests
JUnit 4 JVM tests at 48 kHz, rendering in 12,000-frame blocks unless a test needs otherwise. A test helper renders N seconds and collects the total and per-type gain per frame, and the largest per-frame step.

`VolumeCurveTest` (F-0007 behavior 2; F-0007.1, logic part):
- gainForPercent(100) = 1, gainForPercent(1) = 0.01 (-40 dB), gain(0) = 0, with float tolerance; percents below 1 and above 100 are clamped; positions outside [0, 1] are clamped.
- Equal percent steps give equal dB steps across 1..100.
- Continuous and strictly increasing over [0, 1], including at 0.01.

`LevelEngineTest`:
- Short fade-in reaches the set volume in 2–4 s, and not before 2 s (F-0004.1), using the Fade-in end guarantee.
- Long fade-in reaches it in 55–65 s, with no per-frame step above `MAX_STEP` (F-0004.2).
- Perceptually even: during a fade to 100 %, and one to 50 %, the gain in dB at 25 %, 50 % and 75 % of the fade time is within 1 dB of `gain(f * uSet)` for f = 0.25, 0.5, 0.75.
- Toggle on during a 3 s fade: it still ends at about 3 s. Pause, render until stopped, play: the next fade takes about 60 s (F-0004.3). Toggle off during a 60 s fade keeps it at 60 s.
- Volume raised from 50 % to 100 % at 30 s into a 60 s fade: the gain reaches 1 at 60 s ± one control block, not earlier, with no step above `MAX_STEP` (F-0004.4).
- Fade-in from above silence: pause at full level, play 0.5 s later (position halved): the fade back to full takes about 1.5 s, with no step (F-0004 behavior 2, F-0003 behavior 4).
- Pause at full level: reaches 0 in 0.9–1.1 s, then `isStopped`, with no step (F-0003.2).
- Pause at 30 s into a 60 s fade: falls from the partial level to 0 in 0.9–1.1 s, with no step (F-0003.3).
- Crossfade from type 0 to 2 at 100 % in `PLAYING`: lasts about 1 s; the total is 1 throughout; type 0 ends at 0 and type 2 at 1; no step (F-0002.2).
- Crossfade at 20 s into a 60 s fade: the total gain matches an identical engine without the switch, frame for frame (within the level tolerance), so the fade keeps its schedule (F-0002.3). Same during a pause fade and during a duck ramp.
- Rapid switching 0, 1, 2, 0, 1, 2, ... every 100 ms, and every 32 frames, for 3 s at 100 % in `PLAYING`: the total stays 1 (never 0), and there is no step (F-0002.4).
- Selecting the selected type is a no-op. Selecting while stopped switches at once and the next play uses it (F-0002.1, logic part).
- Slider jumps from 1 % to 100 % and back while playing: no step above `MAX_STEP`, and the gain reaches the target within 0.2 s (F-0007.2, logic part). While stopped, `setVolume` changes the next fade's target.
- Duck to 0.2 at full level: `duckFactor` and the total reach 0.2 in 1 s (± one block), and back to 1 in 3 s. During a 60 s fade, the total divided by `duckFactor` matches an unducked engine at control-block ends (within the level tolerance), and the fade ends at the original time. No step (F-0010 behaviors 1, 2, 4).
- `duckFactor` is 1 after a pause completes, and after `stop()`.
- `stop()`: gains are 0 from the next frame, `isStopped` at once; a following `play()` fades in from silence.
- Chunking: the same span rendered as 12,000-frame blocks and as uneven blocks (e.g. 1, 31, 1000, 7) gives the same gains.
- Steady: at 100 % in `PLAYING` with nothing moving, `isSteady` is true and every frame is exactly 1.0 for the selected type and 0 for the others.
- Play while playing and pause while stopped are no-ops; `isActive` is false for silent types; rendering 0 frames changes nothing; bad arguments throw.
- Allocation-free: not asserted by a test (JVM allocation counting is unreliable); checked in the build review.

### Decisions
- **Volume range 40 dB**, not the item's example of 50–60 dB. *Implementation, cheap to reverse (one constant).* The noise is K-matched at -24 LUFS (W-0001), and F-0007.1 wants 1 % audible at a medium phone volume; 50–60 dB below that is likely inaudible on the speaker. Flagged for the ear check at the review (F-0007.1).
- **One perceptual scale for the slider and the fades** (position `u = percent / 100`, dB-linear gain), with fades linear in `u`. *Convention:* it is the definition's "perceptual scale" (F-0004 behavior 2). At a set volume of 1 % the whole fade lies on the linear-amplitude segment below `u = 0.01`, so it is linear rather than dB-even there; inaudible in practice.
- **Fade-in as a factor on the set volume** (`uOut = f * uVol`), so F-0004 behaviors 2, 4 and 5 follow directly. "Matching share" uses the smoothed `uVol`. *Convention.*
- **Play during the pause fade above the set volume** (the slider was lowered during the pause fade) goes straight to `PLAYING` and slews down in at most 100 ms, instead of a fade. *Convention:* the only continuous option.
- **The pause fade always takes 1 s, linear in `u`, and ignores the slider** (the set volume still changes, for the next play). *Definition:* F-0003 behavior 2; F-0007 behavior 3.
- **Crossfade by snapshotting the current weights**, always 1 s from the switch. A crossfade still running when `STOPPED` is reached is dropped. *Convention* (F-0002 edge case: "from whatever is currently audible").
- **A type switch during the pause fade crossfades** (still audible); while stopped it switches at once. *Convention:* no click either way, and F-0002 behavior 1 holds.
- **Duck: fixed duration per call (1 s down, 3 s up), linear in dB, restarting from the current value; target clamped to [0.001, 1]; reset to 1 on reaching `STOPPED`; set at once while stopped.** *Definition* for the times (F-0010 behaviors 1, 2, 6); fixed duration rather than fixed rate is *convention*, matching the definition's wording "over about 1 s".
- **Commands apply at once and are heard from the next control-block boundary**, on a global block grid. *Convention:* makes queries well defined and output independent of render chunking.
- **`stop()` added** (hard cut) though the item lists only play/pause. *Implementation:* W-0011 needs it for output and focus failures after play (F-0001 edge case, F-0003.5), and M-0004 for F-0012.
- **`isSteady` and a steady fast path.** *Convention:* NF-0001; lets W-0011 know when nothing is moving.
- **`duckFactor` query.** *Convention:* needed to observe the duck.
- **Slider smoothing as a linear slew of a full range per 100 ms** in `u`. *Convention:* immediate to the ear; keeps per-frame steps under `MAX_STEP` (worst case about 9.7e-4 per frame near 100 %).
- **Per-frame gain arrays, 32-frame control blocks with linear interpolation.** *Convention:* no zipper noise at low CPU.
- **Thread safety by synchronized functions and getters.** *Convention:* the simplest allocation-free option, with negligible contention.
- **Discontinuity threshold `MAX_STEP` = 0.002 per frame.** *Convention:* a full-scale change takes at least 10 ms.
- **Build review refinements** (*convention*):
  - `isStopped` is true only once the rendered output is silent from then on. If a render ends inside the control block where the pause fade ends, it turns true at the next block boundary; `state` already reports `STOPPED`.
  - `setDuck(NaN)` is ignored.
  - `startFadeIn` takes the fade length as a parameter, for M-0004.
- **The curve's joint-continuity test bound is `< 2e-6`, not `< 1e-6`** (samples 2e-6 apart across a slope of 1 differ by about 1e-6 with no jump). The test was wrong; the curve stays as planned. *L-0001* (test dispute, decided by the Lead Developer).

### Risks
- 40 dB may be too small or too large a range by ear; it's one constant.
- A per-frame threshold proves the gain has no step, not that nothing is audible; the ear checks stay at the review (F-0002.2, F-0003.2, F-0007.2).
- **End-to-end latency is W-0011's:** commands are rendered into W-0011's next block and then sit behind its ~1 s AudioTrack buffer, so a pause could reach silence about 2 s after the tap, against "about 1 s" (F-0003.2) and "immediately" (F-0007 behavior 4). The engine is block-size agnostic, so W-0011 can use smaller blocks or a smaller buffer while `!isSteady`. Handed over as a NOTE.

## Result

Branch `w/W-0009-level-engine`, 4 commits, code only. It adds `audio/VolumeCurve.kt` and `audio/LevelEngine.kt` (pure Kotlin, no Android imports, no dependency on W-0008), plus their JVM tests. It stays within the item's `files`.

**What it does:**
- **Volume curve:** dB-linear over 40 dB (1 % = -40 dB), linear in amplitude below 1 %, so it reaches exactly 0.
- **Level engine:** a state machine with four states: `STOPPED`, `FADING_IN`, `PLAYING`, `PAUSING`.
  - **Fade-in:** 3 s or 60 s; rises linearly on the perceptual scale; the end time is fixed when it starts, and it retargets to that end time when the volume changes.
  - **Pause fade:** 1 s from the current level. Play during it fades in from the current level.
  - **Crossfade:** 1 s linear crossfade by snapshotting the current weights, so it works for any number of types.
  - **Slider:** slewed over a full range in 100 ms.
  - **Duck factor:** 1 s down, 3 s up, linear in dB.
  - **Hard `stop()`.**
  - **Rendering:** per-frame gains per type, from 32-frame control blocks with linear interpolation on a global grid, so the output doesn't depend on render chunking. A steady fast path fills constants. `render` allocates nothing, and all members are synchronized.
- **API for W-0011:**
  - commands `play`, `pause`, `stop`, `setType`, `setVolume`, `setLongFade`, `setDuck`;
  - `render(frames, gains)`;
  - queries `state`, `isStopped`, `isSteady`, `isActive(type)`, `duckFactor`, `selectedType`, `volumePercent`, `longFade`.

**Checks (all run):**
- `./gradlew testDebugUnitTest lint`: 45 tests pass (33 new: 3 curve, 30 engine), lint is clean with `warningsAsErrors`.
- **Red check:** all 27 first-round tests compiled against a throwaway TODO stub and failed.
- **Build review:** three fresh reviewers (correctness, architecture, tests) all approved. The correctness reviewer also fuzzed 2,000 seeds × 300 random commands with render sizes 1–19,999. The largest per-frame step was 9.6e-4, against `MAX_STEP` 0.002; no gain left [0, 1]; and the chunked output was bit-identical to unchunked output.

**Deviations from the plan:**
- **L-0001:** one test bound was wrong, so the curve's joint-continuity check is now `< 2e-6`.
- **Build review refinements:** `isStopped` is exact when a render ends mid-block; `setDuck(NaN)` is ignored; `startFadeIn` takes its length as a parameter (room for M-0004). These are listed under Decisions.
- **Tests added after the review:** commands in the middle of a control block, play during the pause fade above the set volume, a pause from silence, a duck set while stopped, a NaN duck, and the chunking test with a length that isn't a multiple of 32.
- **Ear checks stay at the review:** the 40 dB range (F-0007.1) and clicks (F-0002.2, F-0003.2, F-0007.2).
