package io.github.markotranda.whitenoise.playback

import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import io.github.markotranda.whitenoise.R

/**
 * The platform media session behind the notification and the lock-screen control (I-0001).
 * Owned by the process, not the service, so the paused control still works after the service
 * has stopped.
 *
 * - Pause goes straight to the controller. Play goes through [startPlay], by default the
 *   foreground service, because from targetSdk 35 focus is only granted to the top app or a
 *   foreground service, and a lock-screen play has neither yet.
 * - Active from each play start until [deactivate] (the paused notification was swiped away),
 *   so a headset or car sending PLAY later can't restart playback the user stopped (I-0002.2).
 * - Updated only when what it shows changes (playing, type), never per volume step.
 */
internal class MediaSessionBridge(
    private val context: Context,
    private val controller: PlaybackController,
    private val startPlay: () -> Unit = { startPlaybackService(context, PlaybackService.ACTION_PLAY) },
) {
    private val session = MediaSession(context, "WhiteNoise")
    private var shown: PlayerState? = null

    val token: MediaSession.Token get() = session.sessionToken
    val isActive: Boolean get() = session.isActive

    init {
        session.setCallback(object : MediaSession.Callback() {
            override fun onPlay() = startPlay()
            override fun onPause() = controller.pause()
        })
        controller.addListener { update(it) }
        update(controller.state)
    }

    fun deactivate() {
        session.isActive = false
    }

    private fun update(state: PlayerState) {
        val last = shown
        if (state.isPlaying && !session.isActive) session.isActive = true
        if (last != null && last.isPlaying == state.isPlaying && last.type == state.type) return
        shown = state
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE)
                .setState(
                    if (state.isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                    PlaybackState.PLAYBACK_POSITION_UNKNOWN,
                    if (state.isPlaying) 1f else 0f,
                )
                .build(),
        )
        session.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, PlaybackNotifications.typeLabel(context, state.type))
                .putString(MediaMetadata.METADATA_KEY_ARTIST, context.getString(R.string.app_name))
                .build(),
        )
    }
}
