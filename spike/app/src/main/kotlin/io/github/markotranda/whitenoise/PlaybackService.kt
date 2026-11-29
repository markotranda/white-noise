package io.github.markotranda.whitenoise

import android.Manifest
import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import io.github.markotranda.whitenoise.dsp.NoiseType

/**
 * Foreground media service (platform APIs only). Every start command calls startForeground first,
 * then acts. Focus follows I-0002 via [FocusPolicy]; every event goes to the on-screen log.
 */
class PlaybackService : Service() {
    enum class State { STOPPED, PLAYING, PAUSED }

    private lateinit var session: MediaSession
    private lateinit var player: NoisePlayer
    private lateinit var am: AudioManager
    private val main = Handler(Looper.getMainLooper())
    private var wakeLock: PowerManager.WakeLock? = null
    private var focus: AudioFocusRequest? = null
    private var lastUsages: List<String> = emptyList()

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> log("screen off")
                Intent.ACTION_SCREEN_ON -> log("screen on")
                AudioManager.ACTION_AUDIO_BECOMING_NOISY -> {
                    log("audio becoming noisy (output disconnected)")
                    if (state == State.PLAYING) userPause("becoming noisy")
                }
            }
        }
    }

    private val playbackCallback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>) {
            val usages = configs.map { usageName(it.audioAttributes.usage) }.sorted()
            if (usages != lastUsages) {
                lastUsages = usages
                log("active playback usages: ${usages.ifEmpty { listOf("none") }}")
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        log("service created")
        am = getSystemService(AudioManager::class.java)
        player = NoisePlayer(this, ::log) { log("player failed, stopping"); stopAll() }
        type = savedType(this)
        session = MediaSession(this, "noise").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() { log("session: onPlay"); play(type) }
                override fun onPause() { log("session: onPause"); userPause("session") }
                override fun onStop() { log("session: onStop"); stopAll() }
            })
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Playback", NotificationManager.IMPORTANCE_LOW)
        )
        registerReceiver(
            receiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON)
                addAction(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            },
            RECEIVER_NOT_EXPORTED,
        )
        am.registerAudioPlaybackCallback(playbackCallback, main)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // First, for every action: no ForegroundServiceDidNotStartInTimeException.
        if (!startForegroundNow()) { stopAll(); return START_NOT_STICKY }
        val t = intent?.getStringExtra(EXTRA_TYPE)?.let { runCatching { NoiseType.valueOf(it) }.getOrNull() }
        when (intent?.action) {
            ACTION_PLAY -> play(t ?: type)
            // Paused for a call counts as "playing" for the button (I-0001/F-0009): pressing it pauses for real.
            ACTION_TOGGLE -> if (state == State.PLAYING || pausedByFocus) userPause("notification/app") else play(t ?: type)
            ACTION_PAUSE -> userPause("app")
            ACTION_TYPE -> t?.let { setType(it) }
            ACTION_STOP -> stopAll()
            else -> log("start command without action: ${intent?.action}")
        }
        if (state == State.STOPPED) stopAll()
        return START_NOT_STICKY // after a kill, no restart: the log shows the kill
    }

    private fun startForegroundNow(): Boolean = try {
        startForeground(NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        true
    } catch (e: Exception) {
        log("startForeground failed, stopping: $e")
        false
    }

    private fun setType(t: NoiseType) {
        type = t
        saveType(this, t)
        player.type = t
        log("type -> $t")
        updateUi()
    }

    private fun play(t: NoiseType) {
        if (t != type) setType(t)
        if (state == State.PLAYING) return
        if (pausedByFocus) { log("play ignored: paused for a call; press pause to pause for real"); return }
        if (focus == null) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
                )
                .setWillPauseWhenDucked(true) // the app sees every duck and applies its own duck factor
                .setOnAudioFocusChangeListener(::onFocusChange, main)
                .build()
            val r = am.requestAudioFocus(req)
            val rName = when (r) {
                AudioManager.AUDIOFOCUS_REQUEST_GRANTED -> "GRANTED"
                AudioManager.AUDIOFOCUS_REQUEST_FAILED -> "FAILED"
                AudioManager.AUDIOFOCUS_REQUEST_DELAYED -> "DELAYED"
                else -> "$r"
            }
            log("focus request: $rName (mode ${FocusPolicy.modeName(am.mode)})")
            if (r != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) { updateUi(); return }
            focus = req
        }
        player.duck = 1f
        val ok = if (state == State.PAUSED && player.isPaused) { player.resume(); true } else player.start(type)
        if (!ok) {
            log("output could not be opened; not playing")
            abandonFocus(); updateUi(); return
        }
        acquireWakeLock()
        state = State.PLAYING
        pausedByFocus = false
        session.isActive = true
        log("playback start: $type")
        logStartDiagnostics()
        updateUi()
        if (!startForegroundNow()) { stopAll(); return }
        main.postDelayed(::logNotificationState, 1500) // notifications are posted asynchronously
    }

    private fun userPause(why: String) {
        if (state != State.PLAYING && !(state == State.PAUSED && pausedByFocus)) return
        player.pause()
        releaseWakeLock()
        abandonFocus()
        state = State.PAUSED
        pausedByFocus = false
        log("playback pause ($why)")
        updateUi()
    }

    private fun onFocusChange(change: Int) {
        val mode = am.mode
        val action = FocusPolicy.decide(change, FocusPolicy.isCallMode(mode))
        log("focus change: ${FocusPolicy.name(change)}, mode ${FocusPolicy.modeName(mode)}, usages $lastUsages -> $action")
        when (action) {
            is FocusAction.Duck -> if (state == State.PLAYING) { player.duck = action.gain; log("ducked to ${action.gain}") }
            is FocusAction.Pause -> if (state == State.PLAYING) {
                player.pause()
                releaseWakeLock()
                state = State.PAUSED
                pausedByFocus = action.transient
                if (!action.transient) abandonFocus()
                log(if (action.transient) "playback pause (focus, transient: will resume)" else "playback pause (focus lost for good)")
                updateUi()
            } else if (!action.transient && state == State.PAUSED && pausedByFocus) {
                pausedByFocus = false
                abandonFocus()
                log("focus lost for good while paused for a call: stays paused")
                updateUi()
            }
            FocusAction.Restore -> {
                if (player.duck != 1f) { player.duck = 1f; log("duck restored to 1.0") }
                if (state == State.PAUSED && pausedByFocus) {
                    player.resume(); acquireWakeLock()
                    state = State.PLAYING; pausedByFocus = false
                    log("playback resume (focus regained)")
                    updateUi()
                }
            }
            FocusAction.Ignore -> {}
        }
    }

    private fun stopAll() {
        if (state != State.STOPPED) log("playback stop")
        player.stop()
        releaseWakeLock()
        abandonFocus()
        state = State.STOPPED
        pausedByFocus = false
        session.isActive = false
        updateUi()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun abandonFocus() {
        focus?.let { am.abandonAudioFocusRequest(it) }
        focus = null
    }

    private fun acquireWakeLock() {
        if (!wakeLockEnabled(this)) { log("wake lock: off (toggle)"); return }
        val wl = wakeLock ?: getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "whitenoise:playback")
            .apply { setReferenceCounted(false) }
            .also { wakeLock = it }
        if (!wl.isHeld) wl.acquire()
    }

    private fun releaseWakeLock() {
        wakeLock?.let { if (it.isHeld) it.release() }
    }

    private fun logStartDiagnostics() {
        val pm = getSystemService(PowerManager::class.java)
        val actm = getSystemService(ActivityManager::class.java)
        val bucket = runCatching {
            when (val b = getSystemService(UsageStatsManager::class.java).appStandbyBucket) {
                UsageStatsManager.STANDBY_BUCKET_ACTIVE -> "ACTIVE"
                UsageStatsManager.STANDBY_BUCKET_WORKING_SET -> "WORKING_SET"
                UsageStatsManager.STANDBY_BUCKET_FREQUENT -> "FREQUENT"
                UsageStatsManager.STANDBY_BUCKET_RARE -> "RARE"
                UsageStatsManager.STANDBY_BUCKET_RESTRICTED -> "RESTRICTED"
                else -> "$b"
            }
        }.getOrElse { "?" }
        val version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull()
        log(
            "context: $packageName $version, wake lock ${if (wakeLockEnabled(this)) "on" else "off"}, " +
                "battery ${SpikeApp.batteryPercent(this)}%, ignoringBatteryOptimizations=${pm.isIgnoringBatteryOptimizations(packageName)}, " +
                "backgroundRestricted=${actm.isBackgroundRestricted}, standby bucket $bucket, " +
                "notification permission ${if (notificationsGranted(this)) "granted" else "denied"}"
        )
    }

    private fun logNotificationState() {
        val nm = getSystemService(NotificationManager::class.java)
        val shown = runCatching { nm.activeNotifications.any { it.id == NOTIFICATION_ID } }.getOrDefault(false)
        log("notification: areNotificationsEnabled=${nm.areNotificationsEnabled()}, playback notification active=$shown")
    }

    private fun updateUi() {
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(
                    PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
                        PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP
                )
                .setState(
                    if (state == State.PLAYING || pausedByFocus) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                    PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1f,
                )
                .build()
        )
        session.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, "White Noise spike - ${typeLabel(type)}")
                .putString(MediaMetadata.METADATA_KEY_ARTIST, stateLabel())
                .build()
        )
        if (state != State.STOPPED) {
            runCatching { getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification()) }
        }
        changed()
    }

    private fun stateLabel() = when {
        state == State.PAUSED && pausedByFocus -> "paused (call)"
        else -> state.name.lowercase()
    }

    private fun notification(): Notification {
        val playing = state == State.PLAYING || pausedByFocus
        val toggle = Notification.Action.Builder(
            Icon.createWithResource(this, if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play),
            if (playing) "Pause" else "Play",
            servicePending(ACTION_TOGGLE, 1),
        ).build()
        val stop = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel), "Stop", servicePending(ACTION_STOP, 2),
        ).build()
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("White Noise spike - ${typeLabel(type)}")
            .setContentText(stateLabel())
            .setOngoing(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
            )
            .addAction(toggle)
            .addAction(stop)
            .setStyle(Notification.MediaStyle().setMediaSession(session.sessionToken).setShowActionsInCompactView(0))
            .build()
    }

    private fun servicePending(action: String, code: Int): PendingIntent =
        PendingIntent.getForegroundService(
            this, code, Intent(this, PlaybackService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    override fun onTaskRemoved(rootIntent: Intent?) {
        log("task removed (app swiped from recents); service keeps running")
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        log("service destroyed")
        main.removeCallbacksAndMessages(null) // no late notification check after stop
        player.stop()
        releaseWakeLock()
        abandonFocus()
        state = State.STOPPED
        pausedByFocus = false
        changed()
        runCatching { unregisterReceiver(receiver) }
        runCatching { am.unregisterAudioPlaybackCallback(playbackCallback) }
        session.release()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun log(msg: String) = SpikeApp.log(msg)

    companion object {
        const val CHANNEL = "playback"
        const val NOTIFICATION_ID = 1
        const val ACTION_PLAY = "io.github.markotranda.whitenoise.action.PLAY"
        const val ACTION_PAUSE = "io.github.markotranda.whitenoise.action.PAUSE"
        const val ACTION_TOGGLE = "io.github.markotranda.whitenoise.action.TOGGLE"
        const val ACTION_STOP = "io.github.markotranda.whitenoise.action.STOP"
        const val ACTION_TYPE = "io.github.markotranda.whitenoise.action.TYPE"
        const val EXTRA_TYPE = "type"

        /** Read by the activity's status line. Main thread only. */
        @Volatile var state = State.STOPPED; private set
        @Volatile var type = NoiseType.PINK; private set
        /** Paused by a call (transient loss in call mode): the button and controls act as if playing (I-0001). */
        @Volatile var pausedByFocus = false; private set
        private val listeners = mutableListOf<() -> Unit>()
        fun addListener(l: () -> Unit) { listeners += l }
        fun removeListener(l: () -> Unit) { listeners -= l }
        private fun changed() = listeners.toList().forEach { it() }

        fun savedType(ctx: Context): NoiseType = runCatching {
            NoiseType.valueOf(ctx.getSharedPreferences(SpikeApp.PREFS, MODE_PRIVATE).getString("type", null) ?: "PINK")
        }.getOrDefault(NoiseType.PINK)

        fun saveType(ctx: Context, t: NoiseType) =
            ctx.getSharedPreferences(SpikeApp.PREFS, MODE_PRIVATE).edit().putString("type", t.name).apply()

        fun wakeLockEnabled(ctx: Context) =
            ctx.getSharedPreferences(SpikeApp.PREFS, MODE_PRIVATE).getBoolean("wakeLock", true)

        fun notificationsGranted(ctx: Context) =
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

        fun typeLabel(t: NoiseType) = t.name.lowercase().replaceFirstChar { it.uppercase() }

        fun usageName(u: Int): String = when (u) {
            AudioAttributes.USAGE_MEDIA -> "MEDIA"
            AudioAttributes.USAGE_ALARM -> "ALARM"
            AudioAttributes.USAGE_VOICE_COMMUNICATION -> "VOICE_COMMUNICATION"
            AudioAttributes.USAGE_VOICE_COMMUNICATION_SIGNALLING -> "VOICE_SIGNALLING"
            AudioAttributes.USAGE_NOTIFICATION_RINGTONE -> "RINGTONE"
            AudioAttributes.USAGE_NOTIFICATION -> "NOTIFICATION"
            AudioAttributes.USAGE_NOTIFICATION_EVENT -> "NOTIFICATION_EVENT"
            AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE -> "NAVIGATION"
            AudioAttributes.USAGE_ASSISTANCE_SONIFICATION -> "SONIFICATION"
            AudioAttributes.USAGE_ASSISTANT -> "ASSISTANT"
            AudioAttributes.USAGE_GAME -> "GAME"
            AudioAttributes.USAGE_UNKNOWN -> "UNKNOWN"
            else -> "USAGE_$u"
        }
    }
}
