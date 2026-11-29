package io.github.markotranda.whitenoise.audio

import kotlin.math.pow

/**
 * The perceptual volume scale shared by the slider and every fade (F-0007 behavior 2, F-0004).
 *
 * A position `u` in [0, 1] maps to a gain. From [KNEE] (1 %) to 1 the curve is dB-linear over
 * [RANGE_DB], so equal slider moves change loudness by similar amounts. Below [KNEE] the gain is
 * `u` itself (linear in amplitude), so fades can start from exactly 0.
 */
object VolumeCurve {
    /** 1 % is this many dB below 100 %. Tuned by ear against F-0007.1. */
    const val RANGE_DB = 40f
    const val MIN_PERCENT = 1
    const val MAX_PERCENT = 100

    private const val KNEE = 0.01

    /** Slider percent (clamped to 1..100) to a position on the perceptual scale. */
    fun position(percent: Int): Float = percent.coerceIn(MIN_PERCENT, MAX_PERCENT) / 100f

    /** Gain for a position (clamped to [0, 1]): 0 at 0, 0.01 (-40 dB) at 0.01, 1 at 1. */
    fun gain(position: Float): Float = exactGain(position.toDouble()).toFloat()

    fun gainForPercent(percent: Int): Float = gain(position(percent))

    /** Double-precision [gain], for the engine's state math. */
    internal fun exactGain(position: Double): Double {
        val u = position.coerceIn(0.0, 1.0)
        if (u < KNEE) return u
        return 10.0.pow(-(RANGE_DB / 20.0) * (1.0 - u) / (1.0 - KNEE))
    }
}
