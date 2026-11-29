package io.github.markotranda.whitenoise.playback

import io.github.markotranda.whitenoise.audio.LevelEngine
import io.github.markotranda.whitenoise.audio.NoiseType
import io.github.markotranda.whitenoise.audio.VolumeCurve

/**
 * The playing/paused state machine (F-0003) and the one owner of everything audio: focus, the
 * wake lock, the foreground service start, the level engine and the render loop. Main thread
 * only; commands take effect at once and listeners are called synchronously.
 *
 * "Active" means playing, or a paused loop still draining its fade. After every call:
 * - focus is held iff [PlayerState.isPlaying] (I-0002);
 * - the wake lock is held iff active (NF-0001.2), and the service stays in the foreground while active;
 * - while playing, a loop is open and the engine is fading in or playing.
 *
 * [PlayerState.isPlaying] is the controller's own flag, never derived from [LevelEngine.State]
 * (N-0027). The controller never writes settings: the caller saves type, volume and long fade-in.
 * Its clamped volume is the source of truth.
 */
class PlaybackController internal constructor(
    initialType: NoiseType,
    initialVolumePercent: Int,
    initialLongFadeIn: Boolean,
    private val focus: AudioFocusPort,
    private val wakeLock: WakeLockPort,
    private val foreground: ForegroundPort,
    private val sinks: PcmSinkFactory,
    private val runner: LoopRunner,
) {
    var state = PlayerState(
        isPlaying = false,
        type = initialType,
        volumePercent = clampVolume(initialVolumePercent),
        longFadeIn = initialLongFadeIn,
    )
        private set

    private val listeners = mutableListOf<PlayerStateListener>()
    private val activeListeners = mutableListOf<() -> Unit>()
    private var engine: LevelEngine? = null
    private var loop: RenderLoop? = null
    private var focusListener: FocusListener? = null

    internal val isActive: Boolean get() = state.isPlaying || loop != null

    fun addListener(listener: PlayerStateListener) {
        if (listener !in listeners) listeners += listener
    }

    fun removeListener(listener: PlayerStateListener) {
        listeners -= listener
    }

    internal fun addActiveListener(listener: () -> Unit) {
        if (listener !in activeListeners) activeListeners += listener
    }

    internal fun removeActiveListener(listener: () -> Unit) {
        activeListeners -= listener
    }

    fun toggle() = if (state.isPlaying) pause() else play()

    fun play() {
        if (state.isPlaying) return
        val wasActive = isActive
        if (!requestFocus()) {
            notifyListeners()
            return
        }
        val current = loop
        val e = engine
        val resumed = current != null && e != null && current.keepAlive { e.play() }
        if (!resumed) {
            // Nothing open, or a finished loop whose queue holds only silence: start afresh.
            closeLoop()
            if (!openLoop()) {
                abandonFocus()
                wakeLock.release()
                notifyListeners()
                if (wasActive) becameInactive()
                return
            }
        }
        state = state.copy(isPlaying = true)
        wakeLock.acquire()
        if (!foreground.start()) {
            stopNow()
            return
        }
        notifyListeners()
    }

    fun pause() {
        if (!state.isPlaying) return
        engine?.pause()
        abandonFocus()
        state = state.copy(isPlaying = false)
        notifyListeners()
        if (loop == null) becameInactive()
    }

    fun setType(type: NoiseType) {
        if (type == state.type) return
        engine?.setType(type.ordinal)
        state = state.copy(type = type)
        notifyListeners()
    }

    fun setVolume(percent: Int) {
        val v = clampVolume(percent)
        if (v == state.volumePercent) return
        engine?.setVolume(v)
        state = state.copy(volumePercent = v)
        notifyListeners()
    }

    fun setLongFadeIn(on: Boolean) {
        if (on == state.longFadeIn) return
        engine?.setLongFade(on)
        state = state.copy(longFadeIn = on)
        notifyListeners()
    }

    /** Hard stop: cuts the sound at once and releases everything. For failures only. */
    internal fun stopNow() {
        val wasActive = isActive
        val wasPlaying = state.isPlaying
        engine?.stop()
        closeLoop()
        if (wasPlaying) {
            abandonFocus()
            state = state.copy(isPlaying = false)
        }
        wakeLock.release()
        if (wasPlaying) notifyListeners()
        if (wasActive) becameInactive()
    }

    private fun openLoop(): Boolean {
        val s = state
        val e = LevelEngine(
            sampleRate = sinks.sampleRate,
            typeCount = NoiseType.entries.size,
            initialType = s.type.ordinal,
            initialVolumePercent = s.volumePercent,
            initialLongFade = s.longFadeIn,
        )
        // Playing before the first block is rendered, so the output never starts with silence.
        e.play()
        val sink = sinks.create() ?: return false
        val l = RenderLoop(e, sinks, sink)
        engine = e
        loop = l
        runner.start(l, ::onLoopEnd)
        return true
    }

    private fun closeLoop() {
        val l = loop ?: return
        loop = null
        engine = null
        runner.stop(l)
    }

    private fun onLoopEnd(ended: RenderLoop, step: RenderLoop.Step) {
        if (ended !== loop) return
        if (step == RenderLoop.Step.FINISHED && !state.isPlaying) {
            closeLoop()
            wakeLock.release()
            becameInactive()
        } else {
            // A failure, or a loop that finished while playing (impossible until M-0004): cut.
            stopNow()
        }
    }

    private fun requestFocus(): Boolean {
        val listener = object : FocusListener {
            override fun onLoss() {
                // Calls, alarms and ducking are M-0004 (I-0002); for now a permanent loss pauses.
                if (focusListener === this) pause()
            }
        }
        if (!focus.request(listener)) return false
        focusListener = listener
        return true
    }

    private fun abandonFocus() {
        focusListener = null
        focus.abandon()
    }

    private fun notifyListeners() {
        val s = state
        for (l in listeners.toList()) l.onPlayerStateChanged(s)
    }

    private fun becameInactive() {
        for (l in activeListeners.toList()) l()
    }

    private fun clampVolume(percent: Int) = percent.coerceIn(VolumeCurve.MIN_PERCENT, VolumeCurve.MAX_PERCENT)
}
