---
id: L-0001
title: VolumeCurveTest's joint-continuity bound is loosened from 1e-6 to 2e-6; the curve stays as planned
asked_by: W-0009
type: test-dispute
kind: implementation
outcome: answer
decided_by: lead-developer
status: decided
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

## Decision
The test is wrong; the code stays as planned. A fresh test writer changes only the joint-continuity bound in `VolumeCurveTest.curveIsContinuousAndStrictlyIncreasing` (lines 88–93), from `< 1e-6f` to `< 2e-6f`. Everything else in the test stays as it is, including `below < above` and the 10,001-point loop. `VolumeCurve.kt` doesn't change.

## Reasoning
The planned curve has slope 1 below 0.01 and about 0.0465 above it. Any continuous curve of that shape differs by about 1.05e-6 across the test's 2e-6 gap (confirmed in float32: 0.0099989995 against 0.0100000463, a difference of 1.0468e-6), so the 1e-6 bound is an arithmetic mistake.
- 2e-6 still leaves room for float rounding (one ulp is about 9.3e-10) and catches any real step.
- Option B would leave the plan's perceptual scale (F-0007 behavior 2, F-0004 behavior 2) just to satisfy a wrong bound.
- It's an implementation decision: nothing a user notices changes, and it's a one-literal edit to reverse.
