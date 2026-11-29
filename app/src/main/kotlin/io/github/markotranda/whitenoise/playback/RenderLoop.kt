package io.github.markotranda.whitenoise.playback

import io.github.markotranda.whitenoise.audio.LevelEngine
import io.github.markotranda.whitenoise.audio.NoiseGenerator
import io.github.markotranda.whitenoise.audio.NoiseType
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * One output's render loop, a block at a time: the render thread calls [step] until it stops
 * returning [Step.CONTINUE]. Pure Kotlin, so tests drive it without a thread.
 *
 * - **Buffering (N-0027):** deep (the whole capacity, about 1 s, in 0.25 s writes, W-0001 §2)
 *   only while nobody can interact ([interactive] false) and the engine is steady; otherwise
 *   0.2 s in 0.04 s writes, so commands are heard within about 0.25 s.
 * - **Draining:** a block counts as silent if the engine was stopped both before and after
 *   rendering it. After a capacity's worth of silent frames in a row the whole queue is silence,
 *   and the loop finishes, so releasing the track can't cut off the pause fade.
 * - **Locking:** one lock covers the finish check, the silence count and [keepAlive], never the
 *   render or the blocking write. Order: this lock, then the engine's monitor.
 * - **Errors:** a dead object (audioserver restart) gets a new sink, at most once per
 *   [DEAD_OBJECT_WINDOW_SECONDS] of written audio; any other write error fails the loop.
 */
internal class RenderLoop(
    private val engine: LevelEngine,
    private val sinks: PcmSinkFactory,
    firstSink: PcmSink,
) {
    enum class Step { CONTINUE, FINISHED, FAILED }

    /** True while the screen is on. Written from the main thread. */
    @Volatile var interactive: Boolean = true

    @Volatile var sink: PcmSink = firstSink
        private set

    @Volatile var lastChunkFrames: Int = 0
        private set

    private val sampleRate = sinks.sampleRate
    private val deepChunk = framesFor(DEEP_CHUNK_SECONDS)
    private val interactiveChunk = framesFor(INTERACTIVE_CHUNK_SECONDS)
    private val interactiveBuffer = framesFor(INTERACTIVE_BUFFER_SECONDS)
    private val deadObjectWindow = (DEAD_OBJECT_WINDOW_SECONDS * sampleRate).roundToLong()
    private val mixer = NoiseMixer(sampleRate, max(deepChunk, interactiveChunk))
    private val buffer = FloatArray(max(deepChunk, interactiveChunk) * NoiseGenerator.CHANNELS)

    private val lock = Any()
    private var finished = false        // guarded by lock
    private var silentFrames = 0L       // guarded by lock

    // Render thread only.
    private var playing = false         // play() called on the current sink
    private var deep: Boolean? = null   // the buffer setting applied to the current sink
    private var framesSinceRecreate = Long.MAX_VALUE

    @Volatile private var stopRequested = false

    val isFinished: Boolean
        get() = synchronized(lock) { finished }

    /** From the runner, before it stops the thread: no more sink re-creates. */
    fun requestStop() {
        stopRequested = true
    }

    /** Unless finished, runs [action] atomically with the finish check and returns true. */
    fun keepAlive(action: () -> Unit): Boolean = synchronized(lock) {
        if (finished) return false
        action()
        true
    }

    fun step(): Step {
        val stoppedBefore: Boolean
        synchronized(lock) {
            if (finished) return Step.FINISHED
            stoppedBefore = engine.isStopped
            if (stoppedBefore && silentFrames >= sink.capacityFrames) {
                finished = true
                return Step.FINISHED
            }
        }

        val s = sink
        val wantDeep = !interactive && engine.isSteady
        if (wantDeep != deep) {
            s.setBufferFrames(if (wantDeep) s.capacityFrames else interactiveBuffer)
            deep = wantDeep
        }
        val frames = if (wantDeep) deepChunk else interactiveChunk
        mixer.render(engine, buffer, frames)
        val n = s.write(buffer, frames)
        if (n < 0) return onWriteError(n)
        // A blocking write is only short when the track was paused under it (a stop): count what went in.
        lastChunkFrames = n
        if (framesSinceRecreate < deadObjectWindow) framesSinceRecreate += n
        if (!playing) {
            s.play()
            playing = true
        }
        synchronized(lock) {
            silentFrames = if (stoppedBefore && engine.isStopped) silentFrames + n else 0L
        }
        return Step.CONTINUE
    }

    private fun onWriteError(code: Int): Step {
        if (code != ERROR_DEAD_OBJECT || framesSinceRecreate < deadObjectWindow || stopRequested) return Step.FAILED
        sink.release()
        val fresh = sinks.create() ?: return Step.FAILED
        sink = fresh
        playing = false
        deep = null
        framesSinceRecreate = 0L
        return Step.CONTINUE
    }

    private fun framesFor(seconds: Double): Int = max(1, (seconds * sampleRate).roundToInt())

    companion object {
        const val DEEP_CHUNK_SECONDS = 0.25
        const val INTERACTIVE_CHUNK_SECONDS = 0.04
        const val INTERACTIVE_BUFFER_SECONDS = 0.2
        const val DEAD_OBJECT_WINDOW_SECONDS = 60.0

        /** AudioTrack.ERROR_DEAD_OBJECT, kept here so the loop stays free of Android classes. */
        const val ERROR_DEAD_OBJECT = -6
    }
}

/**
 * Turns the engine's gains into stereo audio: each active type's generator times its per-frame
 * gain, summed. The gains sum to at most 1 (a linear crossfade), so the mix never exceeds the
 * loudest generator's peak and can't clip (W-0008). Allocation-free; one render thread only.
 */
private class NoiseMixer(sampleRate: Int, private val maxFrames: Int) {
    private val generators = NoiseType.entries
        .map { NoiseGenerator(it, sampleRate) }
        .toTypedArray()
    private val gains = Array(generators.size) { FloatArray(maxFrames) }
    private val scratch = FloatArray(maxFrames * NoiseGenerator.CHANNELS)

    fun render(engine: LevelEngine, out: FloatArray, frames: Int) {
        // The engine first: it advances its clock and says which types are audible (N-0027).
        engine.render(frames, gains)
        out.fill(0f, 0, frames * NoiseGenerator.CHANNELS)
        for (t in generators.indices) {
            if (!engine.isActive(t)) continue
            generators[t].fill(scratch, frames)
            val g = gains[t]
            var i = 0
            for (f in 0 until frames) {
                val gain = g[f]
                out[i] += scratch[i] * gain
                out[i + 1] += scratch[i + 1] * gain
                i += 2
            }
        }
    }
}
