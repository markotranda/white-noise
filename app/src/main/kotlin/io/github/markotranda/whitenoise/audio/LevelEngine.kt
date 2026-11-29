package io.github.markotranda.whitenoise.audio

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToLong

/**
 * Decides how loud each noise type is, frame by frame. It produces gains only, no audio: the
 * playback service multiplies each generator's output by its gain.
 *
 * - Noise types are indices `0 until typeCount`.
 * - The clock is the number of frames rendered, never wall time.
 * - Commands apply at once (the queries change immediately) and are heard from the next
 *   control-block boundary, on a grid of [CONTROL_FRAMES] that persists across [render] calls.
 * - All public members are synchronized, so commands may come from another thread than [render].
 * - [render] allocates nothing.
 *
 * Levels live on [VolumeCurve]'s perceptual scale (position `u`):
 * - fading in: `u = f * uVol`, with `f` rising linearly to 1 on a schedule fixed when the fade
 *   starts, and `uVol` the smoothed set volume;
 * - playing: `u = uVol`;
 * - pausing: `u` falls linearly from its value at the pause to 0 in [PAUSE_FADE_SECONDS].
 *
 * Gain of a type = its crossfade weight x `VolumeCurve.gain(u)` x the duck factor. The weights
 * always sum to 1 (a linear crossfade, so brown can't clip).
 *
 * Room for the timer fade-out (M-0004): a fifth state with `f` falling from `min(1, u / uVol)` to
 * 0 over the time left and `u = f * uVol`, so the slider scales the remaining fade (F-0006).
 *
 * [State] is the level state only. Whether the app counts as playing is the service's business.
 */
class LevelEngine(
    private val sampleRate: Int,
    private val typeCount: Int = 3,
    initialType: Int = 0,
    initialVolumePercent: Int = 100,
    initialLongFade: Boolean = false,
) {
    enum class State { STOPPED, FADING_IN, PLAYING, PAUSING }

    init {
        require(sampleRate > 0) { "sampleRate must be > 0, got $sampleRate" }
        require(typeCount >= 1) { "typeCount must be >= 1, got $typeCount" }
        require(initialType in 0 until typeCount) { "initialType $initialType not in 0 until $typeCount" }
    }

    private val volumeSlewPerBlock = CONTROL_FRAMES / (VOLUME_SLEW_SECONDS * sampleRate)
    private val pauseFrames = secondsToFrames(PAUSE_FADE_SECONDS)
    private val crossfadeFrames = secondsToFrames(CROSSFADE_SECONDS)

    private var currentState = State.STOPPED
    private var selected = initialType
    private var volume = initialVolumePercent.coerceIn(VolumeCurve.MIN_PERCENT, VolumeCurve.MAX_PERCENT)
    private var longFadeOn = initialLongFade

    // Perceptual positions: the output, and the smoothed set volume with its target.
    private var uOut = 0.0
    private var uVolTarget = VolumeCurve.position(volume).toDouble()
    private var uVol = uVolTarget

    // Fade-in: f = f0 + (1 - f0) * elapsed / frames.
    private var fadeF0 = 0.0
    private var fadeElapsed = 0L
    private var fadeFrames = 1L

    // Pause fade: u = pauseFrom * (1 - elapsed / pauseFrames).
    private var pauseFrom = 0.0
    private var pauseElapsed = 0L

    // Crossfade: w = (1 - a) * weightsFrom + a * onehot(selected), a = elapsed / crossfadeFrames.
    private val weights = DoubleArray(typeCount).also { it[initialType] = 1.0 }
    private val weightsFrom = DoubleArray(typeCount)
    private var crossfading = false
    private var crossfadeElapsed = 0L

    // Duck factor in dB: a fixed-length ramp from duckFromDb to duckTargetDb.
    private var duckDb = 0.0
    private var duckFromDb = 0.0
    private var duckTargetDb = 0.0
    private var duckElapsed = 0L
    private var duckFrames = 1L

    // The current control block: gains interpolate from blockFrom to blockTo; blockPos frames done.
    private val blockFrom = FloatArray(typeCount)
    private val blockTo = FloatArray(typeCount)
    private var blockPos = 0
    // True once a whole block was steady with constant gains: render can then fill constants.
    private var settled = false
    private val active = BooleanArray(typeCount)

    val state: State
        @Synchronized get() = currentState
    /**
     * STOPPED and the rendered output is silent from here on, so the track may stop. When a pause
     * fade ends inside a control block that a render left half done, this turns true only at the
     * next block boundary.
     */
    val isStopped: Boolean
        @Synchronized get() = currentState == State.STOPPED && (blockPos == 0 || blockFrom.all { it == 0f })
    val isSteady: Boolean
        @Synchronized get() = steady()
    val selectedType: Int
        @Synchronized get() = selected
    val volumePercent: Int
        @Synchronized get() = volume
    val longFade: Boolean
        @Synchronized get() = longFadeOn
    val duckFactor: Float
        @Synchronized get() = dbToGain(duckDb).toFloat()

    @Synchronized
    fun isActive(type: Int): Boolean {
        require(type in 0 until typeCount) { "type $type not in 0 until $typeCount" }
        return active[type]
    }

    @Synchronized
    fun play() {
        when (currentState) {
            State.STOPPED -> {
                snapWeights()
                startFadeIn(0.0)
            }
            State.PAUSING -> {
                if (uOut >= uVol) {
                    // The slider was lowered during the pause fade: carry on from here and slew down.
                    uVol = uOut
                    currentState = State.PLAYING
                } else {
                    startFadeIn(uOut / uVol)
                }
            }
            State.FADING_IN, State.PLAYING -> return
        }
        settled = false
    }

    @Synchronized
    fun pause() {
        if (currentState != State.FADING_IN && currentState != State.PLAYING) return
        pauseFrom = uOut
        pauseElapsed = 0L
        currentState = State.PAUSING
        settled = false
    }

    @Synchronized
    fun stop() {
        enterStopped()
        blockFrom.fill(0f)
        blockTo.fill(0f)
        settled = false
    }

    @Synchronized
    fun setType(type: Int) {
        require(type in 0 until typeCount) { "type $type not in 0 until $typeCount" }
        if (type == selected) return
        selected = type
        if (currentState == State.STOPPED) {
            snapWeights()
        } else {
            weights.copyInto(weightsFrom)
            crossfadeElapsed = 0L
            crossfading = true
        }
        settled = false
    }

    @Synchronized
    fun setVolume(percent: Int) {
        volume = percent.coerceIn(VolumeCurve.MIN_PERCENT, VolumeCurve.MAX_PERCENT)
        uVolTarget = VolumeCurve.position(volume).toDouble()
        if (currentState == State.STOPPED) uVol = uVolTarget
        settled = false
    }

    @Synchronized
    fun setLongFade(on: Boolean) {
        longFadeOn = on
    }

    @Synchronized
    fun setDuck(factor: Float) {
        if (factor.isNaN()) return
        val target = 20.0 * log10(factor.coerceIn(MIN_DUCK, 1f).toDouble())
        if (currentState == State.STOPPED) {
            duckDb = target
            duckFromDb = target
            duckTargetDb = target
        } else {
            duckFromDb = duckDb
            duckTargetDb = target
            duckElapsed = 0L
            duckFrames = secondsToFrames(if (target < duckDb) DUCK_DOWN_SECONDS else DUCK_UP_SECONDS)
        }
        settled = false
    }

    /** Advances the clock by [frames] and writes each type's gain per frame into `gains[type]`. */
    @Synchronized
    fun render(frames: Int, gains: Array<FloatArray>) {
        require(frames >= 0) { "frames must be >= 0, got $frames" }
        require(gains.size >= typeCount) { "need $typeCount gain arrays, got ${gains.size}" }
        for (t in 0 until typeCount) {
            require(gains[t].size >= frames) { "gains[$t] has ${gains[t].size} frames, need $frames" }
        }
        if (frames == 0) return
        active.fill(false)
        var start = 0
        while (start < frames) {
            if (blockPos == 0) {
                if (settled && steady()) {
                    // Nothing moves: constant gains for the rest of the call.
                    for (t in 0 until typeCount) {
                        gains[t].fill(blockTo[t], start, frames)
                        if (blockTo[t] > 0f) active[t] = true
                    }
                    blockPos = (frames - start) % CONTROL_FRAMES
                    return
                }
                nextBlock()
            }
            val n = min(CONTROL_FRAMES - blockPos, frames - start)
            for (t in 0 until typeCount) {
                val from = blockFrom[t]
                val step = (blockTo[t] - from) / CONTROL_FRAMES
                val out = gains[t]
                for (k in 1..n) {
                    val p = blockPos + k
                    out[start + k - 1] = if (p == CONTROL_FRAMES) blockTo[t] else from + step * p
                }
                if (from > 0f || blockTo[t] > 0f) active[t] = true
            }
            blockPos = (blockPos + n) % CONTROL_FRAMES
            start += n
        }
    }

    /** Advances the state by one control block and sets the block's target gains. */
    private fun nextBlock() {
        val wasSteady = steady()
        advance(CONTROL_FRAMES)
        val level = VolumeCurve.exactGain(uOut) * dbToGain(duckDb)
        var constant = true
        for (t in 0 until typeCount) {
            blockFrom[t] = blockTo[t]
            blockTo[t] = (weights[t] * level).toFloat()
            if (blockTo[t] != blockFrom[t]) constant = false
        }
        settled = wasSteady && constant && steady()
    }

    private fun advance(n: Int) {
        val slewDiff = uVolTarget - uVol
        uVol = if (abs(slewDiff) <= volumeSlewPerBlock) uVolTarget else uVol + volumeSlewPerBlock * Math.signum(slewDiff)

        if (duckDb != duckTargetDb) {
            duckElapsed += n
            duckDb = if (duckElapsed >= duckFrames) {
                duckTargetDb
            } else {
                duckFromDb + (duckTargetDb - duckFromDb) * duckElapsed / duckFrames
            }
        }

        if (crossfading) {
            crossfadeElapsed += n
            if (crossfadeElapsed >= crossfadeFrames) {
                snapWeights()
            } else {
                val a = crossfadeElapsed.toDouble() / crossfadeFrames
                for (t in 0 until typeCount) {
                    weights[t] = (1.0 - a) * weightsFrom[t] + if (t == selected) a else 0.0
                }
            }
        }

        when (currentState) {
            State.FADING_IN -> {
                fadeElapsed += n
                if (fadeElapsed >= fadeFrames) {
                    currentState = State.PLAYING
                    uOut = uVol
                } else {
                    uOut = (fadeF0 + (1.0 - fadeF0) * fadeElapsed / fadeFrames) * uVol
                }
            }
            State.PLAYING -> uOut = uVol
            State.PAUSING -> {
                pauseElapsed += n
                if (pauseElapsed >= pauseFrames) {
                    enterStopped()
                } else {
                    uOut = pauseFrom * (1.0 - pauseElapsed.toDouble() / pauseFrames)
                }
            }
            State.STOPPED -> uOut = 0.0
        }
    }

    /** [seconds] is the length of a whole fade from silence; M-0004's timer change passes its own. */
    private fun startFadeIn(f0: Double, seconds: Double = if (longFadeOn) LONG_FADE_SECONDS else SHORT_FADE_SECONDS) {
        val f = f0.coerceIn(0.0, 1.0)
        fadeF0 = f
        fadeElapsed = 0L
        fadeFrames = secondsToFrames((1.0 - f) * seconds)
        currentState = State.FADING_IN
    }

    private fun enterStopped() {
        currentState = State.STOPPED
        uOut = 0.0
        uVol = uVolTarget
        duckDb = 0.0
        duckFromDb = 0.0
        duckTargetDb = 0.0
        snapWeights()
    }

    private fun snapWeights() {
        crossfading = false
        weights.fill(0.0)
        weights[selected] = 1.0
    }

    private fun steady(): Boolean =
        (currentState == State.PLAYING || currentState == State.STOPPED) &&
            uVol == uVolTarget && duckDb == duckTargetDb && !crossfading

    private fun secondsToFrames(seconds: Double): Long = max(1L, (seconds * sampleRate).roundToLong())

    // Skips the pow per block when not ducked, nearly all the time.
    private fun dbToGain(db: Double): Double = if (db == 0.0) 1.0 else 10.0.pow(db / 20.0)

    companion object {
        const val SHORT_FADE_SECONDS = 3.0
        const val LONG_FADE_SECONDS = 60.0
        const val PAUSE_FADE_SECONDS = 1.0
        const val CROSSFADE_SECONDS = 1.0

        /** Time for a full-range (0 to 100 %) slider move to be followed. */
        const val VOLUME_SLEW_SECONDS = 0.1
        const val DUCK_DOWN_SECONDS = 1.0
        const val DUCK_UP_SECONDS = 3.0
        const val CONTROL_FRAMES = 32

        /**
         * The largest per-frame gain change the engine produces at 44.1 or 48 kHz, except on [stop].
         * The ramps are fixed in time, so at much lower sample rates the steps are larger.
         */
        const val MAX_STEP = 0.002f
        private const val MIN_DUCK = 0.001f
    }
}
