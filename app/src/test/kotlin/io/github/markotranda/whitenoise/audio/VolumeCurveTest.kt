package io.github.markotranda.whitenoise.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.log10

/** F-0007 behavior 2; F-0007.1 (logic part). */
class VolumeCurveTest {

    private fun assertRel(expected: Float, actual: Float, rel: Float = 1e-6f, message: String = "") {
        val tol = maxOf(abs(expected) * rel, 1e-9f)
        assertEquals(message, expected, actual, tol)
    }

    private fun db(gain: Float): Double = 20.0 * log10(gain.toDouble())

    // F-0007.1: 100 % is unity, 1 % is -40 dB, position 0 is silence; out-of-range inputs are clamped.
    @Test
    fun endpointsHaveExpectedGainsAndInputsAreClamped() {
        assertEquals(40f, VolumeCurve.RANGE_DB, 0f)
        assertEquals(1, VolumeCurve.MIN_PERCENT)
        assertEquals(100, VolumeCurve.MAX_PERCENT)

        assertRel(1f, VolumeCurve.gainForPercent(100), message = "gainForPercent(100)")
        assertRel(0.01f, VolumeCurve.gainForPercent(1), message = "gainForPercent(1)")
        assertEquals(-40.0, db(VolumeCurve.gainForPercent(1)), 1e-4)
        assertEquals(0f, VolumeCurve.gain(0f), 0f)
        assertRel(0.01f, VolumeCurve.gain(0.01f), message = "gain(0.01)")
        assertRel(1f, VolumeCurve.gain(1f), message = "gain(1)")

        // position: percent / 100, percent clamped to 1..100
        assertEquals(0.5f, VolumeCurve.position(50), 1e-7f)
        assertEquals(0.01f, VolumeCurve.position(1), 1e-7f)
        assertEquals(1f, VolumeCurve.position(100), 1e-7f)
        assertEquals(0.01f, VolumeCurve.position(0), 1e-7f)
        assertEquals(0.01f, VolumeCurve.position(-20), 1e-7f)
        assertEquals(1f, VolumeCurve.position(101), 1e-7f)
        assertEquals(1f, VolumeCurve.position(Int.MAX_VALUE), 1e-7f)

        // Percents outside 1..100 are clamped.
        assertEquals(VolumeCurve.gainForPercent(1), VolumeCurve.gainForPercent(0), 0f)
        assertEquals(VolumeCurve.gainForPercent(1), VolumeCurve.gainForPercent(-5), 0f)
        assertEquals(VolumeCurve.gainForPercent(1), VolumeCurve.gainForPercent(Int.MIN_VALUE), 0f)
        assertEquals(VolumeCurve.gainForPercent(100), VolumeCurve.gainForPercent(101), 0f)
        assertEquals(VolumeCurve.gainForPercent(100), VolumeCurve.gainForPercent(1000), 0f)

        // Positions outside [0, 1] are clamped.
        assertEquals(0f, VolumeCurve.gain(-0.5f), 0f)
        assertEquals(0f, VolumeCurve.gain(-1e-3f), 0f)
        assertRel(1f, VolumeCurve.gain(1.5f), message = "gain(1.5)")
        assertRel(1f, VolumeCurve.gain(100f), message = "gain(100)")

        // gainForPercent is gain(position(percent)).
        for (p in -3..103) {
            assertEquals("p=$p", VolumeCurve.gain(VolumeCurve.position(p)), VolumeCurve.gainForPercent(p), 0f)
        }
    }

    // F-0007 behavior 2: equal percent steps give equal dB steps across 1..100.
    @Test
    fun equalPercentStepsGiveEqualDbSteps() {
        val expectedStep = 40.0 / 99.0
        for (p in 1 until 100) {
            val step = db(VolumeCurve.gainForPercent(p + 1)) - db(VolumeCurve.gainForPercent(p))
            assertEquals("dB step from $p % to ${p + 1} %", expectedStep, step, 1e-3)
        }
        // And the whole range spans 40 dB.
        val span = db(VolumeCurve.gainForPercent(100)) - db(VolumeCurve.gainForPercent(1))
        assertEquals(40.0, span, 1e-3)
    }

    // F-0007 behavior 2: the curve is continuous and strictly increasing over [0, 1], including at 0.01.
    @Test
    fun curveIsContinuousAndStrictlyIncreasing() {
        val n = 10_000
        var prev = VolumeCurve.gain(0f)
        for (i in 1..n) {
            val u = i.toFloat() / n
            val g = VolumeCurve.gain(u)
            assertTrue("gain must increase at u=$u ($prev -> $g)", g > prev)
            // Largest slope is about 4.65 per unit position near u = 1, so a 1e-4 step changes the gain by < 1e-3.
            assertTrue("gain must be continuous at u=$u ($prev -> $g)", g - prev < 1e-3f)
            prev = g
        }

        // No jump at the joint at 0.01 (the loop above already steps across it at i = 100).
        val joint = 0.01f
        val below = VolumeCurve.gain(joint - 1e-6f)
        val above = VolumeCurve.gain(joint + 1e-6f)
        assertTrue("no jump at 0.01: $below vs $above", abs(above - below) < 2e-6f)
        assertTrue(below < above)
    }
}
