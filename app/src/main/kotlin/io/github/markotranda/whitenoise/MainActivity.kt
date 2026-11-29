package io.github.markotranda.whitenoise

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import io.github.markotranda.whitenoise.playback.Playback
import io.github.markotranda.whitenoise.playback.Playback.toStored
import io.github.markotranda.whitenoise.playback.PlaybackController
import io.github.markotranda.whitenoise.playback.PlayerStateListener
import io.github.markotranda.whitenoise.settings.SettingsStore
import io.github.markotranda.whitenoise.ui.MainScreen

/**
 * The only screen (S-0001), wired to the playback controller (W-0011) and the settings store.
 *
 * The screen shows the controller's state, which starts from the remembered settings, and saves
 * each change the user makes (F-0013). It listens from onStart to onStop, so a pause from the
 * notification or a refused play shows at once, and reopening while playing shows the pause icon
 * and the current type (F-0008.3). The volume slider only sets the app's own volume and never the
 * phone's media volume (F-0007.3).
 */
class MainActivity : Activity() {
    private lateinit var controller: PlaybackController
    private lateinit var settings: SettingsStore
    private lateinit var screen: MainScreen
    private val listener = PlayerStateListener { screen.render(it) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        // Edge-to-edge is enforced from targetSdk 35: the window draws behind the system bars,
        // and the content keeps clear of them (and of a display cutout) by padding itself.
        findViewById<View>(R.id.root).setOnApplyWindowInsetsListener { view, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            WindowInsets.CONSUMED
        }
        controller = Playback.controller(this)
        settings = SettingsStore(this)
        screen = MainScreen(
            activity = this,
            onTypePicked = { type ->
                controller.setType(type)
                settings.setNoiseType(controller.state.type.toStored())
            },
            onPlayPausePressed = ::onPlayPausePressed,
            onVolumeChanged = { percent ->
                controller.setVolume(percent)
                settings.setVolume(controller.state.volumePercent)
            },
            onLongFadeInChanged = { on ->
                controller.setLongFadeIn(on)
                settings.setLongFadeIn(controller.state.longFadeIn)
            },
        )
    }

    override fun onStart() {
        super.onStart()
        controller.addListener(listener)
        // A listener isn't called when added: show the current state now.
        screen.render(controller.state)
    }

    override fun onStop() {
        controller.removeListener(listener)
        super.onStop()
    }

    private fun onPlayPausePressed() {
        controller.toggle()
        if (controller.state.isPlaying) askForNotificationsOnce()
    }

    /**
     * I-0001: on the first play that starts, ask for the notification permission once. Playback
     * is already running, so nothing waits for the answer, and the answer itself isn't needed
     * (onRequestPermissionsResult is deliberately not overridden).
     */
    private fun askForNotificationsOnce() {
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        val prefs = getSharedPreferences(UI_PREFS, MODE_PRIVATE)
        if (prefs.getBoolean(KEY_NOTIFICATION_PERMISSION_ASKED, false)) return
        prefs.edit().putBoolean(KEY_NOTIFICATION_PERMISSION_ASKED, true).apply()
        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIFICATIONS)
    }

    companion object {
        internal const val REQUEST_NOTIFICATIONS = 1

        /** App state that isn't a user setting (not D-0001), kept apart from [SettingsStore]. */
        internal const val UI_PREFS = "ui"
        internal const val KEY_NOTIFICATION_PERMISSION_ASKED = "notificationPermissionAsked"
    }
}
