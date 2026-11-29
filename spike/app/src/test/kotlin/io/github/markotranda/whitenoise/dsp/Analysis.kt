package io.github.markotranda.whitenoise.dsp

import kotlin.math.*

object Analysis {
    /** In-place radix-2 FFT. */
    fun fft(re: DoubleArray, im: DoubleArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) { var t = re[i]; re[i] = re[j]; re[j] = t; t = im[i]; im[i] = im[j]; im[j] = t }
        }
        var len = 2
        while (len <= n) {
            val ang = -2 * PI / len
            val wr = cos(ang); val wi = sin(ang)
            var i = 0
            while (i < n) {
                var cr = 1.0; var ci = 0.0
                for (k in 0 until len / 2) {
                    val ar = re[i + k + len / 2] * cr - im[i + k + len / 2] * ci
                    val ai = re[i + k + len / 2] * ci + im[i + k + len / 2] * cr
                    re[i + k + len / 2] = re[i + k] - ar; im[i + k + len / 2] = im[i + k] - ai
                    re[i + k] += ar; im[i + k] += ai
                    val ncr = cr * wr - ci * wi; ci = cr * wi + ci * wr; cr = ncr
                }
                i += len
            }
            len = len shl 1
        }
    }

    /** Welch PSD (Hann, no overlap), averaged over [segments] segments of size [n]. Bin k = k*fs/n. */
    fun psd(g: Generator, n: Int = 16384, segments: Int = 64): DoubleArray {
        val acc = DoubleArray(n / 2)
        val win = DoubleArray(n) { 0.5 - 0.5 * cos(2 * PI * it / n) }
        repeat(segments) {
            val re = DoubleArray(n) { g.next() * win[it] }
            val im = DoubleArray(n)
            fft(re, im)
            for (k in 0 until n / 2) acc[k] += re[k] * re[k] + im[k] * im[k]
        }
        return acc
    }

    /** Power in an octave band [f, 2f). */
    fun bandPower(psd: DoubleArray, fs: Int, lo: Double, hi: Double): Double {
        val n = psd.size * 2
        val a = ceil(lo * n / fs).toInt(); val b = floor(hi * n / fs).toInt()
        var s = 0.0
        for (k in a until min(b, psd.size)) s += psd[k]
        return s
    }

    /** Least-squares slope in dB per octave of per-Hz power density over octave bands from lo to hi. */
    fun slopeDbPerOctave(psd: DoubleArray, fs: Int, lo: Double, hi: Double): Double {
        val xs = ArrayList<Double>(); val ys = ArrayList<Double>()
        var f = lo
        while (f * 2 <= hi) {
            val density = bandPower(psd, fs, f, 2 * f) / f // per Hz
            xs += log2(f); ys += 10 * log10(density)
            f *= 2
        }
        val mx = xs.average(); val my = ys.average()
        return xs.indices.sumOf { (xs[it] - mx) * (ys[it] - my) } / xs.indices.sumOf { (xs[it] - mx).pow(2) }
    }

    /** A-weighting gain (linear power) at f, IEC 61672. */
    fun aWeightPower(f: Double): Double {
        val f2 = f * f
        val ra = (12194.0.pow(2) * f2 * f2) /
            ((f2 + 20.6.pow(2)) * sqrt((f2 + 107.7.pow(2)) * (f2 + 737.9.pow(2))) * (f2 + 12194.0.pow(2)))
        val a = ra * 10.0.pow(2.0 / 20) // +2.00 dB normalisation at 1 kHz
        return a * a
    }

    private fun biquadPow(b: DoubleArray, a: DoubleArray, w: Double): Double {
        fun mag2(c: DoubleArray): Double {
            val re = c[0] + c[1] * cos(w) + c[2] * cos(2 * w)
            val im = -c[1] * sin(w) - c[2] * sin(2 * w)
            return re * re + im * im
        }
        return mag2(b) / mag2(a)
    }

    /** ITU-R BS.1770 K-weighting power gain at f (coefficients for 48 kHz). */
    fun kWeightPower(f: Double): Double {
        val w = 2 * PI * f / 48_000
        return biquadPow(doubleArrayOf(1.53512485958697, -2.69169618940638, 1.19839281085285),
            doubleArrayOf(1.0, -1.69065929318241, 0.73248077421585), w) *
            biquadPow(doubleArrayOf(1.0, -2.0, 1.0), doubleArrayOf(1.0, -1.99004745483398, 0.99007225036621), w)
    }

    /** K-weighted mean square in dB (BS.1770 loudness minus its -0.691 offset; one channel). */
    fun kWeightedDb(g: Generator, fs: Int, gain: Double = 1.0): Double = weightedDb(g, fs, gain, ::kWeightPower)

    fun aWeightedDb(g: Generator, fs: Int, gain: Double = 1.0): Double = weightedDb(g, fs, gain, ::aWeightPower)

    /** A-weighted RMS in dBFS (a full-scale sine = 0 dB convention not applied; plain RMS of samples). */
    private fun weightedDb(g: Generator, fs: Int, gain: Double, weight: (Double) -> Double): Double {
        val n = 16384; val segs = 64
        val p = psd(g, n, segs)
        val winPow = 0.375 // mean of Hann^2
        var s = 0.0
        for (k in 1 until p.size) s += p[k] * weight(k.toDouble() * fs / n)
        // Parseval: sum|X|^2 over full spectrum = n * sum x^2; one-sided -> *2
        val meanSq = 2 * s / (n.toDouble() * n * segs * winPow)
        return 10 * log10(meanSq * gain * gain)
    }

    fun rmsDb(g: Generator, samples: Int, gain: Double = 1.0): Double {
        var s = 0.0
        repeat(samples) { val x = g.next() * gain; s += x * x }
        return 10 * log10(s / samples)
    }
}
