package io.github.markotranda.whitenoise.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt

private const val SR = 48_000
private const val BLOCK = 12_000
private const val CB = LevelEngine.CONTROL_FRAMES

/** Float slack on top of MAX_STEP for rounding in the per-frame differences. */
private const val STEP_EPS = 1e-6f

private fun seconds(s: Double): Int = Math.round(s * SR).toInt()

/** The level tolerance of the brief: 1e-6 absolute plus 1e-5 relative. */
private fun levelTol(expected: Float): Float = 1e-6f + 1e-5f * abs(expected)

private fun near(actual: Float, expected: Float): Boolean = abs(actual - expected) <= levelTol(expected)

private fun db(gain: Float): Double = 20.0 * log10(gain.toDouble())

private fun assertInRange(what: String, value: Long, lo: Int, hi: Int) {
    assertTrue(
        "$what: $value frames (${value.toDouble() / SR} s) not in [$lo, $hi] (${lo.toDouble() / SR}..${hi.toDouble() / SR} s)",
        value >= lo && value <= hi,
    )
}

/** Called per rendered frame: absolute frame index, total gain, the gain buffers and the index into them. */
private typealias FrameFn = (index: Long, total: Float, gains: Array<FloatArray>, k: Int) -> Unit

/** Frame (relative to an origin) at which a condition first holds, and from which on it holds to the end. */
private class Reach(val first: Long, val settled: Long)

/**
 * Drives a [LevelEngine] in blocks into preallocated gain arrays, checks every gain is in [0, 1], and tracks
 * running quantities: the largest per-frame step of any type's gain or of the total (across render calls),
 * the last total, and the absolute frame count.
 */
private class Probe(val engine: LevelEngine, val typeCount: Int = 3) {
    val gains: Array<FloatArray> = Array(typeCount) { FloatArray(BLOCK) }
    var frame = 0L
        private set
    var lastTotal = 0f
        private set
    var maxStep = 0f
        private set
    var maxStepFrame = -1L
        private set

    // The engine starts STOPPED, i.e. silent, so the previous frame is all zeros.
    private val prev = FloatArray(typeCount)
    private var prevTotal = 0f
    private var skipNextStep = false

    fun render(frames: Int, chunks: IntArray = DEFAULT_CHUNKS, onFrame: FrameFn? = null) {
        var left = frames
        var c = 0
        while (left > 0) {
            val n = minOf(chunks[c % chunks.size], left, BLOCK)
            c++
            engine.render(n, gains)
            for (k in 0 until n) {
                var total = 0f
                for (i in 0 until typeCount) {
                    val g = gains[i][k]
                    if (!(g >= 0f && g <= 1f)) fail("gain of type $i out of [0, 1] at frame $frame: $g")
                    if (!skipNextStep) {
                        val d = abs(g - prev[i])
                        if (d > maxStep) {
                            maxStep = d; maxStepFrame = frame
                        }
                    }
                    prev[i] = g
                    total += g
                }
                if (!skipNextStep) {
                    val d = abs(total - prevTotal)
                    if (d > maxStep) {
                        maxStep = d; maxStepFrame = frame
                    }
                }
                skipNextStep = false
                prevTotal = total
                onFrame?.invoke(frame, total, gains, k)
                frame++
            }
            lastTotal = prevTotal
            left -= n
        }
    }

    fun totalAt(k: Int): Float {
        var total = 0f
        for (i in 0 until typeCount) total += gains[i][k]
        return total
    }

    /** Forget the step history and ignore the next frame's step (used around stop(), the one hard cut). */
    fun resetSteps() {
        maxStep = 0f
        maxStepFrame = -1L
        skipNextStep = true
    }

    fun assertNoStep(what: String) {
        assertTrue(
            "$what: largest per-frame step $maxStep at frame $maxStepFrame exceeds MAX_STEP ${LevelEngine.MAX_STEP}",
            maxStep <= LevelEngine.MAX_STEP + STEP_EPS,
        )
    }

    companion object {
        val DEFAULT_CHUNKS = intArrayOf(BLOCK)
    }
}

/** Renders [frames] and reports when [pred] on the total first holds and from when on it keeps holding. */
private fun Probe.track(frames: Int, origin: Long = frame, pred: (Float) -> Boolean): Reach {
    val start = frame
    var first = Long.MAX_VALUE
    var lastOff = -1L
    render(frames) { i, total, _, _ ->
        if (pred(total)) {
            if (first == Long.MAX_VALUE) first = i - origin
        } else {
            lastOff = i
        }
    }
    val settled = (if (lastOff < 0) start else lastOff + 1) - origin
    return Reach(first, settled)
}

/**
 * Renders [frames] of a fade-in towards [target] scheduled to end [endFrame] frames after [origin], checking
 * the Fade-in end guarantee: strictly below the target before end - one control block, equal to it from
 * end + one control block on. Returns when the target is first and finally reached.
 */
private fun Probe.fadeIn(target: Float, endFrame: Int, frames: Int, origin: Long = frame): Reach {
    val start = frame
    var first = Long.MAX_VALUE
    var lastOff = -1L
    var violation: String? = null
    render(frames) { i, total, _, _ ->
        val rel = i - origin
        if (near(total, target)) {
            if (first == Long.MAX_VALUE) first = rel
        } else {
            lastOff = i
        }
        if (violation == null) {
            if (rel < endFrame - CB && total >= target) {
                violation = "total $total not strictly below $target at frame $rel (fade end $endFrame)"
            } else if (rel >= endFrame + CB && !near(total, target)) {
                violation = "total $total not equal to $target at frame $rel (fade end $endFrame)"
            }
        }
    }
    violation?.let { fail(it) }
    val settled = (if (lastOff < 0) start else lastOff + 1) - origin
    return Reach(first, settled)
}

/** Renders both probes in lockstep and requires the same total on every frame (level tolerance). */
private fun renderCompare(a: Probe, b: Probe, frames: Int, what: String) {
    var left = frames
    while (left > 0) {
        val n = minOf(BLOCK, left)
        a.render(n)
        b.render(n)
        for (k in 0 until n) {
            val ta = a.totalAt(k)
            val tb = b.totalAt(k)
            if (!near(ta, tb)) fail("$what: total $ta differs from reference $tb at frame ${a.frame - n + k}")
        }
        left -= n
    }
}

private fun fresh(
    volume: Int = 100,
    longFade: Boolean = false,
    type: Int = 0,
): Probe = Probe(LevelEngine(SR, 3, type, volume, longFade))

/** An engine that has faded in (3 s) and is PLAYING at [volume] with no duck. */
private fun playing(volume: Int = 100, type: Int = 0): Probe {
    val p = fresh(volume = volume, type = type)
    p.engine.play()
    p.render(seconds(4.0))
    assertEquals(LevelEngine.State.PLAYING, p.engine.state)
    assertTrue("total ${p.lastTotal} at set volume $volume", near(p.lastTotal, VolumeCurve.gainForPercent(volume)))
    return p
}

class LevelEngineTest {

    // F-0004.1: with the toggle off, the fade-in reaches the set volume in 2-4 s, and not before 2 s.
    @Test
    fun shortFadeInReachesSetVolumeInTwoToFourSecondsAndNotBefore() {
        for (v in intArrayOf(100, 50, 1)) {
            val p = fresh(volume = v)
            p.engine.play()
            assertEquals(LevelEngine.State.FADING_IN, p.engine.state)
            assertFalse(p.engine.isStopped)
            val target = VolumeCurve.gainForPercent(v)
            val r = p.fadeIn(target, seconds(LevelEngine.SHORT_FADE_SECONDS), seconds(5.0))
            assertTrue("v=$v: reached at ${r.first} frames, before 2 s", r.first >= seconds(2.0))
            assertInRange("v=$v: short fade-in end", r.settled, seconds(2.0), seconds(4.0))
            assertInRange("v=$v: short fade-in end vs schedule", r.settled, seconds(3.0) - CB, seconds(3.0) + CB)
            assertEquals(LevelEngine.State.PLAYING, p.engine.state)
            p.assertNoStep("v=$v short fade-in")
        }
    }

    // F-0004.2: with the toggle on, the fade-in reaches the set volume in 55-65 s with no step above MAX_STEP.
    @Test
    fun longFadeInReachesSetVolumeInFiftyFiveToSixtyFiveSecondsWithoutSteps() {
        val p = fresh(longFade = true)
        p.engine.play()
        val r = p.fadeIn(1f, seconds(LevelEngine.LONG_FADE_SECONDS), seconds(61.0))
        assertTrue("reached at ${r.first} frames, before 55 s", r.first >= seconds(55.0))
        assertInRange("long fade-in end", r.settled, seconds(55.0), seconds(65.0))
        assertEquals(LevelEngine.State.PLAYING, p.engine.state)
        p.assertNoStep("long fade-in")
    }

    // F-0004 (perceptually even fade): at 25/50/75 % of the fade time the gain is within 1 dB of gain(f * uSet).
    @Test
    fun fadeInIsPerceptuallyEven() {
        val fs = floatArrayOf(0.25f, 0.5f, 0.75f)
        for ((v, long) in listOf(100 to false, 50 to false, 100 to true)) {
            val p = fresh(volume = v, longFade = long)
            val fadeFrames = seconds(if (long) LevelEngine.LONG_FADE_SECONDS else LevelEngine.SHORT_FADE_SECONDS)
            val sampleAt = LongArray(fs.size) { (fadeFrames * fs[it].toDouble()).toLong() }
            val sampled = FloatArray(fs.size) { Float.NaN }
            p.engine.play()
            val origin = p.frame
            p.render(fadeFrames) { i, total, _, _ ->
                val rel = i - origin
                for (j in sampleAt.indices) if (rel == sampleAt[j]) sampled[j] = total
            }
            val uSet = VolumeCurve.position(v)
            for (j in fs.indices) {
                val expected = VolumeCurve.gain(fs[j] * uSet)
                assertTrue("v=$v long=$long f=${fs[j]}: total ${sampled[j]} is not positive", sampled[j] > 0f)
                assertEquals(
                    "v=$v long=$long: dB at f=${fs[j]} (total ${sampled[j]} vs $expected)",
                    db(expected), db(sampled[j]), 1.0,
                )
            }
        }
    }

    // F-0004.3: toggling on during a 3 s fade doesn't lengthen it; the next fade-in is 60 s.
    @Test
    fun toggleOnDuringShortFadeKeepsItShortAndNextFadeIsLong() {
        val p = fresh()
        p.engine.play()
        p.render(seconds(1.0))
        p.engine.setLongFade(true)
        assertTrue(p.engine.longFade)
        val r = p.fadeIn(1f, seconds(LevelEngine.SHORT_FADE_SECONDS), seconds(3.5), origin = 0L)
        assertInRange("fade after toggle on", r.settled, seconds(2.0), seconds(4.0))
        assertInRange("fade after toggle on vs schedule", r.settled, seconds(3.0) - CB, seconds(3.0) + CB)

        p.engine.pause()
        p.render(seconds(1.5))
        assertTrue(p.engine.isStopped)
        p.engine.play()
        val r2 = p.fadeIn(1f, seconds(LevelEngine.LONG_FADE_SECONDS), seconds(61.0))
        assertInRange("next fade-in after toggle on", r2.settled, seconds(55.0), seconds(65.0))
        p.assertNoStep("toggle on")
    }

    // F-0004.3 (converse): toggling off during a 60 s fade keeps it at 60 s; the next fade-in is 3 s.
    @Test
    fun toggleOffDuringLongFadeKeepsItLong() {
        val p = fresh(longFade = true)
        p.engine.play()
        p.render(seconds(10.0))
        p.engine.setLongFade(false)
        assertFalse(p.engine.longFade)
        val r = p.fadeIn(1f, seconds(LevelEngine.LONG_FADE_SECONDS), seconds(51.0), origin = 0L)
        assertInRange("fade after toggle off", r.settled, seconds(55.0), seconds(65.0))

        p.engine.pause()
        p.render(seconds(1.5))
        assertTrue(p.engine.isStopped)
        p.engine.play()
        val r2 = p.fadeIn(1f, seconds(LevelEngine.SHORT_FADE_SECONDS), seconds(4.0))
        assertInRange("next fade-in after toggle off", r2.settled, seconds(2.0), seconds(4.0))
        p.assertNoStep("toggle off")
    }

    // F-0004.4: raising the volume from 50 % to 100 % at 30 s into a 60 s fade ends at 1 at the original end time.
    @Test
    fun volumeRaisedMidLongFadeEndsAtNewLevelAtOriginalEndTime() {
        val p = fresh(volume = 50, longFade = true)
        p.engine.play()
        p.render(seconds(30.0))
        assertTrue(p.lastTotal > 0f && p.lastTotal < VolumeCurve.gainForPercent(50))
        p.engine.setVolume(100)
        assertEquals(100, p.engine.volumePercent)
        val r = p.track(seconds(31.0), origin = 0L) { near(it, 1f) }
        val end = seconds(LevelEngine.LONG_FADE_SECONDS)
        assertTrue("reached 1 at ${r.first} frames, earlier than 60 s - one block", r.first >= end - CB)
        assertInRange("raised-volume fade end", r.settled, end - CB, end + CB)
        assertEquals(LevelEngine.State.PLAYING, p.engine.state)
        p.assertNoStep("volume raised mid fade")
    }

    // F-0004 behavior 2, F-0003 behavior 4: play during a pause fades in from the current position.
    @Test
    fun playDuringPauseFadesInFromCurrentPosition() {
        val p = playing()
        p.engine.pause()
        p.render(seconds(0.5))
        assertEquals(LevelEngine.State.PAUSING, p.engine.state)
        val half = VolumeCurve.gain(0.5f)
        assertEquals("level half-way through the pause", half, p.lastTotal, 0.02f * half)

        p.engine.play()
        assertEquals(LevelEngine.State.FADING_IN, p.engine.state)
        val r = p.track(seconds(2.5)) { near(it, 1f) }
        assertTrue("back at full after ${r.first} frames, before 1.4 s", r.first >= seconds(1.4))
        assertInRange("fade back to full", r.settled, seconds(1.4), seconds(1.6))
        assertEquals(LevelEngine.State.PLAYING, p.engine.state)
        p.assertNoStep("play during pause")
    }

    // F-0003.2: a pause at full level reaches 0 in 0.9-1.1 s, then isStopped, with no step.
    @Test
    fun pauseAtFullLevelReachesSilenceInAboutOneSecond() {
        val p = playing()
        p.engine.pause()
        assertEquals(LevelEngine.State.PAUSING, p.engine.state)
        assertFalse(p.engine.isStopped)
        val r = p.track(seconds(1.25)) { it == 0f }
        assertEquals("the total first becomes 0 and then stays 0", r.first, r.settled)
        assertInRange("pause", r.settled, seconds(0.9), seconds(1.1))
        assertInRange("pause vs schedule", r.settled, seconds(1.0) - CB, seconds(1.0) + CB)
        assertTrue(p.engine.isStopped)
        assertEquals(LevelEngine.State.STOPPED, p.engine.state)
        p.assertNoStep("pause at full level")
    }

    // F-0003.3: a pause half-way through a 60 s fade falls from the partial level to 0 in 0.9-1.1 s, no step.
    @Test
    fun pauseDuringLongFadeFallsFromPartialLevelInAboutOneSecond() {
        val p = fresh(longFade = true)
        p.engine.play()
        p.render(seconds(30.0))
        val partial = p.lastTotal
        assertTrue("partial level $partial", partial > 0.01f && partial < 1f)
        p.engine.pause()
        assertEquals(LevelEngine.State.PAUSING, p.engine.state)
        var peak = 0f
        val r = p.track(seconds(1.25)) {
            if (it > peak) peak = it
            it == 0f
        }
        assertEquals("the total first becomes 0 and then stays 0", r.first, r.settled)
        assertInRange("pause during fade", r.settled, seconds(0.9), seconds(1.1))
        assertTrue(p.engine.isStopped)
        // The pause starts from the partial level (a rise would be the fade continuing).
        assertTrue("pause rose above the partial level: $peak > $partial", peak <= partial + LevelEngine.MAX_STEP)
        p.assertNoStep("pause during long fade")
    }

    // F-0002.2: a crossfade 0 -> 2 at 100 % lasts about 1 s, sums to 1, ends at 0 / 1, with no step.
    @Test
    fun crossfadeLastsAboutOneSecondAndSumsToOne() {
        val p = playing()
        p.engine.setType(2)
        assertEquals(2, p.engine.selectedType)
        assertFalse(p.engine.isSteady)
        val origin = p.frame
        var lastG0On = -1L
        var lastG2Off = -1L
        var g2Mid = Float.NaN
        var bad: String? = null
        val mid = seconds(LevelEngine.CROSSFADE_SECONDS / 2)
        val check: FrameFn = { i, total, g, k ->
            val rel = i - origin
            if (bad == null && !near(total, 1f)) bad = "total $total != 1 at frame $rel"
            if (bad == null && g[1][k] != 0f) bad = "type 1 gain ${g[1][k]} at frame $rel"
            if (g[0][k] != 0f) lastG0On = rel
            if (!near(g[2][k], 1f)) lastG2Off = rel
            if (rel == mid.toLong()) g2Mid = g[2][k]
        }
        p.render(BLOCK, onFrame = check)
        assertTrue(p.engine.isActive(0))
        assertTrue(p.engine.isActive(2))
        assertFalse(p.engine.isActive(1))
        p.render(seconds(2.0) - BLOCK, onFrame = check)
        bad?.let { fail(it) }

        assertInRange("type 0 fade-out", lastG0On + 1, seconds(0.9), seconds(1.1))
        assertInRange("type 2 fade-in", lastG2Off + 1, seconds(0.9), seconds(1.1))
        assertEquals("linear crossfade half-way", 0.5f, g2Mid, 0.02f)
        assertEquals(0f, p.gains[0][BLOCK - 1], 0f)
        assertTrue(near(p.gains[2][BLOCK - 1], 1f))
        assertTrue(p.engine.isSteady)
        p.render(BLOCK)
        assertFalse(p.engine.isActive(0))
        assertTrue(p.engine.isActive(2))
        p.assertNoStep("crossfade")
    }

    // F-0002.3: a crossfade doesn't change the level schedule of a fade-in, a pause fade or a duck ramp.
    @Test
    fun crossfadeKeepsFadePauseAndDuckSchedules() {
        // During a 60 s fade-in, 20 s in.
        val a = fresh(longFade = true)
        val b = fresh(longFade = true)
        a.engine.play()
        b.engine.play()
        renderCompare(a, b, seconds(20.0), "before switch")
        a.engine.setType(2)
        renderCompare(a, b, seconds(3.0), "crossfade during fade-in")
        assertTrue(near(a.gains[2][BLOCK - 1], a.totalAt(BLOCK - 1)))
        a.assertNoStep("crossfade during fade-in")

        // During a pause fade.
        val c = playing()
        val d = playing()
        c.engine.pause()
        d.engine.pause()
        renderCompare(c, d, seconds(0.25), "pause before switch")
        c.engine.setType(1)
        renderCompare(c, d, seconds(1.0), "crossfade during pause")
        assertTrue(c.engine.isStopped)
        assertTrue(d.engine.isStopped)
        c.assertNoStep("crossfade during pause")

        // During a duck ramp, down and up.
        val e = playing()
        val f = playing()
        e.engine.setDuck(0.2f)
        f.engine.setDuck(0.2f)
        renderCompare(e, f, seconds(0.5), "duck before switch")
        e.engine.setType(2)
        renderCompare(e, f, seconds(2.0), "crossfade during duck down")
        e.engine.setDuck(1f)
        f.engine.setDuck(1f)
        renderCompare(e, f, seconds(0.5), "duck up before switch")
        e.engine.setType(1)
        renderCompare(e, f, seconds(3.5), "crossfade during duck up")
        e.assertNoStep("crossfade during duck")
    }

    // F-0002.4: rapid switching across all three types never gives a total of 0 and has no step.
    @Test
    fun rapidSwitchingNeverSilencesAndHasNoStep() {
        for (period in intArrayOf(seconds(0.1), CB)) {
            val p = playing()
            var next = 1
            var rendered = 0
            var bad: String? = null
            while (rendered < seconds(3.0)) {
                p.engine.setType(next)
                assertEquals(next, p.engine.selectedType)
                next = (next + 1) % 3
                p.render(period) { i, total, _, _ ->
                    if (bad == null && (total <= 0f || !near(total, 1f))) {
                        bad = "period $period: total $total at frame $i"
                    }
                }
                rendered += period
            }
            bad?.let { fail(it) }
            p.assertNoStep("rapid switching every $period frames")
        }
    }

    // F-0002.1 (logic part): selecting the selected type is a no-op; selecting while stopped switches at once.
    @Test
    fun selectingSelectedTypeIsNoOpAndSelectingWhileStoppedSwitchesAtOnce() {
        val p = playing()
        assertTrue(p.engine.isSteady)
        p.engine.setType(0)
        assertEquals(0, p.engine.selectedType)
        assertTrue(p.engine.isSteady)
        p.render(BLOCK) { i, _, g, k ->
            if (g[0][k] != 1f || g[1][k] != 0f || g[2][k] != 0f) {
                fail("frame $i: ${g[0][k]}, ${g[1][k]}, ${g[2][k]} after re-selecting type 0")
            }
        }

        val q = fresh()
        q.engine.setType(1)
        assertEquals(1, q.engine.selectedType)
        assertTrue(q.engine.isSteady)
        q.engine.play()
        q.render(seconds(4.0)) { i, _, g, k ->
            if (g[0][k] != 0f || g[2][k] != 0f) fail("frame $i: unselected type audible: ${g[0][k]}, ${g[2][k]}")
        }
        assertTrue(near(q.gains[1][BLOCK - 1], 1f))
        assertTrue(q.engine.isActive(1))
        assertFalse(q.engine.isActive(0))
        assertFalse(q.engine.isActive(2))

        // Again after a pause has completed.
        q.engine.pause()
        q.render(seconds(1.25))
        assertTrue(q.engine.isStopped)
        q.engine.setType(2)
        assertEquals(2, q.engine.selectedType)
        q.engine.play()
        q.render(seconds(4.0)) { i, _, g, k ->
            if (g[0][k] != 0f || g[1][k] != 0f) fail("frame $i: unselected type audible: ${g[0][k]}, ${g[1][k]}")
        }
        assertTrue(near(q.gains[2][BLOCK - 1], 1f))
        q.assertNoStep("select while stopped")
    }

    // F-0007.2 (logic part): slider jumps while playing are smoothed and reach the target within 0.2 s.
    @Test
    fun sliderJumpsWhilePlayingAreSmoothedAndSettleWithinPointTwoSeconds() {
        val p = playing(volume = 1)
        val low = VolumeCurve.gainForPercent(1)

        p.engine.setVolume(100)
        assertEquals(100, p.engine.volumePercent)
        assertFalse(p.engine.isSteady)
        val up = p.track(seconds(0.5)) { near(it, 1f) }
        assertTrue("1 -> 100 settled after ${up.settled} frames", up.settled <= seconds(0.2))

        p.engine.setVolume(1)
        assertEquals(1, p.engine.volumePercent)
        val down = p.track(seconds(0.5)) { near(it, low) }
        assertTrue("100 -> 1 settled after ${down.settled} frames", down.settled <= seconds(0.2))

        // Reversal in the middle of a slew.
        p.engine.setVolume(100)
        p.render(seconds(0.05))
        p.engine.setVolume(1)
        val back = p.track(seconds(0.5)) { near(it, low) }
        assertTrue("reversal settled after ${back.settled} frames", back.settled <= seconds(0.2))

        assertTrue(p.engine.isSteady)
        p.assertNoStep("slider jumps")
    }

    // F-0007.2 (logic part): while stopped, setVolume changes the next fade's target.
    @Test
    fun setVolumeWhileStoppedChangesNextFadeTarget() {
        val p = fresh()
        p.engine.setVolume(40)
        assertEquals(40, p.engine.volumePercent)
        assertTrue(p.engine.isSteady)
        p.engine.play()
        val target = VolumeCurve.gainForPercent(40)
        val r = p.fadeIn(target, seconds(LevelEngine.SHORT_FADE_SECONDS), seconds(4.0))
        assertInRange("fade to 40 %", r.settled, seconds(2.0), seconds(4.0))
        p.assertNoStep("fade to 40 %")
    }

    // F-0010 behaviors 1, 2: duck to 0.2 in 1 s (linear in dB), back to 1 in 3 s, no step.
    @Test
    fun duckRampsDownInOneSecondAndUpInThreeSeconds() {
        val p = playing()
        p.engine.setDuck(0.2f)
        assertFalse(p.engine.isSteady)
        val downOrigin = p.frame
        p.render(seconds(0.5))
        val halfDown = sqrt(0.2f) // half-way in dB
        assertEquals("half-way down", halfDown, p.lastTotal, 0.01f * halfDown)
        val down = p.track(seconds(1.0), downOrigin) { near(it, 0.2f) }
        assertInRange("duck down", down.settled, seconds(LevelEngine.DUCK_DOWN_SECONDS) - CB, seconds(LevelEngine.DUCK_DOWN_SECONDS) + CB)
        assertEquals(0.2f, p.engine.duckFactor, 0.2f * 1e-5f + 1e-6f)

        p.engine.setDuck(1f)
        val upOrigin = p.frame
        p.render(seconds(1.5))
        assertEquals("half-way up", halfDown, p.lastTotal, 0.01f * halfDown)
        val up = p.track(seconds(2.0), upOrigin) { near(it, 1f) }
        assertInRange("duck up", up.settled, seconds(LevelEngine.DUCK_UP_SECONDS) - CB, seconds(LevelEngine.DUCK_UP_SECONDS) + CB)
        assertEquals(1f, p.engine.duckFactor, 1e-5f)
        assertTrue(p.engine.isSteady)
        p.assertNoStep("duck")
    }

    // F-0010 behavior 4: a duck during a 60 s fade scales it without changing its schedule.
    @Test
    fun duckDuringLongFadeKeepsFadeSchedule() {
        val a = fresh(longFade = true)
        val b = fresh(longFade = true)
        a.engine.play()
        b.engine.play()
        renderCompare(a, b, seconds(10.0), "before duck")
        a.engine.setDuck(0.2f)

        val end = seconds(LevelEngine.LONG_FADE_SECONDS)
        var lastOff = -1L
        var bad: String? = null
        val chunks = (seconds(61.0) - seconds(10.0)) / CB
        repeat(chunks) {
            a.render(CB) { i, total, _, _ -> if (!near(total, 0.2f)) lastOff = i }
            b.render(CB)
            // Control-block end: the total equals gain(uOut) * duckFactor, so dividing out the duck gives the
            // unducked level.
            val ta = a.totalAt(CB - 1)
            val tb = b.totalAt(CB - 1)
            val d = a.engine.duckFactor
            val tol = levelTol(ta) / d + levelTol(tb)
            if (bad == null && abs(ta / d - tb) > tol) {
                bad = "at frame ${a.frame - 1}: total $ta / duck $d = ${ta / d} vs unducked $tb"
            }
        }
        bad?.let { fail(it) }
        assertInRange("ducked fade end", lastOff + 1, end - CB, end + CB)
        assertEquals(LevelEngine.State.PLAYING, a.engine.state)
        assertEquals(0.2f, a.engine.duckFactor, 0.2f * 1e-5f + 1e-6f)
        a.assertNoStep("duck during long fade")
    }

    // F-0010: duckFactor is back to 1 after a pause completes and after stop().
    @Test
    fun duckResetsToOneWhenStopped() {
        val p = playing()
        p.engine.setDuck(0.2f)
        p.render(seconds(1.5))
        assertEquals(0.2f, p.engine.duckFactor, 0.2f * 1e-5f + 1e-6f)
        p.engine.pause()
        p.render(seconds(1.25))
        assertTrue(p.engine.isStopped)
        assertEquals(1f, p.engine.duckFactor, 1e-6f)

        // The next fade-in goes to the full, unducked level.
        p.engine.play()
        val r = p.fadeIn(1f, seconds(LevelEngine.SHORT_FADE_SECONDS), seconds(4.0))
        assertInRange("fade-in after ducked pause", r.settled, seconds(2.0), seconds(4.0))

        p.engine.setDuck(0.3f)
        p.render(seconds(0.5))
        assertTrue(p.engine.duckFactor < 1f)
        p.engine.stop()
        assertEquals(1f, p.engine.duckFactor, 1e-6f)
    }

    // F-0003 / interface: stop() cuts to 0 at once; a following play() fades in from silence.
    @Test
    fun stopCutsAtOnceAndNextPlayFadesInFromSilence() {
        val p = playing()
        p.engine.stop()
        assertTrue(p.engine.isStopped)
        assertEquals(LevelEngine.State.STOPPED, p.engine.state)
        p.resetSteps() // the hard cut is the one allowed step
        p.render(BLOCK) { i, _, g, k ->
            for (t in 0 until 3) if (g[t][k] != 0f) fail("type $t gain ${g[t][k]} at frame $i after stop()")
        }
        assertFalse(p.engine.isActive(0))
        assertTrue(p.engine.isSteady)

        p.engine.play()
        var firstTotal = Float.NaN
        val origin = p.frame
        p.render(1) { _, total, _, _ -> firstTotal = total }
        assertTrue("first frame after play: $firstTotal", firstTotal <= LevelEngine.MAX_STEP + STEP_EPS)
        val r = p.fadeIn(1f, seconds(LevelEngine.SHORT_FADE_SECONDS), seconds(4.0) - 1, origin)
        assertInRange("fade-in after stop", r.settled, seconds(2.0), seconds(4.0))
        p.assertNoStep("fade-in after stop")

        // stop() mid-crossfade, play at once: weights snap to the selected type, fade from silence.
        val q = playing()
        q.engine.setType(2)
        q.render(seconds(0.5))
        q.engine.stop()
        assertTrue(q.engine.isStopped)
        q.engine.play()
        q.resetSteps()
        val qOrigin = q.frame
        var qFirst = Float.NaN
        q.render(seconds(4.0)) { i, total, g, k ->
            if (i == qOrigin) qFirst = total
            if (g[0][k] != 0f || g[1][k] != 0f) fail("frame $i: weights not snapped to type 2")
        }
        assertTrue("first frame after stop + play: $qFirst", qFirst <= LevelEngine.MAX_STEP + STEP_EPS)
        assertTrue(near(q.lastTotal, 1f))
        q.assertNoStep("fade-in after stop mid-crossfade")
    }

    // Mid-block commands: stop() after 1000 frames (not a multiple of 32) silences every later frame at once.
    @Test
    fun stopMidControlBlockSilencesAtOnce() {
        val p = playing()
        p.render(1000)
        p.engine.stop()
        assertTrue(p.engine.isStopped)
        assertEquals(LevelEngine.State.STOPPED, p.engine.state)
        p.resetSteps() // the hard cut is the one allowed step
        p.render(BLOCK, intArrayOf(1, 31, 1000, 7)) { i, _, g, k ->
            for (t in 0 until 3) if (g[t][k] != 0f) fail("type $t gain ${g[t][k]} at frame $i after mid-block stop()")
        }
        assertTrue(p.engine.isStopped)
        p.assertNoStep("after mid-block stop")
    }

    // Mid-block commands: pause() after 1000 frames, rendered in uneven chunks: no step, silence in about 1 s.
    @Test
    fun pauseMidControlBlockReachesSilenceInAboutOneSecondWithoutSteps() {
        val p = playing()
        p.render(1000)
        p.engine.pause()
        assertEquals(LevelEngine.State.PAUSING, p.engine.state)
        val origin = p.frame
        var first = Long.MAX_VALUE
        var lastOff = -1L
        p.render(seconds(1.25), intArrayOf(1, 31, 1000, 7, 333)) { i, total, _, _ ->
            if (total == 0f) {
                if (first == Long.MAX_VALUE) first = i - origin
            } else {
                lastOff = i
            }
        }
        val settled = (if (lastOff < 0) origin else lastOff + 1) - origin
        assertEquals("the total first becomes 0 and then stays 0", first, settled)
        assertInRange("mid-block pause", settled, seconds(0.9), seconds(1.1))
        assertTrue(p.engine.isStopped)
        assertEquals(LevelEngine.State.STOPPED, p.engine.state)
        p.assertNoStep("mid-block pause in uneven chunks")
    }

    // Play during the pause fade with the position above the (lowered) set volume: straight to PLAYING,
    // slewing down to the set volume with no step.
    @Test
    fun playDuringPauseAboveSetVolumeSlewsToSetVolume() {
        val p = playing()
        p.engine.pause()
        p.engine.setVolume(10)
        p.render(seconds(0.2))
        p.engine.play()
        assertEquals(LevelEngine.State.PLAYING, p.engine.state)
        val target = VolumeCurve.gainForPercent(10)
        val r = p.track(seconds(1.0)) { near(it, target) }
        assertTrue("settled at $target after ${r.settled} frames, later than 0.2 s", r.settled <= seconds(0.2))
        assertTrue(near(p.lastTotal, target))
        assertEquals(LevelEngine.State.PLAYING, p.engine.state)
        p.assertNoStep("play during pause above set volume")
    }

    // Pause from silence: play() then pause() with no render: the total stays exactly 0 and isStopped becomes
    // true at 1 s +- one control block.
    @Test
    fun pauseFromSilenceStaysSilentAndStopsAfterAboutOneSecond() {
        val p = fresh()
        p.engine.play()
        p.engine.pause()
        assertEquals(LevelEngine.State.PAUSING, p.engine.state)
        assertFalse(p.engine.isStopped)
        val silent: FrameFn = { i, total, _, _ -> if (total != 0f) fail("frame $i: total $total in a pause from silence") }
        p.render(seconds(1.0) - 2 * CB, onFrame = silent)
        assertFalse("isStopped before 1 s - one control block", p.engine.isStopped)
        var stoppedAt = -1L
        while (p.frame < seconds(1.25)) {
            p.render(CB, onFrame = silent)
            if (stoppedAt < 0 && p.engine.isStopped) stoppedAt = p.frame
        }
        assertInRange("isStopped after pause from silence", stoppedAt, seconds(1.0) - CB, seconds(1.0) + CB)
        assertTrue(p.engine.isStopped)
        assertEquals(LevelEngine.State.STOPPED, p.engine.state)
        p.assertNoStep("pause from silence")
    }

    // Duck while stopped: setDuck applies at once and is kept by play(); the fade-in settles at the ducked level.
    @Test
    fun duckSetWhileStoppedIsKeptByPlay() {
        val p = fresh()
        p.engine.setDuck(0.2f)
        assertEquals(0.2f, p.engine.duckFactor, 0.2f * 1e-5f + 1e-6f)
        p.engine.play()
        val r = p.track(seconds(4.0)) { near(it, 0.2f) }
        assertTrue("ducked fade-in settled after ${r.settled} frames", r.settled <= seconds(LevelEngine.SHORT_FADE_SECONDS) + CB)
        assertEquals(LevelEngine.State.PLAYING, p.engine.state)
        assertEquals(0.2f, p.engine.duckFactor, 0.2f * 1e-5f + 1e-6f)
        assertTrue("total ${p.lastTotal}", near(p.lastTotal, 0.2f))
        p.assertNoStep("fade-in with duck set while stopped")
    }

    // NaN duck: setDuck(Float.NaN) is ignored; the gains and duckFactor don't change and no NaN appears.
    @Test
    fun nanDuckIsIgnored() {
        val p = playing()
        assertTrue(p.engine.isSteady)
        p.engine.setDuck(Float.NaN)
        assertEquals(1f, p.engine.duckFactor, 0f)
        // Probe.render also fails on any gain outside [0, 1], which includes NaN.
        p.render(seconds(1.0)) { i, total, g, k ->
            if (g[0][k] != 1f || g[1][k] != 0f || g[2][k] != 0f || total.isNaN()) {
                fail("frame $i: ${g[0][k]}, ${g[1][k]}, ${g[2][k]} after setDuck(NaN)")
            }
        }
        assertFalse(p.engine.duckFactor.isNaN())
        assertEquals(1f, p.engine.duckFactor, 0f)
        p.assertNoStep("NaN duck")
    }

    // Chunking guarantee: the same span in 12,000-frame blocks and in uneven blocks gives the same gains. The
    // segment length is not a multiple of 32, so the commands land mid control block; there is still no step.
    @Test
    fun unevenBlocksGiveSameGainsAsEvenBlocks() {
        val a = fresh()
        val b = fresh()
        val segment = 60_007
        val uneven = intArrayOf(1, 31, 1000, 7)
        val commands: List<(LevelEngine) -> Unit> = listOf(
            { it.play() },          // fade-in 0..3 s
            { it.setType(2) },      // crossfade during the fade
            { it.setVolume(50) },   // slew during the fade
            { it.setDuck(0.5f) },   // duck ramp after the fade
            { it.setType(1) },      // crossfade during the duck
            { it.setVolume(90) },   // slew
            { it.pause() },         // pause fade to silence
        )
        val ref = Array(3) { FloatArray(segment) }
        for ((s, command) in commands.withIndex()) {
            command(a.engine)
            command(b.engine)
            var ka = 0
            a.render(segment) { _, _, g, k -> for (t in 0 until 3) ref[t][ka] = g[t][k]; ka++ }
            var kb = 0
            b.render(segment, uneven) { i, _, g, k ->
                for (t in 0 until 3) {
                    if (g[t][k] != ref[t][kb]) {
                        fail("segment $s, frame $i, type $t: uneven ${g[t][k]} vs even ${ref[t][kb]}")
                    }
                }
                kb++
            }
            assertEquals(a.engine.state, b.engine.state)
        }
        assertTrue(a.engine.isStopped)
        assertTrue(b.engine.isStopped)
        a.assertNoStep("even blocks with mid-block commands")
        b.assertNoStep("uneven blocks with mid-block commands")
    }

    // Steady guarantee: at 100 % in PLAYING with nothing moving, frames are exactly 1.0 / 0.
    @Test
    fun steadyPlayingIsExactlyUnityForSelectedType() {
        val p = fresh()
        assertTrue(p.engine.isSteady)
        p.engine.play()
        assertFalse(p.engine.isSteady)
        p.render(seconds(4.0))
        assertEquals(LevelEngine.State.PLAYING, p.engine.state)
        assertTrue(p.engine.isSteady)
        p.render(seconds(1.0)) { i, _, g, k ->
            if (g[0][k] != 1.0f || g[1][k] != 0f || g[2][k] != 0f) {
                fail("frame $i: ${g[0][k]}, ${g[1][k]}, ${g[2][k]} while steady")
            }
        }
        assertTrue(p.engine.isActive(0))
        assertFalse(p.engine.isActive(1))
        assertFalse(p.engine.isActive(2))
        assertTrue(p.engine.isSteady)
    }

    // No-ops: play while playing / fading in, pause while stopped / pausing, isActive for silent types, render(0).
    @Test
    fun redundantCommandsAndZeroFrameRendersChangeNothing() {
        // Pause while stopped.
        val s = fresh()
        s.engine.pause()
        assertEquals(LevelEngine.State.STOPPED, s.engine.state)
        assertTrue(s.engine.isStopped)
        s.render(BLOCK) { i, total, _, _ -> if (total != 0f) fail("frame $i: total $total while stopped") }
        for (t in 0 until 3) assertFalse(s.engine.isActive(t))

        // Play while playing.
        val p = playing()
        p.engine.play()
        assertEquals(LevelEngine.State.PLAYING, p.engine.state)
        assertTrue(p.engine.isSteady)
        p.render(BLOCK) { i, _, g, k -> if (g[0][k] != 1f) fail("frame $i: ${g[0][k]} after play while playing") }
        assertFalse(p.engine.isActive(1))
        assertFalse(p.engine.isActive(2))

        // Play while fading in doesn't restart the fade.
        val f = fresh()
        f.engine.play()
        f.render(seconds(1.0))
        f.engine.play()
        assertEquals(LevelEngine.State.FADING_IN, f.engine.state)
        val r = f.fadeIn(1f, seconds(LevelEngine.SHORT_FADE_SECONDS), seconds(3.0), origin = 0L)
        assertInRange("fade-in with a second play", r.settled, seconds(3.0) - CB, seconds(3.0) + CB)

        // Pause while pausing doesn't restart the pause.
        val q = playing()
        q.engine.pause()
        val origin = q.frame
        q.render(seconds(0.5))
        q.engine.pause()
        assertEquals(LevelEngine.State.PAUSING, q.engine.state)
        val z = q.track(seconds(0.75), origin) { it == 0f }
        assertInRange("pause with a second pause", z.settled, seconds(1.0) - CB, seconds(1.0) + CB)
        assertTrue(q.engine.isStopped)

        // Rendering 0 frames changes nothing.
        val a = fresh()
        val b = fresh()
        a.engine.play()
        b.engine.play()
        renderCompare(a, b, seconds(1.0), "before render(0)")
        val stateBefore = a.engine.state
        a.engine.render(0, a.gains)
        a.engine.render(0, Array(3) { FloatArray(0) })
        assertEquals(stateBefore, a.engine.state)
        renderCompare(a, b, seconds(3.0), "after render(0)")
        assertEquals(b.engine.state, a.engine.state)
    }

    // Interface: bad arguments throw IllegalArgumentException.
    @Test
    fun badArgumentsThrow() {
        val iae = IllegalArgumentException::class.java
        assertThrows(iae) { LevelEngine(0) }
        assertThrows(iae) { LevelEngine(-48_000) }
        assertThrows(iae) { LevelEngine(SR, typeCount = 0) }
        assertThrows(iae) { LevelEngine(SR, typeCount = -1) }
        assertThrows(iae) { LevelEngine(SR, typeCount = 3, initialType = 3) }
        assertThrows(iae) { LevelEngine(SR, typeCount = 3, initialType = -1) }
        assertThrows(iae) { LevelEngine(SR, typeCount = 1, initialType = 1) }

        val e = LevelEngine(SR)
        assertThrows(iae) { e.setType(3) }
        assertThrows(iae) { e.setType(-1) }
        assertThrows(iae) { e.render(-1, Array(3) { FloatArray(10) }) }
        assertThrows(iae) { e.render(10, Array(2) { FloatArray(10) }) }
        assertThrows(iae) { e.render(10, arrayOf(FloatArray(10), FloatArray(9), FloatArray(10))) }
        // Still usable afterwards.
        assertEquals(0, e.selectedType)
        assertEquals(LevelEngine.State.STOPPED, e.state)
        e.render(10, Array(3) { FloatArray(10) })
        assertTrue(e.isStopped)
    }

    // Interface: constructor defaults, clamping of volume and duck, and a one-type engine.
    @Test
    fun defaultsAndClamping() {
        val e = LevelEngine(SR)
        assertEquals(LevelEngine.State.STOPPED, e.state)
        assertTrue(e.isStopped)
        assertTrue(e.isSteady)
        assertEquals(0, e.selectedType)
        assertEquals(100, e.volumePercent)
        assertFalse(e.longFade)
        assertEquals(1f, e.duckFactor, 0f)

        val g = LevelEngine(SR, 3, 2, 0, true)
        assertEquals(2, g.selectedType)
        assertEquals(1, g.volumePercent)
        assertTrue(g.longFade)
        assertEquals(100, LevelEngine(SR, initialVolumePercent = 150).volumePercent)

        e.setVolume(0)
        assertEquals(1, e.volumePercent)
        e.setVolume(1000)
        assertEquals(100, e.volumePercent)
        e.setLongFade(true)
        assertTrue(e.longFade)

        // While STOPPED, setDuck applies at once; the target is clamped to [0.001, 1].
        e.setDuck(0f)
        assertEquals(0.001f, e.duckFactor, 1e-8f)
        e.setDuck(5f)
        assertEquals(1f, e.duckFactor, 1e-7f)

        // A one-type engine fades in like any other.
        val one = Probe(LevelEngine(SR, typeCount = 1), typeCount = 1)
        one.engine.play()
        val r = one.fadeIn(1f, seconds(LevelEngine.SHORT_FADE_SECONDS), seconds(4.0))
        assertInRange("one-type fade-in", r.settled, seconds(2.0), seconds(4.0))
        assertTrue(one.engine.isActive(0))
    }
}
