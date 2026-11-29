---
id: W-0014
title: Louder output by retuning brown noise and raising the level of all three types
type: build
status: todo
effort: medium
priority: high
sprint: sprint-0004
covers: [F-0001.5, F-0002.5]
from_notes: [N-0037]
depends_on: []
files: [app/src/main/kotlin/io/github/markotranda/whitenoise/audio/NoiseGenerator.kt, app/src/test/kotlin/io/github/markotranda/whitenoise/audio/NoiseGeneratorTest.kt, app/src/test/kotlin/io/github/markotranda/whitenoise/audio/NoiseAnalysis.kt, app/src/main/kotlin/io/github/markotranda/whitenoise/audio/VolumeCurve.kt, app/src/test/kotlin/io/github/markotranda/whitenoise/audio/VolumeCurveTest.kt]
---

The user found v0.0.3 too quiet at full media volume on the S24 FE, and wants it "as loud as cleanly possible" (N-0037).

## Requirements
- **Brown:** raise the corner from 20 Hz to 30–40 Hz, keeping the -6 dB/oct slope above it (F-0001.1, F-0001.3), so the peak-to-RMS ratio drops.
- **Target:** raise the common level target (`TARGET_DBK`) for all three types as far as the no-clip margin allows. Today's margin is -1 dBFS for the worst 8-hour peak, including a linear 50/50 crossfade of any two types. Recompute the raw-level constants from the transfer functions, as W-0008 did.
- **Keep:**
  - the level match (within 0.5 dB K-weighted, F-0002.5);
  - the slopes (F-0001.3);
  - brown's 8-hour stability;
  - zero allocation.
- **Volume curve:** check that 1% (`VolumeCurve.RANGE_DB`, now 40 dB) is still "quiet but audible", and not too loud, with the higher top level (F-0007.1). Adjust the range only if the louder top makes 1% clearly too loud; say so in the Result.
- **Result:** state how many dB louder it is than v0.0.3.

## Acceptance criteria
- Slope, level-match and peak tests updated and passing, including the slow 8-hour tests (`-Pslow=true`): no peak at or above the margin for any type or crossfade (F-0001.5).
- Brown's slope is still about -6 dB/oct above its new corner (F-0001.3).
- The level gain over v0.0.3 is stated in the Result; expected about 6–9 dB.
- The ear check on the test release is at the review (F-0001.1, F-0002.5, loudness).
