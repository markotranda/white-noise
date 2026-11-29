package io.github.markotranda.whitenoise.audio

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Real-time stereo noise (F-0001): white, pink or brown, generated sample by sample with no
 * tables or loops, so nothing ever repeats. Pure Kotlin with no Android dependencies.
 *
 * Output is level-matched: each type is scaled so that its K-weighted (ITU-R BS.1770) level over
 * the audible band, up to [LEVEL_BAND_HZ], equals [TARGET_DBK] at any sample rate from 44.1 kHz up.
 * Volume is not applied here. At the target level the peaks stay below -1 dBFS (brown sets the
 * ceiling), so any mix of types whose gains sum to 1, such as a linear crossfade, can't clip.
 *
 * Left and right come from two independently seeded random sources, so the stereo image is wide
 * and decorrelated. Not thread-safe: one generator belongs to one audio thread.
 */
class NoiseGenerator(val type: NoiseType, val sampleRate: Int, seed: Long = DEFAULT_SEED) {

    init {
        require(sampleRate in MIN_SAMPLE_RATE..MAX_SAMPLE_RATE) {
            "sampleRate $sampleRate is outside $MIN_SAMPLE_RATE..$MAX_SAMPLE_RATE"
        }
    }

    private val outGain = gain(type, sampleRate)

    // Brown: leaky integrator y = leak*y + drive*w with a first-order corner at BROWN_CORNER_HZ.
    // The leak gives a finite DC gain (unity), so the state can't drift or run away.
    private val leak: Float
    private val drive: Float

    init {
        val a = exp(-2.0 * PI * BROWN_CORNER_HZ / sampleRate)
        leak = a.toFloat()
        drive = (1.0 - a).toFloat()
    }

    // xorshift64* states, never 0.
    private var rngL = nonZero(splitmix64(seed + GOLDEN))
    private var rngR = nonZero(splitmix64(seed + 2 * GOLDEN))

    // Pink: Paul Kellet's refined filter state (six poles plus a one-sample delayed tap), per channel.
    private var l0 = 0f; private var l1 = 0f; private var l2 = 0f; private var l3 = 0f
    private var l4 = 0f; private var l5 = 0f; private var l6 = 0f
    private var r0 = 0f; private var r1 = 0f; private var r2 = 0f; private var r3 = 0f
    private var r4 = 0f; private var r5 = 0f; private var r6 = 0f

    // Brown integrator state, per channel.
    private var yL = 0f
    private var yR = 0f

    /**
     * Writes [frames] stereo frames, interleaved L,R, into `out[offset until offset + 2 * frames]`,
     * continuing the stream from the previous call. Allocation-free: safe on the audio thread.
     */
    fun fill(out: FloatArray, frames: Int, offset: Int = 0) {
        require(offset in 0..out.size && frames >= 0 && frames <= (out.size - offset) / CHANNELS) {
            "frames $frames at offset $offset don't fit in a buffer of ${out.size}"
        }
        when (type) {
            NoiseType.WHITE -> fillWhite(out, frames, offset)
            NoiseType.PINK -> fillPink(out, frames, offset)
            NoiseType.BROWN -> fillBrown(out, frames, offset)
        }
    }

    private fun fillWhite(out: FloatArray, frames: Int, offset: Int) {
        val g = outGain
        var sl = rngL
        var sr = rngR
        var i = offset
        repeat(frames) {
            sl = xorshift(sl)
            sr = xorshift(sr)
            out[i++] = bipolar(sl) * g
            out[i++] = bipolar(sr) * g
        }
        rngL = sl
        rngR = sr
    }

    private fun fillPink(out: FloatArray, frames: Int, offset: Int) {
        val g = outGain
        var sl = rngL
        var sr = rngR
        // Filter state in locals for the loop, written back once at the end.
        var l0 = l0; var l1 = l1; var l2 = l2; var l3 = l3; var l4 = l4; var l5 = l5; var l6 = l6
        var r0 = r0; var r1 = r1; var r2 = r2; var r3 = r3; var r4 = r4; var r5 = r5; var r6 = r6
        var i = offset
        repeat(frames) {
            sl = xorshift(sl)
            val wl = bipolar(sl)
            l0 = 0.99886f * l0 + wl * 0.0555179f
            l1 = 0.99332f * l1 + wl * 0.0750759f
            l2 = 0.96900f * l2 + wl * 0.1538520f
            l3 = 0.86650f * l3 + wl * 0.3104856f
            l4 = 0.55000f * l4 + wl * 0.5329522f
            l5 = -0.7616f * l5 - wl * 0.0168980f
            out[i++] = (l0 + l1 + l2 + l3 + l4 + l5 + l6 + wl * 0.5362f) * g
            l6 = wl * 0.115926f

            sr = xorshift(sr)
            val wr = bipolar(sr)
            r0 = 0.99886f * r0 + wr * 0.0555179f
            r1 = 0.99332f * r1 + wr * 0.0750759f
            r2 = 0.96900f * r2 + wr * 0.1538520f
            r3 = 0.86650f * r3 + wr * 0.3104856f
            r4 = 0.55000f * r4 + wr * 0.5329522f
            r5 = -0.7616f * r5 - wr * 0.0168980f
            out[i++] = (r0 + r1 + r2 + r3 + r4 + r5 + r6 + wr * 0.5362f) * g
            r6 = wr * 0.115926f
        }
        this.l0 = l0; this.l1 = l1; this.l2 = l2; this.l3 = l3; this.l4 = l4; this.l5 = l5; this.l6 = l6
        this.r0 = r0; this.r1 = r1; this.r2 = r2; this.r3 = r3; this.r4 = r4; this.r5 = r5; this.r6 = r6
        rngL = sl
        rngR = sr
    }

    private fun fillBrown(out: FloatArray, frames: Int, offset: Int) {
        val g = outGain
        val a = leak
        val b = drive
        var sl = rngL
        var sr = rngR
        var l = yL
        var r = yR
        var i = offset
        repeat(frames) {
            sl = xorshift(sl)
            sr = xorshift(sr)
            l = a * l + b * bipolar(sl)
            r = a * r + b * bipolar(sr)
            out[i++] = l * g
            out[i++] = r * g
        }
        rngL = sl
        rngR = sr
        yL = l
        yR = r
    }

    companion object {
        const val CHANNELS = 2

        /**
         * The common output level, in dB of K-weighted mean square (BS.1770 without its -0.691
         * offset, one channel). The one knob for the ear check (N-0011). Raising it by more than
         * about 1.5 dB takes brown's peaks past -1 dBFS; the peak tests will say so.
         */
        const val TARGET_DBK = -24.0

        /** Level matching is measured over the audible band only, up to this frequency. */
        const val LEVEL_BAND_HZ = 20_000.0
        const val BROWN_CORNER_HZ = 20.0

        /** The rate at which [rawDbk] was measured. */
        const val CALIBRATION_RATE = 48_000
        const val MIN_SAMPLE_RATE = 8_000
        const val MAX_SAMPLE_RATE = 384_000
        const val DEFAULT_SEED = 0x5EED_1234L

        // Raw (gain 1) K-weighted levels at 48 kHz up to 20 kHz, computed exactly by integrating
        // |H(f)|^2 * K(f) * (1/3) * 2/fs over 0..20 kHz for each generator's transfer function
        // (uniform input variance 1/3). NoiseGeneratorTest's calibration test checks them by
        // measurement within 0.2 dB; its single-seed estimate is noisier than these values, so
        // after changing a filter recompute them from the transfer function, don't copy the estimate.
        private const val RAW_DBK_WHITE = -1.778
        private const val RAW_DBK_PINK = 5.047
        private const val RAW_DBK_BROWN = -39.70

        private const val GOLDEN = -0x61C8864680B583EBL // 0x9E3779B97F4A7C15
        private const val XORSHIFT_MULT = 0x2545F4914F6CDD1DL
        private const val INV_2_23 = 1f / 0x800000

        /** Raw (gain 1) K-weighted level of [type] at 48 kHz, up to [LEVEL_BAND_HZ], in dB. */
        internal fun rawDbk(type: NoiseType): Double = when (type) {
            NoiseType.WHITE -> RAW_DBK_WHITE
            NoiseType.PINK -> RAW_DBK_PINK
            NoiseType.BROWN -> RAW_DBK_BROWN
        }

        /**
         * Level-match gain for [type] at [sampleRate], already applied inside [fill].
         *
         * Uniform white, and brown driven by it, spread a fixed per-sample power over fs/2, so
         * their audible-band power per Hz falls as 1/fs: they get sqrt(fs / 48000). Kellet pink's
         * poles sit at fixed digital frequencies, which makes its per-Hz power independent of fs.
         */
        fun gain(type: NoiseType, sampleRate: Int): Float {
            val base = 10.0.pow((TARGET_DBK - rawDbk(type)) / 20)
            val rateFactor = if (type == NoiseType.PINK) 1.0 else sqrt(sampleRate.toDouble() / CALIBRATION_RATE)
            return (base * rateFactor).toFloat()
        }

        private fun xorshift(state: Long): Long {
            var x = state
            x = x xor (x ushr 12)
            x = x xor (x shl 25)
            x = x xor (x ushr 27)
            return x
        }

        /** xorshift64* output: the top 24 bits of state * M, mapped to uniform [-1, 1). */
        private fun bipolar(state: Long): Float =
            (((state * XORSHIFT_MULT) ushr 40).toInt() - 0x800000) * INV_2_23

        private fun splitmix64(x: Long): Long {
            var z = x
            z = (z xor (z ushr 30)) * -0x40A7B892E31B1A47L // 0xBF58476D1CE4E5B9
            z = (z xor (z ushr 27)) * -0x6B2FB644ECCEEE15L // 0x94D049BB133111EB
            return z xor (z ushr 31)
        }

        private fun nonZero(x: Long): Long = if (x == 0L) GOLDEN else x
    }
}
