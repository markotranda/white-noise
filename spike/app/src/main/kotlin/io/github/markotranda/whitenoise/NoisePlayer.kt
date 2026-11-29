package io.github.markotranda.whitenoise

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import io.github.markotranda.whitenoise.dsp.NoiseType
import io.github.markotranda.whitenoise.dsp.StereoNoise

/**
 * Recommended audio path: AudioTrack, float PCM, stereo, native rate, POWER_SAVING,
 * ~1 s buffer filled in 250 ms chunks with blocking writes from one thread (~4 app wakeups/s).
 */
class NoisePlayer(private val context: Context) {
    @Volatile private var running = false
    @Volatile var volume = 0.5f
    private var thread: Thread? = null
    private var track: AudioTrack? = null

    /** Returns false if the output can't be opened (F-0001: don't start, don't crash). */
    fun start(type: NoiseType): Boolean {
        val am = context.getSystemService(AudioManager::class.java)
        val rate = am.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull() ?: 48_000
        val chunkFrames = rate / 4
        val t = try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                        .setSampleRate(rate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_POWER_SAVING)
                .setBufferSizeInBytes(rate * 2 * 4) // ~1 s of stereo float
                .build()
        } catch (e: Exception) {
            return false
        }
        if (t.state != AudioTrack.STATE_INITIALIZED) { t.release(); return false }
        track = t
        running = true
        thread = Thread({
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO)
            val noise = StereoNoise(type, rate)
            val buf = FloatArray(chunkFrames * 2)
            noise.render(buf, chunkFrames, volume)
            t.write(buf, 0, buf.size, AudioTrack.WRITE_BLOCKING) // prime before play()
            t.play()
            while (running) {
                noise.render(buf, chunkFrames, volume)
                val n = t.write(buf, 0, buf.size, AudioTrack.WRITE_BLOCKING)
                if (n < 0) break // ERROR_DEAD_OBJECT etc.: log in the spike
            }
        }, "noise").apply { start() }
        return true
    }

    fun underruns(): Int = track?.underrunCount ?: 0

    fun stop() {
        running = false
        track?.pause(); track?.flush()
        thread?.join(500)
        track?.release(); track = null; thread = null
    }
}
