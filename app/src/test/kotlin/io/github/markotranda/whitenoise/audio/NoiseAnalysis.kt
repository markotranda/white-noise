package io.github.markotranda.whitenoise.audio

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Reads one channel of a [NoiseGenerator]'s interleaved stereo output, sample by sample,
 * filling in 250 ms chunks (sampleRate / 4 frames) so no giant arrays are allocated.
 */
internal class ChannelStream(private val gen: NoiseGenerator, private val channel: Int = 0) {
    init {
        require(channel in 0 until NoiseGenerator.CHANNELS)
    }

    private val chunkFrames = gen.sampleRate / 4
    private val buf = FloatArray(chunkFrames * NoiseGenerator.CHANNELS)
    private var frame = chunkFrames

    fun next(): Double {
        if (frame == chunkFrames) {
            gen.fill(buf, chunkFrames)
            frame = 0
        }
        return buf[frame++ * NoiseGenerator.CHANNELS + channel].toDouble()
    }
}

/** Generic DSP analysis helpers for the noise tests. */
internal object NoiseAnalysis {
    const val SEGMENT = 16384

    /** In-place radix-2 FFT. */
    fun fft(re: DoubleArray, im: DoubleArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                var t = re[i]; re[i] = re[j]; re[j] = t
                t = im[i]; im[i] = im[j]; im[j] = t
            }
        }
        var len = 2
        while (len <= n) {
            val ang = -2 * PI / len
            val wr = cos(ang)
            val wi = sin(ang)
            val half = len / 2
            var i = 0
            while (i < n) {
                var cr = 1.0
                var ci = 0.0
                for (k in 0 until half) {
                    val ar = re[i + k + half] * cr - im[i + k + half] * ci
                    val ai = re[i + k + half] * ci + im[i + k + half] * cr
                    re[i + k + half] = re[i + k] - ar
                    im[i + k + half] = im[i + k] - ai
                    re[i + k] += ar
                    im[i + k] += ai
                    val ncr = cr * wr - ci * wi
                    ci = cr * wi + ci * wr
                    cr = ncr
                }
                i += len
            }
            len = len shl 1
        }
    }

    /**
     * Welch PSD (Hann, no overlap), summed (not averaged) over [segments] segments of size [n].
     * Bin k = k * fs / n, k in 0 until n / 2.
     */
    fun psd(s: ChannelStream, n: Int = SEGMENT, segments: Int = 64): DoubleArray {
        val acc = DoubleArray(n / 2)
        val win = DoubleArray(n) { 0.5 - 0.5 * cos(2 * PI * it / n) }
        val re = DoubleArray(n)
        val im = DoubleArray(n)
        repeat(segments) {
            for (i in 0 until n) {
                re[i] = s.next() * win[i]
                im[i] = 0.0
            }
            fft(re, im)
            for (k in 0 until n / 2) acc[k] += re[k] * re[k] + im[k] * im[k]
        }
        return acc
    }

    /** Power in the band [lo, hi). */
    fun bandPower(psd: DoubleArray, fs: Int, lo: Double, hi: Double): Double {
        val n = psd.size * 2
        val a = ceil(lo * n / fs).toInt()
        val b = floor(hi * n / fs).toInt()
        var sum = 0.0
        for (k in a until min(b, psd.size)) sum += psd[k]
        return sum
    }

    /** Least-squares slope in dB per octave of per-Hz power density over octave bands from lo to hi. */
    fun slopeDbPerOctave(psd: DoubleArray, fs: Int, lo: Double, hi: Double): Double {
        val xs = ArrayList<Double>()
        val ys = ArrayList<Double>()
        var f = lo
        while (f * 2 <= hi) {
            val density = bandPower(psd, fs, f, 2 * f) / f // per Hz
            xs += log2(f)
            ys += 10 * log10(density)
            f *= 2
        }
        val mx = xs.average()
        val my = ys.average()
        return xs.indices.sumOf { (xs[it] - mx) * (ys[it] - my) } / xs.indices.sumOf { (xs[it] - mx).pow(2) }
    }

    private fun biquadPow(b: DoubleArray, a: DoubleArray, w: Double): Double {
        fun mag2(c: DoubleArray): Double {
            val re = c[0] + c[1] * cos(w) + c[2] * cos(2 * w)
            val im = -c[1] * sin(w) - c[2] * sin(2 * w)
            return re * re + im * im
        }
        return mag2(b) / mag2(a)
    }

    /** ITU-R BS.1770 K-weighting power gain at physical frequency [f] (48 kHz coefficients). */
    fun kWeightPower(f: Double): Double {
        val w = 2 * PI * f / 48_000
        return biquadPow(
            doubleArrayOf(1.53512485958697, -2.69169618940638, 1.19839281085285),
            doubleArrayOf(1.0, -1.69065929318241, 0.73248077421585), w,
        ) * biquadPow(
            doubleArrayOf(1.0, -2.0, 1.0),
            doubleArrayOf(1.0, -1.99004745483398, 0.99007225036621), w,
        )
    }

    /**
     * K-weighted mean square in dB of one channel (plain samples, no -0.691 offset), integrating
     * PSD bins with frequency in (0, [upperHz]]. The 48 kHz biquad response repeats every 48 kHz,
     * so [upperHz] must not exceed 24 kHz.
     */
    fun kWeightedDb(
        s: ChannelStream,
        fs: Int,
        upperHz: Double,
        n: Int = SEGMENT,
        segments: Int = 128,
    ): Double {
        require(upperHz > 0 && upperHz <= 24_000.0) { "upperHz must be in (0, 24000], got $upperHz" }
        val p = psd(s, n, segments)
        val winPow = 0.375 // mean of Hann^2
        var sum = 0.0
        for (k in 1 until p.size) {
            val f = k.toDouble() * fs / n
            if (f > upperHz) break
            sum += p[k] * kWeightPower(f)
        }
        // Parseval: sum |X|^2 over the full spectrum = n * sum x^2; one-sided -> *2
        val meanSq = 2 * sum / (n.toDouble() * n * segments * winPow)
        return 10 * log10(meanSq)
    }

    /** Converts a linear amplitude to dBFS. */
    fun dbfs(x: Double): Double = 20 * log10(x)
}
