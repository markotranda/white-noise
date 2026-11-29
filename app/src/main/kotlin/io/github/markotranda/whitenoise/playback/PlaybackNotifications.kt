package io.github.markotranda.whitenoise.playback

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.media.session.MediaSession
import io.github.markotranda.whitenoise.MainActivity
import io.github.markotranda.whitenoise.R
import io.github.markotranda.whitenoise.audio.NoiseType

/**
 * The playback notification (I-0001): the app name (in the header), the noise type, and one
 * play/pause action. Ongoing while playing, so it can only be swiped away when paused. No timer
 * text yet (M-0004).
 */
internal object PlaybackNotifications {
    const val CHANNEL_ID = "playback"

    fun ensureChannel(context: Context) {
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.channel_playback),
            NotificationManager.IMPORTANCE_LOW,
        )
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    fun typeLabel(context: Context, type: NoiseType): String = context.getString(
        when (type) {
            NoiseType.WHITE -> R.string.noise_white
            NoiseType.PINK -> R.string.noise_pink
            NoiseType.BROWN -> R.string.noise_brown
        },
    )

    fun build(context: Context, state: PlayerState, token: MediaSession.Token): Notification {
        val playing = state.isPlaying
        val toggle = Notification.Action.Builder(
            Icon.createWithResource(context, if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play),
            context.getString(if (playing) R.string.action_pause else R.string.action_play),
            PendingIntent.getForegroundService(
                context,
                REQUEST_TOGGLE,
                // Play or pause by what the notification shows, so a stale or double tap can't do the opposite.
                Intent(context, PlaybackService::class.java)
                    .setAction(if (playing) PlaybackService.ACTION_PAUSE else PlaybackService.ACTION_PLAY),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            ),
        ).build()
        // Opens the app the way the launcher does, so an existing task comes forward.
        val open = Intent(context, MainActivity::class.java)
            .setAction(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(typeLabel(context, state.type))
            .setOngoing(playing)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(
                PendingIntent.getActivity(
                    context,
                    REQUEST_OPEN,
                    open,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
            .setDeleteIntent(
                PendingIntent.getBroadcast(
                    context,
                    REQUEST_DISMISS,
                    Intent(context, NotificationDismissedReceiver::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
            .addAction(toggle)
            .setStyle(Notification.MediaStyle().setMediaSession(token).setShowActionsInCompactView(0))
            .build()
    }

    private const val REQUEST_OPEN = 0
    private const val REQUEST_TOGGLE = 1
    private const val REQUEST_DISMISS = 2
}
