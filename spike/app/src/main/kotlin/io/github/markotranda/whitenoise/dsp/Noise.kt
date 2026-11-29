package io.github.markotranda.whitenoise.dsp

/** Pure Kotlin, no Android imports: unit-testable on the JVM. */
enum class NoiseType { WHITE, PINK, BROWN }

/** xorshift64*: period 2^64-1, so no repetition in 8 h at any sample rate. */
class Rng(seed: Long) {
    private var s = if (seed == 0L) 0x9E3779B97F4A7C15uL.toLong() else seed

    /** Uniform in [-1, 1). */
    fun nextBipolar(): Float {
        var x = s
        x = x xor (x ushr 12); x = x xor (x shl 25); x = x xor (x ushr 27)
        s = x
        val r = x * 0x2545F4914F6CDD1DL
        // top 24 bits -> [0, 2^24) -> [-1, 1)
        return ((r ushr 40).toInt() - 0x800000) * (1f / 0x800000)
    }
}

/** One channel of noise. Output is pre-scaled by [gainFor] so the three types are level-matched. */
interface Generator {
    fun next(): Float
}

class White(seed: Long) : Generator {
    private val rng = Rng(seed)
    override fun next() = rng.nextBipolar()
}

/** Paul Kellet's refined pink filter (economy-grade accuracy is +/-0.05 dB above ~9 Hz at 44.1 kHz). */
class Pink(seed: Long) : Generator {
    private val rng = Rng(seed)
    private var b0 = 0f; private var b1 = 0f; private var b2 = 0f
    private var b3 = 0f; private var b4 = 0f; private var b5 = 0f; private var b6 = 0f
    override fun next(): Float {
        val w = rng.nextBipolar()
        b0 = 0.99886f * b0 + w * 0.0555179f
        b1 = 0.99332f * b1 + w * 0.0750759f
        b2 = 0.96900f * b2 + w * 0.1538520f
        b3 = 0.86650f * b3 + w * 0.3104856f
        b4 = 0.55000f * b4 + w * 0.5329522f
        b5 = -0.7616f * b5 - w * 0.0168980f
        val out = b0 + b1 + b2 + b3 + b4 + b5 + b6 + w * 0.5362f
        b6 = w * 0.115926f
        return out
    }
}

/**
 * Brown: leaky integrator of white noise. The leak puts a first-order corner at [cornerHz],
 * so DC gain is finite and the state can't drift or run away. [Double] state is optional
 * to compare precision.
 */
class Brown(seed: Long, sampleRate: Int, cornerHz: Double = 20.0, private val useDouble: Boolean = false) : Generator {
    private val rng = Rng(seed)
    private val leak = kotlin.math.exp(-2.0 * Math.PI * cornerHz / sampleRate)
    private val leakF = leak.toFloat()
    private val inGain = 1.0 - leak // unity DC gain
    private val inGainF = inGain.toFloat()
    private var yF = 0f
    private var yD = 0.0
    override fun next(): Float {
        val w = rng.nextBipolar()
        return if (useDouble) {
            yD = leak * yD + inGain * w; yD.toFloat()
        } else {
            yF = leakF * yF + inGainF * w; yF
        }
    }
}

object Levels {
    /**
     * Gains that bring each raw generator to the same K-weighted (BS.1770) level, TARGET_DBK, at 48 kHz.
     * Measured by NoiseTest.calibrationReport.
     */
    const val TARGET_DBK = -24.0
    fun gainFor(type: NoiseType): Float = when (type) {
        NoiseType.WHITE -> GAIN_WHITE
        NoiseType.PINK -> GAIN_PINK
        NoiseType.BROWN -> GAIN_BROWN
    }
    // From NoiseTest.calibrationReport (48 kHz, brown corner 20 Hz).
    const val GAIN_WHITE = 0.070363f
    const val GAIN_PINK = 0.034396f
    const val GAIN_BROWN = 5.98445f
}

fun generator(type: NoiseType, seed: Long, sampleRate: Int): Generator = when (type) {
    NoiseType.WHITE -> White(seed)
    NoiseType.PINK -> Pink(seed)
    NoiseType.BROWN -> Brown(seed, sampleRate)
}

/** Interleaved stereo renderer: two decorrelated generators (different seeds), level-matched. */
class StereoNoise(type: NoiseType, sampleRate: Int, seed: Long = 1L) {
    private val l = generator(type, seed, sampleRate)
    private val r = generator(type, seed * 31 + 7, sampleRate)
    private val g = Levels.gainFor(type)
    fun render(out: FloatArray, frames: Int, volume: Float) {
        val k = g * volume
        var i = 0
        repeat(frames) {
            out[i++] = l.next() * k
            out[i++] = r.next() * k
        }
    }
}
