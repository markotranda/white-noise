package io.github.markotranda.whitenoise.audio

import io.github.markotranda.whitenoise.audio.NoiseAnalysis.dbfs
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.lang.management.ManagementFactory
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

class NoiseGeneratorTest {

    private val types = NoiseType.entries
    private val rates = listOf(44_100, 48_000, 96_000)

    private fun slow() = assumeTrue("slow test: run with -Pslow=true", System.getProperty("slow") == "true")

    private fun gainDb(type: NoiseType, fs: Int) = 20 * log10(NoiseGenerator.gain(type, fs).toDouble())

    private fun levelDbk(type: NoiseType, fs: Int, upperHz: Double = NoiseGenerator.LEVEL_BAND_HZ): Double =
        NoiseAnalysis.kWeightedDb(ChannelStream(NoiseGenerator(type, fs)), fs, upperHz)

    // ---------------------------------------------------------------- F-0001.3 spectral slopes

    @Test
    fun `F-0001_3 spectral slope 50 Hz to 12_8 kHz is 0, -3, -6 dB per octave within 0_5 at 44_1, 48, 96 kHz`() {
        val expected = mapOf(NoiseType.WHITE to 0.0, NoiseType.PINK to -3.0, NoiseType.BROWN to -6.0)
        val failures = mutableListOf<String>()
        for (fs in rates) for (type in types) {
            val psd = NoiseAnalysis.psd(ChannelStream(NoiseGenerator(type, fs)), segments = 64)
            val slope = NoiseAnalysis.slopeDbPerOctave(psd, fs, 50.0, 12_800.0)
            println("slope $type @ $fs Hz: %.3f dB/oct".format(slope))
            if (abs(slope - expected.getValue(type)) > 0.5) {
                failures += "$type @ $fs Hz: slope %.3f, expected %.1f ± 0.5".format(slope, expected.getValue(type))
            }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    // ---------------------------------------------------------------- F-0002.5 level match

    private fun assertLevelMatch(fs: Int) {
        val levels = types.associateWith { levelDbk(it, fs) }
        levels.forEach { (t, l) -> println("K-weighted level ≤ 20 kHz, $t @ $fs Hz: %.3f dB".format(l)) }
        for ((t, l) in levels) {
            assertEquals("$t @ $fs Hz level vs TARGET_DBK", NoiseGenerator.TARGET_DBK, l, 0.5)
        }
        val spread = levels.values.max() - levels.values.min()
        assertTrue("level spread at $fs Hz is %.3f dB, must be ≤ 0.5".format(spread), spread <= 0.5)
    }

    @Test
    fun `F-0002_5 K-weighted levels up to 20 kHz match each other and TARGET_DBK within 0_5 dB at 48 kHz`() =
        assertLevelMatch(48_000)

    @Test
    fun `F-0002_5 K-weighted levels up to 20 kHz match each other and TARGET_DBK within 0_5 dB at 44_1 kHz`() =
        assertLevelMatch(44_100)

    @Test
    fun `F-0002_5 K-weighted levels up to 20 kHz match each other and TARGET_DBK within 0_5 dB at 96 kHz`() =
        assertLevelMatch(96_000)

    @Test
    fun `F-0002_5 calibration rawDbk matches measured raw K-weighted level up to 20 kHz at 48 kHz within 0_2 dB`() {
        val fs = NoiseGenerator.CALIBRATION_RATE
        for (type in types) {
            val g = gainDb(type, fs)
            val full = levelDbk(type, fs, 24_000.0) - g
            val band = levelDbk(type, fs, NoiseGenerator.LEVEL_BAND_HZ) - g
            println("raw dB(K) $type @ $fs Hz: full band %.3f, ≤ 20 kHz %.3f, rawDbk %.3f"
                .format(full, band, NoiseGenerator.rawDbk(type)))
            assertEquals("rawDbk($type)", band, NoiseGenerator.rawDbk(type), 0.2)
        }
    }

    // ---------------------------------------------------------------- F-0001.5 peaks

    /**
     * Runs all three types side by side for [seconds] at [fs] in 250 ms chunks and returns the peak
     * absolute value (both channels) of each type, each 50/50 pair mix and the 3-way mix.
     */
    private fun peaks(fs: Int, seconds: Long): Map<String, Double> {
        val chunk = fs / 4
        val gens = types.map { NoiseGenerator(it, fs) }
        val bufs = types.map { FloatArray(chunk * NoiseGenerator.CHANNELS) }
        val a = bufs[0]
        val b = bufs[1]
        val c = bufs[2]
        var pa = 0.0; var pb = 0.0; var pc = 0.0
        var pab = 0.0; var pac = 0.0; var pbc = 0.0; var pabc = 0.0
        val chunks = seconds * 4
        var done = 0L
        while (done++ < chunks) {
            for (i in gens.indices) gens[i].fill(bufs[i], chunk)
            for (i in 0 until chunk * NoiseGenerator.CHANNELS) {
                val x = a[i].toDouble()
                val y = b[i].toDouble()
                val z = c[i].toDouble()
                pa = max(pa, abs(x))
                pb = max(pb, abs(y))
                pc = max(pc, abs(z))
                pab = max(pab, abs(0.5 * x + 0.5 * y))
                pac = max(pac, abs(0.5 * x + 0.5 * z))
                pbc = max(pbc, abs(0.5 * y + 0.5 * z))
                pabc = max(pabc, abs((x + y + z) / 3))
            }
        }
        val (ta, tb, tc) = types
        return linkedMapOf(
            "$ta" to pa, "$tb" to pb, "$tc" to pc,
            "0.5·$ta+0.5·$tb" to pab, "0.5·$ta+0.5·$tc" to pac, "0.5·$tb+0.5·$tc" to pbc,
            "($ta+$tb+$tc)/3" to pabc,
        )
    }

    private fun assertPeaksBelow(fs: Int, seconds: Long) {
        val limit = 0.891
        val p = peaks(fs, seconds)
        p.forEach { (k, v) -> println("peak $k @ $fs Hz over $seconds s: %.4f (%.2f dBFS)".format(v, dbfs(v))) }
        val bad = p.filterValues { it >= limit }
        assertTrue("peaks at or above $limit at $fs Hz: $bad", bad.isEmpty())
    }

    @Test
    fun `F-0001_5 peaks of each type, pair crossfades and 3-way mix stay below 0_891 over 10 minutes at 48 kHz`() =
        assertPeaksBelow(48_000, 10 * 60)

    @Test
    fun `F-0001_5 peaks of each type, pair crossfades and 3-way mix stay below 0_891 over 1 minute at 44_1 kHz`() =
        assertPeaksBelow(44_100, 60)

    @Test
    fun `F-0001_5 peaks of each type, pair crossfades and 3-way mix stay below 0_891 over 1 minute at 96 kHz`() =
        assertPeaksBelow(96_000, 60)

    @Test
    fun `F-0001_5 slow - peaks of each type, pair crossfades and 3-way mix stay below 0_891 over 8 hours at 48 kHz`() {
        slow()
        assertPeaksBelow(48_000, 8 * 3600)
    }

    // ---------------------------------------------------------------- NF-0002.3 brown stability

    @Test
    fun `NF-0002_3 slow - brown over 8 hours has hourly RMS spread below 0_1 dB and hourly DC mean below 0_002`() {
        slow()
        val fs = 48_000
        val chunk = fs / 4
        val gen = NoiseGenerator(NoiseType.BROWN, fs)
        val buf = FloatArray(chunk * NoiseGenerator.CHANNELS)
        val hours = 8
        val framesPerHour = fs.toLong() * 3600
        val rmsDb = Array(NoiseGenerator.CHANNELS) { DoubleArray(hours) }
        val dc = Array(NoiseGenerator.CHANNELS) { DoubleArray(hours) }
        for (h in 0 until hours) {
            val sum = DoubleArray(NoiseGenerator.CHANNELS)
            val sumSq = DoubleArray(NoiseGenerator.CHANNELS)
            repeat((framesPerHour / chunk).toInt()) {
                gen.fill(buf, chunk)
                for (f in 0 until chunk) for (ch in 0 until NoiseGenerator.CHANNELS) {
                    val x = buf[f * NoiseGenerator.CHANNELS + ch].toDouble()
                    sum[ch] += x
                    sumSq[ch] += x * x
                }
            }
            for (ch in 0 until NoiseGenerator.CHANNELS) {
                rmsDb[ch][h] = 10 * log10(sumSq[ch] / framesPerHour)
                dc[ch][h] = sum[ch] / framesPerHour
                println("brown hour ${h + 1} ch $ch: RMS %.4f dB, DC mean %.6f".format(rmsDb[ch][h], dc[ch][h]))
            }
        }
        for (ch in 0 until NoiseGenerator.CHANNELS) {
            val spread = rmsDb[ch].max() - rmsDb[ch].min()
            assertTrue("ch $ch hourly RMS spread %.4f dB must be < 0.1".format(spread), spread < 0.1)
            for (h in 0 until hours) {
                assertTrue("ch $ch hour ${h + 1} DC mean ${dc[ch][h]} must be within ±0.002", abs(dc[ch][h]) < 0.002)
            }
        }
    }

    // ---------------------------------------------------------------- stereo decorrelation

    /** Pearson correlation of L and R over [frames] frames, optionally of their first differences. */
    private fun correlationLR(type: NoiseType, frames: Int, differences: Boolean): Double {
        val fs = 48_000
        val chunk = fs / 4
        val gen = NoiseGenerator(type, fs)
        val buf = FloatArray(chunk * NoiseGenerator.CHANNELS)
        var sl = 0.0; var sr = 0.0; var sll = 0.0; var srr = 0.0; var slr = 0.0
        var prevL = 0.0; var prevR = 0.0
        var count = 0L
        var seen = 0
        while (seen < frames) {
            val n = min(chunk, frames - seen)
            gen.fill(buf, n)
            for (f in 0 until n) {
                val l = buf[2 * f].toDouble()
                val r = buf[2 * f + 1].toDouble()
                val first = seen == 0 && f == 0
                val x = if (differences) l - prevL else l
                val y = if (differences) r - prevR else r
                prevL = l; prevR = r
                if (differences && first) continue
                sl += x; sr += y; sll += x * x; srr += y * y; slr += x * y
                count++
            }
            seen += n
        }
        val cov = slr / count - (sl / count) * (sr / count)
        val vl = sll / count - (sl / count) * (sl / count)
        val vr = srr / count - (sr / count) * (sr / count)
        return cov / sqrt(vl * vr)
    }

    @Test
    fun `stereo white L and R are decorrelated, abs r below 0_01 over 1 M frames`() {
        val r = correlationLR(NoiseType.WHITE, 1_000_000, differences = false)
        println("r(L, R) WHITE: %.5f".format(r))
        assertTrue("|r| = ${abs(r)}", abs(r) < 0.01)
    }

    @Test
    fun `stereo pink and brown first differences of L and R are decorrelated, abs r below 0_01 over 1 M frames`() {
        for (type in listOf(NoiseType.PINK, NoiseType.BROWN)) {
            val r = correlationLR(type, 1_000_000, differences = true)
            println("r(ΔL, ΔR) $type: %.5f".format(r))
            assertTrue("$type |r| = ${abs(r)}", abs(r) < 0.01)
        }
    }

    // ---------------------------------------------------------------- determinism, continuity, offset

    private fun render(type: NoiseType, seed: Long, frames: Int, fs: Int = 48_000): FloatArray {
        val out = FloatArray(frames * NoiseGenerator.CHANNELS)
        NoiseGenerator(type, fs, seed).fill(out, frames)
        return out
    }

    @Test
    fun `determinism same seed gives identical output and different seed gives different output`() {
        for (type in types) {
            val a = render(type, 42L, 10_000)
            val b = render(type, 42L, 10_000)
            val c = render(type, 43L, 10_000)
            assertArrayEquals("$type same seed", a, b, 0f)
            assertFalse("$type different seed must differ", a.contentEquals(c))
        }
    }

    @Test
    fun `determinism default seed constructor equals explicit DEFAULT_SEED`() {
        for (type in types) {
            val a = FloatArray(2_000)
            NoiseGenerator(type, 48_000).fill(a, 1_000)
            assertArrayEquals("$type", render(type, NoiseGenerator.DEFAULT_SEED, 1_000), a, 0f)
        }
    }

    @Test
    fun `continuity filling in chunks of varying sizes equals one big fill`() {
        val sizes = intArrayOf(1, 7, 0, 100, 4093, 12_000, 2, 3_797, 1)
        val total = sizes.sum()
        for (type in types) {
            val big = render(type, 7L, total)
            val chunked = FloatArray(total * NoiseGenerator.CHANNELS)
            val gen = NoiseGenerator(type, 48_000, 7L)
            var pos = 0
            for (s in sizes) {
                gen.fill(chunked, s, pos * NoiseGenerator.CHANNELS)
                pos += s
            }
            assertArrayEquals("$type", big, chunked, 0f)
        }
    }

    @Test
    fun `offset fill writes only the requested range and leaves sentinels untouched`() {
        val sentinel = 12345f
        val frames = 500
        val offset = 7
        for (type in types) {
            val out = FloatArray(offset + frames * NoiseGenerator.CHANNELS + 13) { sentinel }
            NoiseGenerator(type, 48_000, 9L).fill(out, frames, offset)
            for (i in 0 until offset) assertEquals("$type before [$i]", sentinel, out[i], 0f)
            for (i in offset + frames * NoiseGenerator.CHANNELS until out.size) {
                assertEquals("$type after [$i]", sentinel, out[i], 0f)
            }
            val expected = render(type, 9L, frames)
            assertArrayEquals("$type written range", expected,
                out.copyOfRange(offset, offset + frames * NoiseGenerator.CHANNELS), 0f)
        }
    }

    // ---------------------------------------------------------------- argument validation

    @Test
    fun `bad sample rates 0, 7999 and 384001 throw IllegalArgumentException`() {
        for (fs in listOf(0, NoiseGenerator.MIN_SAMPLE_RATE - 1, NoiseGenerator.MAX_SAMPLE_RATE + 1)) {
            assertThrows("fs=$fs", IllegalArgumentException::class.java) { NoiseGenerator(NoiseType.WHITE, fs) }
        }
    }

    @Test
    fun `boundary sample rates 8000 and 384000 are accepted`() {
        val out = FloatArray(20)
        NoiseGenerator(NoiseType.PINK, NoiseGenerator.MIN_SAMPLE_RATE).fill(out, 10)
        NoiseGenerator(NoiseType.PINK, NoiseGenerator.MAX_SAMPLE_RATE).fill(out, 10)
    }

    @Test
    fun `bad fill arguments throw IllegalArgumentException - negative offset, negative frames, offset past size, range past end, 2·frames overflow`() {
        val out = FloatArray(10)
        val cases = listOf(
            "negative offset" to Pair(1, -1),
            "negative frames" to Pair(-1, 0),
            "offset > size" to Pair(0, 11),
            "range past end" to Pair(5, 2),
            "2*frames overflow" to Pair(Int.MAX_VALUE / 2 + 10, 0),
        )
        for (type in types) {
            val gen = NoiseGenerator(type, 48_000)
            for ((name, args) in cases) {
                assertThrows("$type $name", IllegalArgumentException::class.java) {
                    gen.fill(out, args.first, args.second)
                }
            }
        }
    }

    @Test
    fun `fill accepts zero frames at offset equal to size and an exactly full range`() {
        val out = FloatArray(10)
        for (type in types) {
            val gen = NoiseGenerator(type, 48_000)
            gen.fill(out, 0, out.size)
            gen.fill(out, 5, 0)
            gen.fill(out, 4, 2)
        }
    }

    // ---------------------------------------------------------------- allocation

    @Test
    fun `fill is allocation-free - 400 calls of 250 ms at 48 kHz allocate under 1024 bytes on this thread after warm-up`() {
        val bean = ManagementFactory.getThreadMXBean()
        assumeTrue("needs com.sun.management.ThreadMXBean", bean is com.sun.management.ThreadMXBean)
        val sun = bean as com.sun.management.ThreadMXBean
        assumeTrue(sun.isThreadAllocatedMemorySupported && sun.isThreadAllocatedMemoryEnabled)
        val fs = 48_000
        val chunk = fs / 4
        val buf = FloatArray(chunk * NoiseGenerator.CHANNELS)
        for (type in types) {
            val gen = NoiseGenerator(type, fs)
            repeat(100) { gen.fill(buf, chunk) }
            val before = sun.currentThreadAllocatedBytes
            repeat(400) { gen.fill(buf, chunk) }
            val allocated = sun.currentThreadAllocatedBytes - before
            println("allocated by 400 fills of $type: $allocated bytes")
            assertTrue("$type allocated $allocated bytes", allocated < 1024)
        }
    }
}
