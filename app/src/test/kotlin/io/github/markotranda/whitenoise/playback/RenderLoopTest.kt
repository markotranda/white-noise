package io.github.markotranda.whitenoise.playback

import io.github.markotranda.whitenoise.audio.LevelEngine
import io.github.markotranda.whitenoise.audio.NoiseGenerator
import io.github.markotranda.whitenoise.audio.NoiseType
import io.github.markotranda.whitenoise.audio.VolumeCurve
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.lang.management.ManagementFactory
import kotlin.math.abs

class RenderLoopTest {
    private val rate = 48_000
    private val capacity = 48_000
    private val interactiveChunk = (RenderLoop.INTERACTIVE_CHUNK_SECONDS * rate).toInt() // 1920
    private val deepChunk = (RenderLoop.DEEP_CHUNK_SECONDS * rate).toInt() // 12000
    private val interactiveBuffer = (RenderLoop.INTERACTIVE_BUFFER_SECONDS * rate).toInt() // 9600

    private val factory = FakeSinkFactory(rate, capacity)

    private fun engine(type: NoiseType = NoiseType.WHITE, volume: Int = 50) =
        LevelEngine(rate, NoiseType.entries.size, type.ordinal, volume)

    /** An engine that played long enough to be steady at its volume. */
    private fun steadyEngine(type: NoiseType = NoiseType.WHITE, volume: Int = 50): LevelEngine {
        val e = engine(type, volume)
        e.play()
        val g = Array(NoiseType.entries.size) { FloatArray(rate) }
        repeat(4) { e.render(rate, g) }
        assertEquals(LevelEngine.State.PLAYING, e.state)
        assertTrue(e.isSteady)
        return e
    }

    private fun loop(e: LevelEngine): RenderLoop = RenderLoop(e, factory, factory.create()!!)

    private val firstSink: FakeSink get() = factory.created.first()

    /** Steps until FINISHED; fails on FAILED or after [max] steps. */
    private fun stepUntilFinished(l: RenderLoop, max: Int = 1_000): Int {
        repeat(max) { i ->
            when (l.step()) {
                RenderLoop.Step.FINISHED -> return i
                RenderLoop.Step.FAILED -> throw AssertionError("FAILED at step $i")
                RenderLoop.Step.CONTINUE -> {}
            }
        }
        throw AssertionError("not FINISHED within $max steps")
    }

    /** Frames in the all-zero blocks at the end of [writes], from index [from]. */
    private fun trailingSilentFrames(writes: List<FloatArray>, from: Int = 0): Long {
        var frames = 0L
        for (i in writes.indices.reversed()) {
            if (i < from) break
            if (!Signal.isSilent(writes[i])) break
            frames += writes[i].size / 2
        }
        return frames
    }

    // --- write / play ordering ---

    @Test
    fun `the first write comes before play, and play is called once per sink`() {
        val l = loop(engine().also { it.play() })
        repeat(20) { assertEquals(RenderLoop.Step.CONTINUE, l.step()) }
        val ev = firstSink.events
        val firstWrite = ev.indexOf("write")
        val firstPlay = ev.indexOf("play")
        assertTrue("no write: $ev", firstWrite >= 0)
        assertTrue("play before the first write: $ev", firstPlay > firstWrite)
        assertEquals(1, firstSink.playCalls)
        assertEquals(20, firstSink.writeCount)
    }

    @Test
    fun `lastChunkFrames is the size of the last block written`() {
        val l = loop(engine().also { it.play() })
        l.step()
        assertEquals(firstSink.writeFrames.last(), l.lastChunkFrames)
        assertEquals(interactiveChunk, l.lastChunkFrames)
    }

    // --- chunk and buffer sizes ---

    @Test
    fun `interactive by default - 40 ms chunks and a 200 ms buffer`() {
        val l = loop(steadyEngine())
        repeat(5) { l.step() }
        assertTrue(firstSink.writeFrames.all { it == interactiveChunk })
        assertEquals(listOf(interactiveBuffer), firstSink.bufferCalls)
    }

    @Test
    fun `not interactive and steady - 250 ms chunks and the buffer at capacity`() {
        val l = loop(steadyEngine())
        l.interactive = false
        repeat(5) { l.step() }
        assertTrue(firstSink.writeFrames.toString(), firstSink.writeFrames.all { it == deepChunk })
        assertEquals(deepChunk, l.lastChunkFrames)
        assertEquals(listOf(capacity), firstSink.bufferCalls)
    }

    @Test
    fun `not interactive during a fade stays on interactive chunks, and setBufferFrames is called only on change`() {
        val e = engine().also { it.play() }
        val l = loop(e)
        l.interactive = false
        // Fading in: interactive sizes although the screen is off.
        repeat(10) { l.step() }
        assertTrue(firstSink.writeFrames.all { it == interactiveChunk })
        assertEquals(listOf(interactiveBuffer), firstSink.bufferCalls)
        // Run the 3 s fade out; then the loop goes deep.
        var guard = 0
        while (l.lastChunkFrames != deepChunk) {
            l.step()
            assertTrue("never went deep", ++guard < 200)
        }
        assertTrue(e.isSteady)
        repeat(3) { l.step() }
        assertEquals(deepChunk, l.lastChunkFrames)
        assertEquals(listOf(interactiveBuffer, capacity), firstSink.bufferCalls)
        // Screen on again: back to interactive.
        l.interactive = true
        repeat(3) { l.step() }
        assertEquals(interactiveChunk, l.lastChunkFrames)
        assertEquals(listOf(interactiveBuffer, capacity, interactiveBuffer), firstSink.bufferCalls)
        // A pause fade with the screen off: interactive again.
        l.interactive = false
        l.step()
        assertEquals(deepChunk, l.lastChunkFrames)
        e.pause()
        l.step()
        assertEquals(interactiveChunk, l.lastChunkFrames)
        assertEquals(
            listOf(interactiveBuffer, capacity, interactiveBuffer, capacity, interactiveBuffer),
            firstSink.bufferCalls,
        )
    }

    // --- draining and FINISHED ---

    @Test
    fun `after a pause, FINISHED only after at least capacity frames of silence, all zero`() {
        val e = steadyEngine()
        val l = loop(e)
        repeat(5) { l.step() }
        e.pause()
        val from = firstSink.writes.size
        stepUntilFinished(l)
        val writes = firstSink.writes
        assertTrue("the pause fade must be audible", !Signal.isSilent(writes[from]))
        val silent = trailingSilentFrames(writes, from)
        assertTrue("FINISHED after only $silent silent frames", silent >= capacity)
        assertTrue("too much silence: $silent", silent <= capacity + 2L * deepChunk)
        assertTrue(l.isFinished)
        assertEquals(RenderLoop.Step.FINISHED, l.step())
    }

    @Test
    fun `not FINISHED while playing`() {
        val l = loop(steadyEngine())
        repeat(300) { assertEquals(RenderLoop.Step.CONTINUE, l.step()) }
        assertFalse(l.isFinished)
        assertTrue(firstSink.writes.none { Signal.isSilent(it) })
    }

    @Test
    fun `keepAlive during the silent tail resets the silence count - FINISHED again needs a full capacity of new silence`() {
        val e = steadyEngine()
        val l = loop(e)
        e.pause()
        // Drain until 10 silent blocks were written, well short of capacity.
        var guard = 0
        while (trailingSilentFrames(firstSink.writes) < 10L * interactiveChunk) {
            assertEquals(RenderLoop.Step.CONTINUE, l.step())
            assertTrue(++guard < 200)
        }
        var ran = false
        assertTrue(l.keepAlive { ran = true; e.play() })
        assertTrue(ran)
        repeat(10) { assertEquals(RenderLoop.Step.CONTINUE, l.step()) }
        assertFalse("fades in again", Signal.isSilent(firstSink.writes.last()))
        e.pause()
        val from = firstSink.writes.size
        stepUntilFinished(l)
        val silent = trailingSilentFrames(firstSink.writes, from)
        assertTrue("FINISHED after only $silent new silent frames", silent >= capacity)
    }

    @Test
    fun `after FINISHED keepAlive returns false without running the action`() {
        val e = steadyEngine()
        val l = loop(e)
        e.pause()
        stepUntilFinished(l)
        var ran = false
        assertFalse(l.keepAlive { ran = true })
        assertFalse(ran)
        assertTrue(l.isFinished)
    }

    @Test
    fun `keepAlive before FINISHED runs the action and returns true`() {
        val l = loop(steadyEngine())
        l.step()
        var ran = false
        assertTrue(l.keepAlive { ran = true })
        assertTrue(ran)
        assertFalse(l.isFinished)
    }

    // --- errors ---

    @Test
    fun `a write error is FAILED`() {
        val l = loop(steadyEngine())
        l.step()
        firstSink.failNextWrite(-3) // ERROR_INVALID_OPERATION
        assertEquals(RenderLoop.Step.FAILED, l.step())
        assertEquals(1, factory.createCalls)
    }

    @Test
    fun `a dead object re-creates the sink and continues`() {
        val l = loop(steadyEngine())
        l.interactive = false
        repeat(3) { l.step() }
        firstSink.failNextWrite(RenderLoop.ERROR_DEAD_OBJECT)
        assertEquals(RenderLoop.Step.CONTINUE, l.step())
        assertEquals(2, factory.created.size)
        val second = factory.created[1]
        assertSame(second, l.sink)
        assertTrue("the dead sink is released", firstSink.released)
        repeat(5) { assertEquals(RenderLoop.Step.CONTINUE, l.step()) }
        assertTrue(second.writeCount >= 5)
        assertEquals(1, second.playCalls)
        assertTrue(second.events.indexOf("play") > second.events.indexOf("write"))
        assertEquals("setBufferFrames once on the new sink", listOf(capacity), second.bufferCalls)
        assertEquals(0, firstSink.writesAfterRelease)
    }

    @Test
    fun `a second dead object soon after the re-create is FAILED`() {
        val l = loop(steadyEngine())
        l.interactive = false
        l.step()
        firstSink.failNextWrite(RenderLoop.ERROR_DEAD_OBJECT)
        assertEquals(RenderLoop.Step.CONTINUE, l.step())
        repeat(10) { l.step() } // 2.5 s, well inside the 60 s window
        factory.created[1].failNextWrite(RenderLoop.ERROR_DEAD_OBJECT)
        assertEquals(RenderLoop.Step.FAILED, l.step())
        assertEquals(2, factory.created.size)
    }

    @Test
    fun `a dead object more than 60 s of written audio after the last re-create re-creates again`() {
        val l = loop(steadyEngine())
        l.interactive = false
        l.step()
        firstSink.failNextWrite(RenderLoop.ERROR_DEAD_OBJECT)
        assertEquals(RenderLoop.Step.CONTINUE, l.step())
        val stepsFor61s = (61.0 / RenderLoop.DEEP_CHUNK_SECONDS).toInt()
        repeat(stepsFor61s) { assertEquals(RenderLoop.Step.CONTINUE, l.step()) }
        factory.created[1].failNextWrite(RenderLoop.ERROR_DEAD_OBJECT)
        assertEquals(RenderLoop.Step.CONTINUE, l.step())
        assertEquals(3, factory.created.size)
        assertSame(factory.created[2], l.sink)
    }

    @Test
    fun `a dead object with the factory returning null is FAILED`() {
        val l = loop(steadyEngine())
        l.step()
        factory.returnNull = true
        firstSink.failNextWrite(RenderLoop.ERROR_DEAD_OBJECT)
        assertEquals(RenderLoop.Step.FAILED, l.step())
        assertEquals(2, factory.createCalls)
    }

    // --- mixer ---

    @Test
    fun `with a steady engine the output is the selected generator times the gain`() {
        for (type in NoiseType.entries) {
            factory.created.clear()
            val volume = 70
            val l = loop(steadyEngine(type, volume))
            repeat(10) { l.step() }
            val gain = VolumeCurve.gainForPercent(volume)
            val gen = NoiseGenerator(type, rate, NoiseGenerator.DEFAULT_SEED)
            for ((i, block) in firstSink.writes.withIndex()) {
                val frames = block.size / 2
                val ref = FloatArray(block.size)
                gen.fill(ref, frames)
                for (k in block.indices) {
                    val want = ref[k] * gain
                    assertTrue(
                        "$type block $i sample $k: got ${block[k]}, want $want",
                        abs(block[k] - want) <= 1e-6f + 1e-5f * abs(want),
                    )
                }
            }
        }
    }

    @Test
    fun `peak stays at or below 1 during a white-to-brown crossfade at 100 percent`() {
        val e = steadyEngine(NoiseType.WHITE, 100)
        val l = loop(e)
        repeat(5) { l.step() }
        assertTrue(l.keepAlive { e.setType(NoiseType.BROWN.ordinal) })
        val from = firstSink.writes.size
        repeat(60) { l.step() } // 2.4 s: the whole 1 s crossfade and then some brown
        val after = firstSink.writes.drop(from)
        for (b in after) assertTrue("peak ${Signal.peak(b)}", Signal.peak(b) <= 1f)
        assertTrue("ends on brown", Signal.lag1Left(after.last()) > 0.9)
        assertTrue("started on white", Signal.lag1Left(firstSink.writes.first()) < 0.2)
    }

    @Test
    fun `no allocation over 400 steps`() {
        val bean = ManagementFactory.getThreadMXBean()
        assumeTrue("needs com.sun.management.ThreadMXBean", bean is com.sun.management.ThreadMXBean)
        val sun = bean as com.sun.management.ThreadMXBean
        assumeTrue(sun.isThreadAllocatedMemorySupported && sun.isThreadAllocatedMemoryEnabled)
        val sink = FakeSink(capacity, record = false)
        val l = RenderLoop(steadyEngine(), factory, sink)
        repeat(50) { l.step() } // warm-up, with the screen on
        l.interactive = false
        repeat(50) { l.step() }
        val before = sun.currentThreadAllocatedBytes
        repeat(400) { l.step() }
        val allocated = sun.currentThreadAllocatedBytes - before
        println("allocated by 400 steps: $allocated bytes")
        assertTrue("allocated $allocated bytes", allocated < 1024)
        assertEquals(500, sink.writeCount)
    }
}
