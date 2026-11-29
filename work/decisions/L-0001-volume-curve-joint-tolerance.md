---
id: L-0001
title: May VolumeCurveTest's joint-continuity bound be loosened from 1e-6 to 2e-6?
asked_by: W-0009
type: test-dispute
status: open
files: [app/src/test/kotlin/io/github/markotranda/whitenoise/audio/VolumeCurveTest.kt, app/src/main/kotlin/io/github/markotranda/whitenoise/audio/VolumeCurve.kt]
used_by: [W-0009]
created: 2026-11-29
---

## Question
`VolumeCurveTest.curveIsContinuousAndStrictlyIncreasing` (lines 88–93) compares `gain(0.01 - 1e-6)` with `gain(0.01 + 1e-6)`, and asserts that they differ by less than 1e-6.
- The planned curve is linear below 0.01 (`gain(u) = u`, slope 1), and dB above it.
- The two sample points are 2e-6 apart, so even a perfectly continuous curve differs by about 1.05e-6 across them.

Options:
- A. Loosen the bound to 2e-6 (or 1e-5), changing nothing else.
- B. Change the curve so it passes. That means leaving the planned formula below 0.01.

The asker recommends A: the 10,001-point loop across 0.01 and the monotonicity checks pass, and 2e-6 still catches any jump of -120 dB or more.
