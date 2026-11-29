package io.github.markotranda.whitenoise

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRouting
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import io.github.markotranda.whitenoise.dsp.NoiseType
import io.github.markotranda.whitenoise.dsp.StereoNoise

/**
 * W-0001's audio path: AudioTrack, float PCM, stereo, native rate, POWER_SAVING,
 * ~1 s buffer filled in 250 ms chunks with blocking writes from one thread (~4 app wakeups/s).
 * Adds the spike's diagnostics: underruns, write errors, routing, a 10-minute heartbeat.
 */
class NoisePlayer(
    private val context: Context,
    private val log: (String) -> Unit,
    private val onFatal: () -> Unit,
) {
    @Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN") private val lock = Object()
    @Volatile private var running = false
    private var paused = false          // guarded by lock
    private var primePending = false    // guarded by lock: write a chunk before play() on resume
    @Volatile var type: NoiseType = NoiseType.PINK
    @Volatile var duck: Float = 1f
    @Volatile var underruns = 0; private set
    @Volatile private var track: AudioTrack? = null
    private var thread: Thread? = null
    private var rate = 48_000
    private val main = Handler(Looper.getMainLooper())

    private val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    private fun format() = AudioFormat.Builder()
        .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
        .setSampleRate(rate)
        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
        .build()

    private val routingListener = AudioRouting.OnRoutingChangedListener { r ->
        log("routing changed: ${deviceName(r.routedDevice)}")
    }

    private fun createTrack(): AudioTrack? {
        val t = try {
            AudioTrack.Builder()
                .setAudioAttributes(attrs)
                .setAudioFormat(format())
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_POWER_SAVING)
                .setBufferSizeInBytes(rate * 2 * 4) // ~1 s of stereo float
                .build()
        } catch (e: Exception) {
            log("AudioTrack build failed: $e"); return null
        }
        if (t.state != AudioTrack.STATE_INITIALIZED) {
            log("AudioTrack not initialized (state ${t.state})"); t.release(); return null
        }
        t.addOnRoutingChangedListener(routingListener, main)
        return t
    }

    /** Opens the output and starts the render thread. False if the output can't be opened. */
    fun start(type: NoiseType): Boolean {
        if (running) return true
        this.type = type
        val am = context.getSystemService(AudioManager::class.java)
        rate = am.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull() ?: 48_000
        val t = createTrack() ?: return false
        track = t
        logDiagnostics(t)
        underruns = 0; shownUnderruns = 0
        synchronized(lock) { paused = false; primePending = true }
        running = true
        thread = Thread({ renderLoop() }, "noise").apply { start() }
        return true
    }

    private fun logDiagnostics(t: AudioTrack) {
        @Suppress("DEPRECATION")
        val offload = runCatching {
            @Suppress("DEPRECATION")
            val old = AudioManager.isOffloadedPlaybackSupported(format(), attrs)
            val support = when (AudioManager.getPlaybackOffloadSupport(format(), attrs)) {
                AudioManager.PLAYBACK_OFFLOAD_NOT_SUPPORTED -> "NOT_SUPPORTED"
                AudioManager.PLAYBACK_OFFLOAD_SUPPORTED -> "SUPPORTED"
                AudioManager.PLAYBACK_OFFLOAD_GAPLESS_SUPPORTED -> "GAPLESS_SUPPORTED"
                else -> "?"
            }
            "isOffloadedPlaybackSupported=$old, getPlaybackOffloadSupport=$support"
        }.getOrElse { "offload query failed: $it" }
        val perf = when (t.performanceMode) {
            AudioTrack.PERFORMANCE_MODE_POWER_SAVING -> "POWER_SAVING"
            AudioTrack.PERFORMANCE_MODE_LOW_LATENCY -> "LOW_LATENCY"
            AudioTrack.PERFORMANCE_MODE_NONE -> "NONE"
            else -> "${t.performanceMode}"
        }
        log(
            "audio: rate $rate Hz, float stereo, requested buffer $rate frames, " +
                "capacity ${t.bufferCapacityInFrames} frames, size ${t.bufferSizeInFrames} frames, " +
                "performance mode $perf, isOffloadedPlayback=${t.isOffloadedPlayback}, $offload"
        )
    }

    private fun renderLoop() {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO)
        val chunkFrames = rate / 4
        val buf = FloatArray(chunkFrames * 2)
        var current = type
        var noise = StereoNoise(current, rate)
        var frames = 0L
        var writeErrors = 0
        var recreated = false
        var goodSinceRecreate = 0
        var lastBeat = SystemClock.elapsedRealtime()
        var routedLogged = false
        try {
            while (running) {
                var prime: Boolean
                synchronized(lock) {
                    while (paused && running) lock.wait()
                    prime = primePending
                    primePending = false
                }
                if (!running) break
                if (type != current) { current = type; noise = StereoNoise(current, rate) }
                noise.render(buf, chunkFrames, duck)
                val t = track ?: break
                val n = t.write(buf, 0, buf.size, AudioTrack.WRITE_BLOCKING)
                if (n < 0) {
                    writeErrors++
                    log("write() error $n (${writeErrorName(n)}), errors so far $writeErrors")
                    if (n == AudioTrack.ERROR_DEAD_OBJECT && !recreated && running) {
                        recreated = true
                        goodSinceRecreate = 0
                        runCatching { t.release() }
                        val nt = createTrack()
                        if (nt == null) { log("re-creating AudioTrack failed, stopping"); fail(); break }
                        track = nt
                        log("AudioTrack re-created after dead object; underruns reset (was $underruns)")
                        underruns = 0; shownUnderruns = 0 // the new track counts from zero
                        synchronized(lock) { primePending = true }
                        continue
                    }
                    if (running) { log("stopping after write() error"); fail() }
                    break
                }
                frames += n / 2
                if (recreated && ++goodSinceRecreate >= 240) { recreated = false; goodSinceRecreate = 0 } // 60 s of good writes
                if (prime) {
                    // Under the lock, so a pause() between the write and here can't leave the track playing.
                    val started = synchronized(lock) { if (!paused && running) { t.play(); true } else { primePending = true; false } }
                    if (started && !routedLogged) { routedLogged = true; log("playing on ${deviceName(t.routedDevice)}") }
                }
                val u = t.underrunCount
                if (u > underruns) { log("underrun count ${underruns} -> $u"); underruns = u; shownUnderruns = u }
                val now = SystemClock.elapsedRealtime()
                if (now - lastBeat >= HEARTBEAT_MS) {
                    lastBeat = now
                    log(
                        "heartbeat: $current, duck $duck, battery ${SpikeApp.batteryPercent(context)}%, " +
                            "underruns $underruns, frames ${frames}, write errors $writeErrors"
                    )
                }
            }
        } catch (e: Exception) {
            log("render thread exception: $e")
            if (running) fail()
        }
    }

    private fun fail() {
        running = false
        main.post(onFatal)
    }

    fun pause() {
        synchronized(lock) {
            paused = true
            track?.let { runCatching { it.pause(); it.flush() } } // flush frees a blocked write
        }
    }

    fun resume() {
        synchronized(lock) { paused = false; primePending = true; lock.notifyAll() }
    }

    val isPaused: Boolean get() = synchronized(lock) { paused }

    fun stop() {
        running = false
        synchronized(lock) { paused = false; lock.notifyAll() }
        val t = track
        t?.let { runCatching { it.pause(); it.flush() } }
        thread?.join(1000)
        // Release the old track and, if the thread swapped in a new one meanwhile, that one too.
        listOfNotNull(t, track).distinct().forEach {
            runCatching { it.removeOnRoutingChangedListener(routingListener); it.release() }
        }
        track = null; thread = null
    }

    companion object {
        const val HEARTBEAT_MS = 10 * 60 * 1000L

        /** Underruns of the current track, for the status line. */
        @Volatile var shownUnderruns = 0

        fun writeErrorName(n: Int) = when (n) {
            AudioTrack.ERROR_INVALID_OPERATION -> "ERROR_INVALID_OPERATION"
            AudioTrack.ERROR_BAD_VALUE -> "ERROR_BAD_VALUE"
            AudioTrack.ERROR_DEAD_OBJECT -> "ERROR_DEAD_OBJECT"
            AudioTrack.ERROR -> "ERROR"
            else -> "?"
        }

        fun deviceName(d: AudioDeviceInfo?): String {
            if (d == null) return "unknown device"
            val type = when (d.type) {
                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "BUILTIN_SPEAKER"
                AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "BUILTIN_EARPIECE"
                AudioDeviceInfo.TYPE_WIRED_HEADSET -> "WIRED_HEADSET"
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "WIRED_HEADPHONES"
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "BLUETOOTH_A2DP"
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "BLUETOOTH_SCO"
                AudioDeviceInfo.TYPE_BLE_HEADSET -> "BLE_HEADSET"
                AudioDeviceInfo.TYPE_BLE_SPEAKER -> "BLE_SPEAKER"
                AudioDeviceInfo.TYPE_USB_HEADSET -> "USB_HEADSET"
                else -> "type ${d.type}"
            }
            return "$type '${d.productName}'"
        }
    }
}
