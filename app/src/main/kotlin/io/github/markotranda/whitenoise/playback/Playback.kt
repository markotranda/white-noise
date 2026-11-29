package io.github.markotranda.whitenoise.playback

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import io.github.markotranda.whitenoise.audio.NoiseType
import io.github.markotranda.whitenoise.settings.SettingsStore
import io.github.markotranda.whitenoise.settings.StoredNoiseType

/**
 * The process-wide entry point to playback, for the activity (W-0012) and the service. Main
 * thread only. Everything is built once, from the application context.
 *
 * The controller starts from the remembered type, volume and long fade-in (D-0001). It never
 * writes them back: the screen saves each change itself.
 */
object Playback {
    private var controller: PlaybackController? = null

    // Holds only the application context, which lives as long as the process: no leak.
    @SuppressLint("StaticFieldLeak")
    private var bridge: MediaSessionBridge? = null

    fun controller(context: Context): PlaybackController =
        controller ?: create(context.applicationContext).also { controller = it }

    internal fun bridge(context: Context): MediaSessionBridge =
        bridge ?: MediaSessionBridge(context.applicationContext, controller(context)).also { bridge = it }

    internal fun onNotificationDismissed() {
        bridge?.deactivate()
    }

    internal fun install(controller: PlaybackController, bridge: MediaSessionBridge?) {
        this.controller = controller
        this.bridge = bridge
    }

    internal fun reset() {
        controller = null
        bridge = null
    }

    private fun create(app: Context): PlaybackController {
        val settings = SettingsStore(app).load()
        val main = Handler(Looper.getMainLooper())
        return PlaybackController(
            initialType = settings.noiseType.toNoiseType(),
            initialVolumePercent = settings.volume,
            initialLongFadeIn = settings.longFadeIn,
            focus = AndroidAudioFocus(app.getSystemService(AudioManager::class.java), main),
            wakeLock = AndroidWakeLock(app),
            foreground = ServiceForegroundPort(app),
            sinks = AudioTrackSink.Factory(app),
            runner = ThreadLoopRunner(app, main),
        )
    }

    internal fun StoredNoiseType.toNoiseType(): NoiseType = when (this) {
        StoredNoiseType.WHITE -> NoiseType.WHITE
        StoredNoiseType.PINK -> NoiseType.PINK
        StoredNoiseType.BROWN -> NoiseType.BROWN
    }

    /** The way back, for the screen to save the picked type (F-0013). */
    internal fun NoiseType.toStored(): StoredNoiseType = when (this) {
        NoiseType.WHITE -> StoredNoiseType.WHITE
        NoiseType.PINK -> StoredNoiseType.PINK
        NoiseType.BROWN -> StoredNoiseType.BROWN
    }
}
