package io.github.markotranda.whitenoise.dsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

private const val FS = 48_000

class NoiseTest {

    private fun slope(type: NoiseType) =
        Analysis.slopeDbPerOctave(Analysis.psd(generator(type, 42, FS)), FS, 50.0, 12_800.0)

    @Test fun whiteIsFlat() = assertEquals(0.0, slope(NoiseType.WHITE).also { println("white slope $it") }, 1.0)
    @Test fun pinkFalls3dBPerOctave() = assertEquals(-3.0, slope(NoiseType.PINK).also { println("pink slope $it") }, 1.0)
    @Test fun brownFalls6dBPerOctave() = assertEquals(-6.0, slope(NoiseType.BROWN).also { println("brown slope $it") }, 1.0)

    @Test fun calibrationReport() {
        for (t in NoiseType.entries) {
            val dba = Analysis.aWeightedDb(generator(t, 42, FS), FS)
            val dbk = Analysis.kWeightedDb(generator(t, 42, FS), FS)
            val rms = Analysis.rmsDb(generator(t, 42, FS), FS * 60)
            val gain = Math.pow(10.0, (Levels.TARGET_DBK - dbk) / 20)
            println("CAL $t raw dBA=%.2f dBK=%.2f rawRMS=%.2f gainForTarget=%.6f -> RMS %.2f".format(dba, dbk, rms, gain, rms + 20 * log10(gain)))
        }
    }

    @Test fun levelsMatchWithin1dBK() {
        val v = NoiseType.entries.map { Analysis.kWeightedDb(generator(it, 7, FS), FS, Levels.gainFor(it).toDouble()) }
        val a = NoiseType.entries.map { Analysis.aWeightedDb(generator(it, 7, FS), FS, Levels.gainFor(it).toDouble()) }
        println("level-matched dBK: $v  (dBA for reference: $a)")
        v.forEach { assertEquals(Levels.TARGET_DBK, it, 1.0) }
    }

    /** Peak over [seconds] of audio, with the level-matched gain. */
    private fun peak(type: NoiseType, seconds: Int, useDoubleBrown: Boolean = false): Double {
        val g = if (type == NoiseType.BROWN) Brown(3, FS, useDouble = useDoubleBrown) else generator(type, 3, FS)
        val k = Levels.gainFor(type)
        var p = 0f
        repeat(FS * seconds) { p = max(p, abs(g.next() * k)) }
        return p.toDouble()
    }

    /** Peaks stay below -1 dBFS. A LINEAR crossfade (gains a and 1-a) can never exceed the larger peak; an equal-power one could reach sqrt(2) times it. */
    @Test fun noClippingIncludingCrossfade10min() {
        for (t in NoiseType.entries) {
            val p = peak(t, 600)
            println("PEAK10min $t = %.4f (%.2f dBFS)".format(p, 20 * log10(p)))
            assertTrue("$t peak $p", p < 0.891)
        }
    }

    @Test fun noClipping8h() {
        assumeTrue(System.getProperty("slow") == "true")
        for (t in NoiseType.entries) {
            val p = peak(t, 8 * 3600)
            println("PEAK8h $t = %.4f (%.2f dBFS)".format(p, 20 * log10(p)))
            assertTrue("$t peak $p", p < 0.891)
        }
    }

    /** NF-0002.3: brown noise RMS and DC per hour stay stable over 8 h. Float vs double state compared. */
    @Test fun brownStable8h() {
        assumeTrue(System.getProperty("slow") == "true")
        for (dbl in listOf(false, true)) {
            val g = Brown(11, FS, useDouble = dbl)
            val k = Levels.gainFor(NoiseType.BROWN).toDouble()
            val rmsPerHour = DoubleArray(8); val dcPerHour = DoubleArray(8)
            for (h in 0 until 8) {
                var s = 0.0; var s2 = 0.0
                val n = FS * 3600L
                for (i in 0 until n) { val x = g.next() * k; s += x; s2 += x * x }
                dcPerHour[h] = s / n; rmsPerHour[h] = 10 * log10(s2 / n)
            }
            println("BROWN8h double=$dbl rmsDb=${rmsPerHour.map { "%.3f".format(it) }} dc=${dcPerHour.map { "%.5f".format(it) }}")
            val spread = rmsPerHour.max() - rmsPerHour.min()
            assertTrue("rms spread $spread dB", spread < 0.5)
            dcPerHour.forEach { assertTrue("dc $it", abs(it) < 0.01) }
        }
    }

    /** x86 JVM throughput: relative figure only. */
    @Test fun benchmark() {
        val buf = FloatArray(FS / 4 * 2)
        for (t in NoiseType.entries) {
            val s = StereoNoise(t, FS)
            repeat(400) { s.render(buf, FS / 4, 0.5f) } // warm-up, 100 s
            val seconds = 600
            val t0 = System.nanoTime()
            repeat(seconds * 4) { s.render(buf, FS / 4, 0.5f) }
            val ns = System.nanoTime() - t0
            println("BENCH $t stereo: %.2f ns/frame, %.3f%% of one core".format(ns.toDouble() / (seconds * FS), ns / 1e7 / seconds))
        }
    }
}
