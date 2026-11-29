package io.github.markotranda.whitenoise.playback

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.PowerManager
import android.util.Log

/**
 * Media audio focus (I-0002): `AUDIOFOCUS_GAIN` for `USAGE_MEDIA`, with `willPauseWhenDucked`
 * so the system never ducks the app behind its back (W-0001 §4). Each [request] builds a fresh
 * request, and events from a request that is no longer current are dropped, so a loss queued
 * before a pause can't pause the next play.
 */
internal class AndroidAudioFocus(private val audioManager: AudioManager, private val handler: Handler) : AudioFocusPort {
    private var current: AudioFocusRequest? = null

    override fun request(listener: FocusListener): Boolean {
        current?.let { audioManager.abandonAudioFocusRequest(it) }
        current = null
        lateinit var request: AudioFocusRequest
        request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(MEDIA_ATTRIBUTES)
            .setWillPauseWhenDucked(true)
            // Re-posted and checked when it runs, so an event that was on its way when the
            // request was abandoned or replaced is dropped.
            .setOnAudioFocusChangeListener({ change ->
                handler.post { if (current === request) dispatch(change, listener) }
            }, handler)
            .build()
        val result = audioManager.requestAudioFocus(request)
        if (result != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            Log.i(TAG, "focus request refused ($result)")
            return false
        }
        current = request
        return true
    }

    override fun abandon() {
        val request = current ?: return
        current = null
        audioManager.abandonAudioFocusRequest(request)
    }

    private fun dispatch(change: Int, listener: FocusListener) {
        Log.i(TAG, "focus change $change")
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> listener.onLoss()
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> listener.onTransientLoss()
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> listener.onDuck()
            AudioManager.AUDIOFOCUS_GAIN -> listener.onGain()
        }
    }

    companion object {
        val MEDIA_ATTRIBUTES: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
    }
}

/** A partial wake lock, held only while active (NF-0001.2). Never a screen lock (F-0008 behavior 3). */
internal class AndroidWakeLock(context: Context) : WakeLockPort {
    private val lock: PowerManager.WakeLock = context.getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "whitenoise:playback")
        .apply { setReferenceCounted(false) }

    override val isHeld: Boolean get() = lock.isHeld

    // No timeout on purpose: with the timer off, playback lasts all night. Released on pause.
    @SuppressLint("WakelockTimeout")
    override fun acquire() {
        if (!lock.isHeld) lock.acquire()
    }

    override fun release() {
        if (lock.isHeld) lock.release()
    }
}

/** Starts [PlaybackService]; it puts itself in the foreground in `onStartCommand`. */
internal class ServiceForegroundPort(private val context: Context) : ForegroundPort {
    override fun start(): Boolean = startPlaybackService(context, null)
}

/** `startForegroundService` for [PlaybackService]; false if the system refuses it. */
internal fun startPlaybackService(context: Context, action: String?): Boolean = try {
    context.startForegroundService(Intent(context, PlaybackService::class.java).setAction(action))
    true
} catch (e: IllegalStateException) {
    // ForegroundServiceStartNotAllowedException is an IllegalStateException.
    Log.w(TAG, "foreground service start refused", e)
    false
} catch (e: SecurityException) {
    Log.w(TAG, "foreground service start refused", e)
    false
}

internal const val TAG = "WhiteNoise"
