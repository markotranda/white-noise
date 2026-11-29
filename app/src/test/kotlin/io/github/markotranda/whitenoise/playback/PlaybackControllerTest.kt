package io.github.markotranda.whitenoise.playback

import io.github.markotranda.whitenoise.audio.NoiseType
import io.github.markotranda.whitenoise.audio.VolumeCurve
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * The playback state machine, on fake ports. The controller builds a real [RenderLoop] on a fake
 * sink; the fake runner steps it on demand (one 40 ms block per step at 48 kHz, screen on).
 */
class PlaybackControllerTest {
    private val focus = FakeFocusPort()
    private val wake = FakeWakeLock()
    private val foreground = FakeForeground()
    private val sinks = FakeSinkFactory()
    private val runner = FakeLoopRunner()
    private val states = mutableListOf<PlayerState>()
    private var activeCalls = 0

    private val whiteRms = Signal.generatorRms(NoiseType.WHITE)

    private fun controller(
        type: NoiseType = NoiseType.WHITE,
        volume: Int = 50,
        longFade: Boolean = false,
    ): PlaybackController =
        PlaybackController(type, volume, longFade, focus, wake, foreground, sinks, runner).also {
            it.addListener { s -> states += s }
            it.addActiveListener { activeCalls++ }
        }

    private val sink: FakeSink get() = sinks.created.last()
    private fun lastBlock(): FloatArray = sink.writes.last()
    private fun lastRms(): Double = Signal.rms(lastBlock())
    private fun fullRms(volume: Int): Double = whiteRms * VolumeCurve.gainForPercent(volume)

    /** Steps the current loop [n] blocks (it must not end). */
    private fun blocks(n: Int) {
        repeat(n) { assertEquals(RenderLoop.Step.CONTINUE, runner.step()) }
    }

    /** Plays and steps through the whole 3 s fade-in. */
    private fun playToFull(c: PlaybackController) {
        c.play()
        blocks(85)
    }

    private fun assertWithin(msg: String, want: Double, got: Double, rel: Double) {
        assertTrue("$msg: want $want ±${rel * 100}%, got $got", abs(got - want) <= rel * want)
    }

    // --- play ---

    @Test
    fun `play requests focus, opens a sink, fades in from 0, holds the wake lock and starts the foreground service`() {
        val c = controller()
        c.play()
        assertEquals(1, focus.requests.size)
        assertTrue(focus.isHeld)
        assertEquals(1, sinks.created.size)
        assertEquals(1, runner.entries.size)
        assertTrue(wake.isHeld)
        assertEquals(1, foreground.starts)
        assertTrue(c.state.isPlaying)
        assertTrue(c.isActive)
        assertEquals(listOf(PlayerState(true, NoiseType.WHITE, 50, false)), states)

        blocks(80)
        val rms = sink.writes.map(Signal::rms)
        val full = fullRms(50)
        assertTrue("first block audible", rms[0] > 0.0)
        assertTrue("first block quiet: ${rms[0]} vs full $full", rms[0] < 0.1 * full)
        assertTrue(rms[0] < rms[10])
        assertTrue(rms[10] < rms[40])
        assertTrue(rms[40] < rms[70])
        assertWithin("full level after 3.2 s", full, rms[79], 0.1)
    }

    @Test
    fun `play while playing does nothing`() {
        val c = controller()
        c.play()
        c.play()
        assertEquals(1, focus.requests.size)
        assertEquals(1, sinks.created.size)
        assertEquals(1, states.size)
    }

    // --- pause ---

    @Test
    fun `pause is immediate, keeps the loop draining, and releases everything once it finishes`() {
        val c = controller()
        playToFull(c)
        c.pause()
        assertFalse(c.state.isPlaying)
        assertFalse(states.last().isPlaying)
        assertEquals(2, states.size)
        assertFalse(focus.isHeld)
        assertEquals(1, focus.abandons)
        assertTrue(runner.open.isNotEmpty())
        assertTrue(wake.isHeld)
        assertTrue(c.isActive)
        assertEquals(0, activeCalls)

        val beforePause = Signal.rms(sink.writes.last())
        blocks(5)
        assertTrue("fading out", lastRms() < beforePause)
        assertTrue("still audible 0.2 s into the fade", lastRms() > 0.0)

        assertEquals(RenderLoop.Step.FINISHED, runner.stepUntilEnd())
        assertTrue(runner.isStopped(runner.current.loop))
        assertTrue(sink.released)
        assertFalse(wake.isHeld)
        assertFalse(c.isActive)
        assertEquals(1, activeCalls)
        assertEquals("no listener call for the drain ending", 2, states.size)
        assertEquals(1, foreground.starts)
    }

    @Test
    fun `pause while paused does nothing`() {
        val c = controller()
        c.pause()
        assertTrue(states.isEmpty())
        assertEquals(0, focus.abandons)
    }

    @Test
    fun `play during the pause fade keeps the sink, re-requests focus and fades in from the current level`() {
        val c = controller()
        playToFull(c)
        val full = lastRms()
        c.pause()
        blocks(5)
        c.play()
        assertTrue(c.state.isPlaying)
        assertEquals(2, focus.requests.size)
        assertTrue(focus.isHeld)
        assertEquals(1, sinks.created.size)
        assertEquals(1, runner.entries.size)
        blocks(1)
        val first = lastRms()
        assertTrue("non-silent", first > 0.0)
        assertTrue("quieter than full: $first vs $full", first < 0.95 * full)
        assertTrue("not from silence: $first vs $full", first > 0.2 * full)
        blocks(85)
        assertWithin("back to full", full, lastRms(), 0.1)
    }

    @Test
    fun `play during the silent tail keeps the same loop`() {
        val c = controller()
        playToFull(c)
        c.pause()
        var guard = 0
        while (!Signal.isSilent(lastBlock())) {
            blocks(1)
            assertTrue(++guard < 100)
        }
        blocks(3) // silent, but far from a capacity's worth
        c.play()
        assertEquals(1, runner.entries.size)
        assertEquals(1, sinks.created.size)
        assertTrue(runner.open.isNotEmpty())
        blocks(10)
        assertFalse(Signal.isSilent(lastBlock()))
        assertTrue(c.state.isPlaying)
        assertTrue(wake.isHeld)
    }

    @Test
    fun `play after FINISHED but before onEnd stops the old loop, opens a new sink and ignores the late onEnd`() {
        val c = controller()
        playToFull(c)
        c.pause()
        runner.holdEnds = true
        val old = runner.current
        assertEquals(RenderLoop.Step.FINISHED, runner.stepUntilEnd(old))
        assertTrue("onEnd not delivered yet", c.isActive)

        c.play()
        assertTrue(c.state.isPlaying)
        assertTrue(old.stopped)
        assertTrue(sinks.created[0].released)
        assertEquals(2, sinks.created.size)
        assertEquals(2, runner.entries.size)
        val fresh = runner.current
        assertNotSame(old, fresh)

        runner.deliver(old)
        assertTrue(c.state.isPlaying)
        assertFalse(fresh.stopped)
        assertTrue(wake.isHeld)
        assertTrue(focus.isHeld)
        assertTrue(c.isActive)
        assertEquals(0, activeCalls)
        runner.holdEnds = false
        blocks(5)
        assertFalse(Signal.isSilent(lastBlock()))
    }

    @Test
    fun `focus refused during the pause fade stays paused and the drain continues`() {
        val c = controller()
        playToFull(c)
        c.pause()
        blocks(3)
        val callsBefore = states.size
        focus.grant = false
        c.play()
        assertFalse(c.state.isPlaying)
        assertEquals("listener called for a play that didn't start", callsBefore + 1, states.size)
        assertFalse(states.last().isPlaying)
        assertFalse(focus.isHeld)
        assertEquals(1, runner.entries.size)
        assertTrue(runner.open.isNotEmpty())
        assertTrue(wake.isHeld)
        val before = lastRms()
        blocks(5)
        assertTrue("the fade continues", lastRms() < before)
        assertEquals(RenderLoop.Step.FINISHED, runner.stepUntilEnd())
        assertFalse(wake.isHeld)
        assertFalse(c.isActive)
    }

    // --- rapid toggles (F-0003.4) ---

    private fun checkInvariants(c: PlaybackController, where: String) {
        assertEquals("$where: focus held iff playing", c.state.isPlaying, focus.isHeld)
        assertEquals("$where: wake lock held iff active", c.isActive, wake.isHeld)
        assertTrue("$where: playing implies active", !c.state.isPlaying || c.isActive)
        assertTrue("$where: at most one loop open", runner.open.size <= 1)
        assertEquals("$where: listener saw the last state", c.state, states.lastOrNull() ?: c.state)
    }

    /** After the toggles: the engine must agree with isPlaying. */
    private fun checkEngineAgrees(c: PlaybackController) {
        runner.holdEnds = false
        if (c.state.isPlaying) {
            assertEquals(1, runner.open.size)
            repeat(100) { assertEquals("a playing loop ended", RenderLoop.Step.CONTINUE, runner.step(runner.open.single())) }
            assertWithin("playing at full", fullRms(50), lastRms(), 0.1)
        } else {
            for (e in runner.open.toList()) {
                if (e.ended != null && !e.delivered) runner.deliver(e) else if (e.ended == null) runner.stepUntilEnd(e)
            }
            assertTrue(runner.open.isEmpty())
            assertFalse(c.isActive)
            assertFalse(wake.isHeld)
            assertFalse(focus.isHeld)
        }
        checkInvariants(c, "end")
    }

    private fun stepOpen(n: Int) {
        val e = runner.open.lastOrNull() ?: return
        if (e.ended != null) return
        runner.step(e, n)
    }

    @Test
    fun `10 rapid toggles without steps end consistent`() {
        val c = controller()
        repeat(10) { i ->
            c.toggle()
            checkInvariants(c, "toggle $i")
            assertEquals(i % 2 == 0, c.state.isPlaying)
        }
        assertFalse(c.state.isPlaying)
        assertEquals(1, sinks.created.size)
        checkEngineAgrees(c)
    }

    @Test
    fun `11 rapid toggles without steps end playing, consistent`() {
        val c = controller()
        repeat(11) { i ->
            c.toggle()
            checkInvariants(c, "toggle $i")
        }
        assertTrue(c.state.isPlaying)
        checkEngineAgrees(c)
    }

    @Test
    fun `10 rapid toggles with steps between end consistent`() {
        val c = controller()
        repeat(10) { i ->
            c.toggle()
            checkInvariants(c, "toggle $i")
            stepOpen(3)
            checkInvariants(c, "after steps $i")
        }
        assertFalse(c.state.isPlaying)
        checkEngineAgrees(c)
    }

    @Test
    fun `10 rapid toggles with finishes interleaved end consistent`() {
        sinks.capacityFrames = 9_600 // short silent tails, so pauses finish quickly
        val c = controller()
        repeat(10) { i ->
            c.toggle()
            checkInvariants(c, "toggle $i")
            when (i % 3) {
                0 -> stepOpen(2)
                1 -> {
                    // Let a pause drain fully; hold back onEnd every other time.
                    runner.holdEnds = i % 2 == 1
                    val e = runner.open.lastOrNull()
                    if (e != null && e.ended == null && !c.state.isPlaying) runner.stepUntilEnd(e)
                    else stepOpen(40)
                }
                else -> {
                    runner.holdEnds = false
                    runner.open.filter { it.ended != null && !it.delivered }.forEach { runner.deliver(it) }
                }
            }
            checkInvariants(c, "after $i")
        }
        assertFalse(c.state.isPlaying)
        checkEngineAgrees(c)
    }

    // --- refusals and failures ---

    @Test
    fun `focus refused from paused - no sink, no foreground, no wake lock, paused, listener called`() {
        focus.grant = false
        val c = controller()
        c.play()
        assertFalse(c.state.isPlaying)
        assertEquals(1, focus.requests.size)
        assertEquals(0, sinks.createCalls)
        assertEquals(0, foreground.starts)
        assertEquals(0, wake.acquires)
        assertTrue(runner.entries.isEmpty())
        assertFalse(c.isActive)
        assertEquals(listOf(PlayerState(false, NoiseType.WHITE, 50, false)), states)
    }

    @Test
    fun `a sink that can't be created - focus abandoned, no foreground, no wake lock, paused`() {
        sinks.returnNull = true
        val c = controller()
        c.play()
        assertFalse(c.state.isPlaying)
        assertFalse(focus.isHeld)
        assertEquals(0, foreground.starts)
        assertFalse(wake.isHeld)
        assertTrue(runner.entries.isEmpty())
        assertFalse(c.isActive)
        assertEquals(1, states.size)
        assertFalse(states.single().isPlaying)
    }

    @Test
    fun `a sink that can't be created after a finished drain releases the wake lock and goes inactive`() {
        // Added after the build review: the finished-but-undelivered loop held the wake lock.
        val c = controller()
        playToFull(c)
        c.pause()
        runner.holdEnds = true
        val old = runner.current
        assertEquals(RenderLoop.Step.FINISHED, runner.stepUntilEnd(old))
        assertTrue(wake.isHeld)
        sinks.returnNull = true

        c.play()
        assertFalse(c.state.isPlaying)
        assertFalse(wake.isHeld)
        assertFalse(focus.isHeld)
        assertFalse(c.isActive)
        assertTrue(old.stopped)
        assertEquals(1, activeCalls)

        runner.deliver(old)
        assertFalse(c.state.isPlaying)
        assertFalse(wake.isHeld)
        assertEquals(1, activeCalls)
    }

    @Test
    fun `loop FAILED while playing - paused, engine stopped, everything released`() {
        val c = controller()
        playToFull(c)
        val loop = runner.current
        sink.failNextWrite(-3)
        assertEquals(RenderLoop.Step.FAILED, runner.step())
        assertFalse(c.state.isPlaying)
        assertFalse(states.last().isPlaying)
        assertTrue(loop.stopped)
        assertTrue(sinks.created[0].released)
        assertFalse(focus.isHeld)
        assertFalse(wake.isHeld)
        assertFalse(c.isActive)
        assertEquals(1, activeCalls)

        // The engine was stopped: the next play fades in from silence on a new sink.
        c.play()
        assertEquals(2, sinks.created.size)
        blocks(1)
        assertTrue(lastRms() < 0.1 * fullRms(50))
    }

    @Test
    fun `loop FAILED during a drain - released, no listener call`() {
        val c = controller()
        playToFull(c)
        c.pause()
        blocks(2)
        val calls = states.size
        sink.failNextWrite(-3)
        assertEquals(RenderLoop.Step.FAILED, runner.step())
        assertEquals(calls, states.size)
        assertTrue(runner.current.stopped)
        assertTrue(sink.released)
        assertFalse(wake.isHeld)
        assertFalse(c.isActive)
        assertEquals(1, activeCalls)
    }

    @Test
    fun `a stale FAILED from an old loop is ignored`() {
        val c = controller()
        playToFull(c)
        c.pause()
        runner.holdEnds = true
        val old = runner.current
        runner.stepUntilEnd(old)
        c.play()
        val fresh = runner.current
        assertNotSame(old, fresh)
        val calls = states.size
        runner.deliver(old, RenderLoop.Step.FAILED)
        assertTrue(c.state.isPlaying)
        assertFalse(fresh.stopped)
        assertTrue(focus.isHeld)
        assertTrue(wake.isHeld)
        assertEquals(calls, states.size)
    }

    @Test
    fun `FINISHED delivered while playing is a hard stop`() {
        val c = controller()
        playToFull(c)
        val e = runner.current
        runner.deliver(e, RenderLoop.Step.FINISHED)
        assertFalse(c.state.isPlaying)
        assertFalse(states.last().isPlaying)
        assertTrue(e.stopped)
        assertTrue(sink.released)
        assertFalse(focus.isHeld)
        assertFalse(wake.isHeld)
        assertFalse(c.isActive)
    }

    @Test
    fun `foreground start refused is a hard stop`() {
        foreground.succeed = false
        val c = controller()
        c.play()
        assertEquals(1, foreground.starts)
        assertFalse(c.state.isPlaying)
        assertFalse(states.last().isPlaying)
        assertFalse(focus.isHeld)
        assertFalse(wake.isHeld)
        assertTrue(runner.open.isEmpty())
        assertTrue(sinks.created.all { it.released })
        assertFalse(c.isActive)
    }

    @Test
    fun `stopNow is a hard stop and the next play fades in from silence`() {
        val c = controller()
        playToFull(c)
        val e = runner.current
        c.stopNow()
        assertFalse(c.state.isPlaying)
        assertTrue(e.stopped)
        assertFalse(focus.isHeld)
        assertFalse(wake.isHeld)
        assertFalse(c.isActive)
        assertEquals(1, activeCalls)
        c.play()
        assertEquals(2, sinks.created.size)
        blocks(1)
        assertTrue(lastRms() < 0.1 * fullRms(50))
    }

    // --- focus loss ---

    @Test
    fun `focus loss pauses`() {
        val c = controller()
        playToFull(c)
        focus.requests.last().fireLoss()
        assertFalse(c.state.isPlaying)
        assertFalse(states.last().isPlaying)
        assertFalse(focus.isHeld)
        assertTrue("drains with a fade", runner.open.isNotEmpty())
    }

    @Test
    fun `a loss from an earlier request is ignored`() {
        val c = controller()
        playToFull(c)
        val first = focus.requests[0]
        c.pause()
        c.play()
        assertEquals(2, focus.requests.size)
        first.fireLoss()
        assertTrue(c.state.isPlaying)
        focus.requests[1].fireLoss()
        assertFalse(c.state.isPlaying)
    }

    @Test
    fun `transient loss does nothing in this item`() {
        val c = controller()
        c.play()
        focus.requests.last().fireTransientLoss()
        assertTrue(c.state.isPlaying)
    }

    // --- wake lock (NF-0001.2) ---

    @Test
    fun `the wake lock is never held while fully paused, and held from play until the loop is released`() {
        val c = controller()
        assertFalse(wake.isHeld)
        c.play()
        assertTrue(wake.isHeld)
        blocks(10)
        assertTrue(wake.isHeld)
        c.pause()
        assertTrue(wake.isHeld)
        blocks(10)
        assertTrue(wake.isHeld)
        runner.stepUntilEnd()
        assertFalse(wake.isHeld)
        focus.grant = false
        c.play()
        assertFalse(wake.isHeld)
        assertEquals(1, wake.acquires)
    }

    // --- settings ---

    @Test
    fun `setType while paused updates state and the next play renders the new type`() {
        val c = controller(NoiseType.WHITE)
        c.setType(NoiseType.BROWN)
        assertEquals(NoiseType.BROWN, c.state.type)
        assertEquals(listOf(PlayerState(false, NoiseType.BROWN, 50, false)), states)
        c.play()
        blocks(5)
        assertTrue("brown: ${Signal.lag1Left(lastBlock())}", Signal.lag1Left(lastBlock()) > 0.9)
    }

    @Test
    fun `setType while playing crossfades over about a second`() {
        val c = controller(NoiseType.WHITE)
        playToFull(c)
        assertTrue(Signal.lag1Left(lastBlock()) < 0.2)
        c.setType(NoiseType.BROWN)
        assertEquals(NoiseType.BROWN, c.state.type)
        assertTrue(c.state.isPlaying)
        assertEquals(NoiseType.BROWN, states.last().type)
        blocks(1)
        assertTrue("not a jump: ${Signal.lag1Left(lastBlock())}", Signal.lag1Left(lastBlock()) < 0.7)
        blocks(30)
        assertTrue("brown after 1.2 s", Signal.lag1Left(lastBlock()) > 0.9)
    }

    @Test
    fun `setType to the same type makes no listener call`() {
        val c = controller(NoiseType.PINK)
        c.setType(NoiseType.PINK)
        assertTrue(states.isEmpty())
    }

    @Test
    fun `setVolume is clamped to 1 to 100 and unchanged values make no listener call`() {
        val c = controller(volume = 50)
        c.setVolume(0)
        assertEquals(1, c.state.volumePercent)
        c.setVolume(250)
        assertEquals(100, c.state.volumePercent)
        assertEquals(2, states.size)
        c.setVolume(100)
        c.setVolume(150)
        assertEquals(2, states.size)
        c.setVolume(-5)
        assertEquals(1, c.state.volumePercent)
        assertEquals(PlayerState(false, NoiseType.WHITE, 1, false), states.last())
    }

    @Test
    fun `setVolume while playing changes the level`() {
        val c = controller(volume = 100)
        playToFull(c)
        val loud = lastRms()
        assertWithin("full at 100", fullRms(100), loud, 0.1)
        c.setVolume(10)
        blocks(10)
        val ratio = lastRms() / loud
        val want = (VolumeCurve.gainForPercent(10) / VolumeCurve.gainForPercent(100)).toDouble()
        assertWithin("level ratio", want, ratio, 0.15)
    }

    @Test
    fun `setVolume while paused applies to the next play`() {
        val c = controller(volume = 100)
        c.setVolume(20)
        playToFull(c)
        assertWithin("full at 20", fullRms(20), lastRms(), 0.1)
    }

    @Test
    fun `setLongFadeIn gives a 60 s fade on the next play`() {
        val c = controller()
        c.setLongFadeIn(true)
        assertTrue(c.state.longFadeIn)
        assertEquals(listOf(PlayerState(false, NoiseType.WHITE, 50, true)), states)
        c.setLongFadeIn(true)
        assertEquals(1, states.size)
        playToFull(c) // 3.4 s: a short fade would be done
        assertTrue("still fading: ${lastRms()} vs ${fullRms(50)}", lastRms() < 0.5 * fullRms(50))
        assertTrue(lastRms() > 0.0)
    }

    @Test
    fun `setLongFadeIn during a fade-in applies only from the next play`() {
        val c = controller()
        c.play()
        c.setLongFadeIn(true)
        blocks(85)
        assertWithin("the short fade finished", fullRms(50), lastRms(), 0.1)
    }

    // --- listeners ---

    @Test
    fun `addListener does not call the listener, removeListener stops calls`() {
        val c = controller()
        val mine = mutableListOf<PlayerState>()
        val l = PlayerStateListener { mine += it }
        c.addListener(l)
        assertTrue(mine.isEmpty())
        c.setVolume(30)
        assertEquals(1, mine.size)
        c.removeListener(l)
        c.setVolume(40)
        assertEquals(1, mine.size)
        assertEquals(2, states.size)
    }

    @Test
    fun `listeners see the new state when called`() {
        val c = controller()
        var seen: PlayerState? = null
        c.addListener { seen = c.state }
        c.play()
        assertEquals(c.state, seen)
        assertTrue(seen!!.isPlaying)
    }

    @Test
    fun `removeActiveListener stops active calls`() {
        val c = controller()
        var mine = 0
        val l = { mine++; Unit }
        c.addActiveListener(l)
        c.removeActiveListener(l)
        c.play()
        c.stopNow()
        assertEquals(0, mine)
        assertEquals(1, activeCalls)
    }

    @Test
    fun `initial state comes from the constructor and nothing is touched`() {
        val c = controller(NoiseType.BROWN, 77, true)
        assertEquals(PlayerState(false, NoiseType.BROWN, 77, true), c.state)
        assertFalse(c.isActive)
        assertTrue(focus.requests.isEmpty())
        assertEquals(0, sinks.createCalls)
        assertFalse(wake.isHeld)
    }
}
