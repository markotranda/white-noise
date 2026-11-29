package io.github.markotranda.whitenoise.playback

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Handler
import android.os.PowerManager
import android.os.Process
import android.util.Log
import io.github.markotranda.whitenoise.audio.NoiseGenerator

/**
 * W-0001 §2's output: stream mode, power saving, float stereo at the native rate, about 1 s of
 * capacity. The effective size is set by the render loop.
 */
internal class AudioTrackSink private constructor(private val track: AudioTrack) : PcmSink {
    override val capacityFrames: Int = track.bufferCapacityInFrames

    override fun setBufferFrames(frames: Int) {
        track.setBufferSizeInFrames(frames)
    }

    override fun write(data: FloatArray, frames: Int): Int {
        val n = track.write(data, 0, frames * NoiseGenerator.CHANNELS, AudioTrack.WRITE_BLOCKING)
        return if (n < 0) n else n / NoiseGenerator.CHANNELS
    }

    override fun play() = track.play()

    /**
     * Frees a write blocked on the render thread. The queue is dropped, so only for a hard stop or
     * a loop whose queue is already silence.
     */
    fun abort() {
        runCatching {
            track.pause()
            track.flush()
        }
    }

    override fun release() = track.release()

    class Factory(context: Context) : PcmSinkFactory {
        override val sampleRate: Int = nativeRate(context.getSystemService(AudioManager::class.java))

        override fun create(): PcmSink? {
            val track = try {
                AudioTrack.Builder()
                    .setAudioAttributes(AndroidAudioFocus.MEDIA_ATTRIBUTES)
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .build(),
                    )
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_POWER_SAVING)
                    .setBufferSizeInBytes(sampleRate * NoiseGenerator.CHANNELS * Float.SIZE_BYTES)
                    .build()
            } catch (e: Exception) {
                // UnsupportedOperationException or IllegalArgumentException: the output can't open.
                Log.w(TAG, "AudioTrack could not be built", e)
                return null
            }
            if (track.state != AudioTrack.STATE_INITIALIZED) {
                Log.w(TAG, "AudioTrack not initialized (state ${track.state})")
                track.release()
                return null
            }
            return AudioTrackSink(track)
        }
    }

    companion object {
        const val FALLBACK_RATE = 48_000

        fun nativeRate(audioManager: AudioManager): Int =
            audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull()
                ?.takeIf { it in NoiseGenerator.MIN_SAMPLE_RATE..NoiseGenerator.MAX_SAMPLE_RATE }
                ?: FALLBACK_RATE
    }
}

/**
 * Runs each loop on its own `THREAD_PRIORITY_AUDIO` thread, and keeps the loop's [RenderLoop.interactive]
 * in step with the screen while it runs.
 */
internal class ThreadLoopRunner(private val context: Context, private val main: Handler) : LoopRunner {
    private val running = mutableMapOf<RenderLoop, Run>()   // main thread only

    private class Run(val thread: Thread, val receiver: BroadcastReceiver) {
        @Volatile var stopping = false
    }

    override fun start(loop: RenderLoop, onEnd: (RenderLoop, RenderLoop.Step) -> Unit) {
        loop.interactive = context.getSystemService(PowerManager::class.java).isInteractive
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                loop.interactive = intent.action == Intent.ACTION_SCREEN_ON
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        lateinit var run: Run
        val thread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            val end = try {
                var step = RenderLoop.Step.CONTINUE
                while (step == RenderLoop.Step.CONTINUE && !run.stopping) step = loop.step()
                step
            } catch (e: Throwable) {
                Log.e(TAG, "render thread failed", e)
                RenderLoop.Step.FAILED
            }
            // The render thread owns the sink: it releases it, never while a write is running.
            runCatching { loop.sink.release() }
            if (end != RenderLoop.Step.CONTINUE) main.post { if (!run.stopping) onEnd(loop, end) }
        }, "noise-render")
        run = Run(thread, receiver)
        running[loop] = run
        thread.start()
    }

    override fun stop(loop: RenderLoop) {
        val run = running.remove(loop) ?: return
        run.stopping = true
        loop.requestStop()
        runCatching { context.unregisterReceiver(run.receiver) }
        (loop.sink as? AudioTrackSink)?.abort()
        run.thread.join(JOIN_MS)
        if (run.thread.isAlive) Log.w(TAG, "render thread still running after stop; it releases its sink on exit")
    }

    private companion object {
        const val JOIN_MS = 1000L
    }
}
