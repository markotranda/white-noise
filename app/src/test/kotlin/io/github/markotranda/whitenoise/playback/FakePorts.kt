package io.github.markotranda.whitenoise.playback

import io.github.markotranda.whitenoise.audio.NoiseGenerator
import io.github.markotranda.whitenoise.audio.NoiseType
import kotlin.math.sqrt

/** Hand-made fakes for the playback ports. Single-threaded: the tests drive everything. */

internal class FakeFocusPort : AudioFocusPort {
    /** Whether the next request is granted. */
    var grant = true

    inner class Request(val listener: FocusListener, val granted: Boolean) {
        val isCurrent: Boolean get() = current === this
        /** Delivers a loss like the platform would: dropped unless this request is still current. */
        fun fireLoss() { if (isCurrent) listener.onLoss() }
        fun fireTransientLoss() { if (isCurrent) listener.onTransientLoss() }
    }

    val requests = mutableListOf<Request>()
    var abandons = 0
        private set
    private var current: Request? = null

    /** Focus is held: the latest request was granted and not abandoned since. */
    val isHeld: Boolean get() = current != null

    override fun request(listener: FocusListener): Boolean {
        val r = Request(listener, grant)
        requests += r
        current = if (grant) r else null
        return grant
    }

    override fun abandon() {
        abandons++
        current = null
    }
}

internal class FakeWakeLock : WakeLockPort {
    override var isHeld = false
        private set
    var acquires = 0
        private set
    var releases = 0
        private set

    override fun acquire() {
        acquires++
        isHeld = true
    }

    override fun release() {
        releases++
        isHeld = false
    }
}

internal class FakeForeground : ForegroundPort {
    var succeed = true
    var starts = 0
        private set

    override fun start(): Boolean {
        starts++
        return succeed
    }
}

/**
 * Records what a [RenderLoop] does to it. With [record] false it only counts (no allocation),
 * for the allocation test.
 */
internal class FakeSink(
    override val capacityFrames: Int = 48_000,
    private val record: Boolean = true,
) : PcmSink {
    /** Copies of each block written (interleaved stereo, `frames * 2` samples). */
    val writes = mutableListOf<FloatArray>()
    val writeFrames = mutableListOf<Int>()
    /** "write", "play", "buffer", "release", in call order. */
    val events = mutableListOf<String>()
    val bufferCalls = mutableListOf<Int>()
    var playCalls = 0
        private set
    var releaseCalls = 0
        private set
    val released: Boolean get() = releaseCalls > 0
    var writesAfterRelease = 0
        private set
    var totalFrames = 0L
        private set
    var writeCount = 0
        private set

    private var nextWriteResult: Int? = null

    /** The next write returns [code] (negative AudioTrack error) and writes nothing. */
    fun failNextWrite(code: Int) {
        nextWriteResult = code
    }

    override fun setBufferFrames(frames: Int) {
        if (record) {
            bufferCalls += frames
            events += "buffer"
        }
    }

    override fun write(data: FloatArray, frames: Int): Int {
        if (released) writesAfterRelease++
        val fail = nextWriteResult
        if (fail != null) {
            nextWriteResult = null
            if (record) events += "error"
            return fail
        }
        writeCount++
        totalFrames += frames
        if (record) {
            writes += data.copyOf(frames * 2)
            writeFrames += frames
            events += "write"
        }
        return frames
    }

    override fun play() {
        playCalls++
        if (record) events += "play"
    }

    override fun release() {
        releaseCalls++
        if (record) events += "release"
    }
}

internal class FakeSinkFactory(
    override val sampleRate: Int = 48_000,
    var capacityFrames: Int = 48_000,
) : PcmSinkFactory {
    /** create() returns null while set. */
    var returnNull = false
    val created = mutableListOf<FakeSink>()
    var createCalls = 0
        private set

    override fun create(): PcmSink? {
        createCalls++
        if (returnNull) return null
        return FakeSink(capacityFrames).also { created += it }
    }
}

/**
 * Starts nothing: a test steps each loop on demand. When a step returns FINISHED or FAILED the
 * loop's thread would end and post onEnd; the fake delivers it at once unless [holdEnds] is set
 * (then [deliver] does it later). [stop] releases the loop's sink, like the real runner, and a
 * stopped loop never delivers onEnd.
 */
internal class FakeLoopRunner : LoopRunner {
    inner class Entry(val loop: RenderLoop, val onEnd: (RenderLoop, RenderLoop.Step) -> Unit) {
        var stopped = false
        /** The FINISHED/FAILED the loop returned, if it ended. */
        var ended: RenderLoop.Step? = null
        var delivered = false
    }

    val entries = mutableListOf<Entry>()
    var holdEnds = false
    var stopCalls = 0
        private set

    /** Started and not stopped (the controller's view of an open loop may lag behind). */
    val open: List<Entry> get() = entries.filter { !it.stopped }
    val current: Entry get() = entries.last()

    override fun start(loop: RenderLoop, onEnd: (RenderLoop, RenderLoop.Step) -> Unit) {
        check(entries.none { it.loop === loop }) { "loop started twice" }
        entries += Entry(loop, onEnd)
    }

    override fun stop(loop: RenderLoop) {
        stopCalls++
        for (e in entries) {
            if (e.loop === loop && !e.stopped) {
                e.stopped = true
                loop.sink.release()
            }
        }
    }

    fun isStopped(loop: RenderLoop): Boolean = entries.single { it.loop === loop }.stopped

    /**
     * Steps [entry] up to [n] times, stopping at its end. Returns the last result. The end is
     * delivered to onEnd unless [holdEnds] is set.
     */
    fun step(entry: Entry = current, n: Int = 1): RenderLoop.Step {
        var result = RenderLoop.Step.CONTINUE
        repeat(n) {
            check(!entry.stopped) { "stepping a stopped loop" }
            check(entry.ended == null) { "stepping a loop that already ended" }
            result = entry.loop.step()
            if (result != RenderLoop.Step.CONTINUE) {
                entry.ended = result
                if (!holdEnds) deliver(entry)
                return result
            }
        }
        return result
    }

    /** Steps until the loop ends, or fails the test after [max] steps. */
    fun stepUntilEnd(entry: Entry = current, max: Int = 2_000): RenderLoop.Step {
        repeat(max) {
            val r = step(entry)
            if (r != RenderLoop.Step.CONTINUE) return r
        }
        throw AssertionError("loop did not end within $max steps")
    }

    /** Delivers [step] (default: the end the loop returned) to the controller's onEnd. */
    fun deliver(entry: Entry, step: RenderLoop.Step = checkNotNull(entry.ended) { "loop has not ended" }) {
        entry.delivered = true
        entry.onEnd(entry.loop, step)
    }
}

/** Signal helpers over interleaved stereo blocks. */
internal object Signal {
    fun rms(block: FloatArray): Double {
        if (block.isEmpty()) return 0.0
        var s = 0.0
        for (x in block) s += x.toDouble() * x
        return sqrt(s / block.size)
    }

    fun isSilent(block: FloatArray): Boolean = block.all { it == 0f }

    fun peak(block: FloatArray): Float = block.maxOfOrNull { kotlin.math.abs(it) } ?: 0f

    /** Lag-1 autocorrelation of the left channel: about 0 for white, near 1 for brown. */
    fun lag1Left(block: FloatArray): Double {
        val n = block.size / 2
        var mean = 0.0
        for (i in 0 until n) mean += block[2 * i]
        mean /= n
        var num = 0.0
        var den = 0.0
        for (i in 0 until n) {
            val a = block[2 * i] - mean
            den += a * a
            if (i + 1 < n) num += a * (block[2 * (i + 1)] - mean)
        }
        return if (den == 0.0) 0.0 else num / den
    }

    /** RMS of [type]'s generator at unit gain, over one second. */
    fun generatorRms(type: NoiseType, sampleRate: Int = 48_000): Double {
        val buf = FloatArray(sampleRate * NoiseGenerator.CHANNELS)
        NoiseGenerator(type, sampleRate).fill(buf, sampleRate)
        return rms(buf)
    }
}
