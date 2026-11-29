package io.github.markotranda.whitenoise.playback

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log

/**
 * The foreground anchor for playback (F-0008): in the foreground while the controller is active
 * (playing, or a pause fade still draining), with the notification from [PlaybackNotifications].
 *
 * - Every start command calls `startForeground` first, from the controller's current state, so a
 *   start can never time out, and a cold start from the notification works.
 * - Plays from outside the app (the notification action, the session) arrive here as actions,
 *   so the service is in the foreground before audio focus is requested (targetSdk 35+).
 * - When the controller goes inactive, the notification is detached in its paused state, and
 *   the service stops with the latest start ID, never under a pending foreground start.
 * - It never touches playback in `onDestroy`: a stop followed by a quick start would pause the new play.
 */
class PlaybackService : Service() {
    private lateinit var controller: PlaybackController
    private lateinit var bridge: MediaSessionBridge
    private var lastStartId = 0
    private var inForeground = false
    private var shown: PlayerState? = null

    private val stateListener = PlayerStateListener { state ->
        if (inForeground && changesNotification(state)) post(state)
    }

    private val inactiveListener: () -> Unit = { leaveForeground() }

    override fun onCreate() {
        super.onCreate()
        controller = Playback.controller(this)
        bridge = Playback.bridge(this)
        PlaybackNotifications.ensureChannel(this)
        controller.addListener(stateListener)
        controller.addActiveListener(inactiveListener)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        if (!enterForeground()) {
            controller.stopNow()
            leaveForeground()
            return START_NOT_STICKY
        }
        when (intent?.action) {
            ACTION_TOGGLE -> controller.toggle()
            ACTION_PLAY -> controller.play()
            ACTION_PAUSE -> controller.pause()
        }
        if (!controller.isActive) leaveForeground()
        return START_NOT_STICKY
    }

    private fun enterForeground(): Boolean = try {
        val state = controller.state
        startForeground(
            NOTIFICATION_ID,
            PlaybackNotifications.build(this, state, bridge.token),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
        )
        shown = state
        inForeground = true
        true
    } catch (e: IllegalStateException) {
        // ForegroundServiceStartNotAllowedException, or a foreground start the system refuses.
        Log.w(TAG, "startForeground refused", e)
        false
    } catch (e: SecurityException) {
        Log.w(TAG, "startForeground refused", e)
        false
    }

    /** Shows [state] by updating the service's own foreground notification. */
    private fun post(state: PlayerState) {
        shown = state
        startForeground(
            NOTIFICATION_ID,
            PlaybackNotifications.build(this, state, bridge.token),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
        )
    }

    private fun leaveForeground() {
        if (inForeground) {
            val state = controller.state
            if (changesNotification(state)) post(state)
            stopForeground(STOP_FOREGROUND_DETACH)
            inForeground = false
        }
        stopSelfResult(lastStartId)
    }

    /** Only what the notification shows; a volume drag never re-posts it. */
    private fun changesNotification(state: PlayerState): Boolean {
        val last = shown
        return last == null || last.isPlaying != state.isPlaying || last.type != state.type
    }

    override fun onDestroy() {
        controller.removeListener(stateListener)
        controller.removeActiveListener(inactiveListener)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_TOGGLE = "io.github.markotranda.whitenoise.action.TOGGLE"
        const val ACTION_PLAY = "io.github.markotranda.whitenoise.action.PLAY"
        const val ACTION_PAUSE = "io.github.markotranda.whitenoise.action.PAUSE"
        const val NOTIFICATION_ID = 1
    }
}

/** The paused notification was swiped away: the session stops taking media buttons (I-0002.2). */
class NotificationDismissedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Playback.onNotificationDismissed()
    }
}
