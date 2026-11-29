package io.github.markotranda.whitenoise.playback

/**
 * Audio focus events, on the main thread. W-0011 acts on [onLoss] only; M-0004 fills in the
 * rest (I-0002: calls, alarms, ducking).
 */
internal interface FocusListener {
    /** Permanent loss: another app plays media (F-0011). */
    fun onLoss()
    fun onTransientLoss() {}
    fun onDuck() {}
    fun onGain() {}
}

internal interface AudioFocusPort {
    /**
     * Requests `AUDIOFOCUS_GAIN` for `USAGE_MEDIA` with `willPauseWhenDucked`. True if granted.
     * Events of a request that is no longer current (abandoned or replaced) are dropped.
     */
    fun request(listener: FocusListener): Boolean
    fun abandon()
}

internal interface WakeLockPort {
    val isHeld: Boolean
    fun acquire()
    fun release()
}

internal fun interface ForegroundPort {
    /** Starts [PlaybackService] in the foreground; false if the system refuses it now. */
    fun start(): Boolean
}

/** Where rendered audio goes: an AudioTrack on the device, a fake in tests. */
internal interface PcmSink {
    /** The actual capacity, in frames. */
    val capacityFrames: Int
    fun setBufferFrames(frames: Int)
    /** Blocking write of interleaved stereo; frames written, or a negative AudioTrack error code. */
    fun write(data: FloatArray, frames: Int): Int
    fun play()
    fun release()
}

internal interface PcmSinkFactory {
    /** The native output rate; 48 000 if unknown or outside NoiseGenerator's range. */
    val sampleRate: Int
    /** A new sink at [sampleRate], or null if the output can't be opened. */
    fun create(): PcmSink?
}

/**
 * Runs each [RenderLoop] on its own thread. [start] reports the loop's end
 * ([RenderLoop.Step.FINISHED] or [RenderLoop.Step.FAILED]) to `onEnd` on the main thread.
 * [stop] stops the loop at once, waits for its thread and releases its sink; idempotent.
 */
internal interface LoopRunner {
    fun start(loop: RenderLoop, onEnd: (RenderLoop, RenderLoop.Step) -> Unit)
    fun stop(loop: RenderLoop)
}
