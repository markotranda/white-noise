package io.github.markotranda.whitenoise.playback

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.media.session.MediaSession
import android.os.Looper
import io.github.markotranda.whitenoise.MainActivity
import io.github.markotranda.whitenoise.audio.NoiseType
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config

/**
 * The foreground service on a fake-port controller. The fake ForegroundPort only counts, so each
 * test delivers the start commands itself, as the system would after startForegroundService.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class PlaybackServiceTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val focus = FakeFocusPort()
    private val wake = FakeWakeLock()
    private val foreground = FakeForeground()
    private val sinks = FakeSinkFactory()
    private val runner = FakeLoopRunner()
    private lateinit var controller: PlaybackController
    private lateinit var bridge: MediaSessionBridge

    @Before
    fun setUp() {
        controller = PlaybackController(NoiseType.PINK, 50, false, focus, wake, foreground, sinks, runner)
        bridge = MediaSessionBridge(app, controller) {}
        Playback.install(controller, bridge)
    }

    @After
    fun tearDown() {
        Playback.reset()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun intent(action: String? = null) =
        Intent(app, PlaybackService::class.java).also { if (action != null) it.action = action }

    private fun start(action: String? = null): ServiceController<PlaybackService> =
        Robolectric.buildService(PlaybackService::class.java, intent(action)).create().startCommand(0, 1).also { idle() }

    private fun ServiceController<PlaybackService>.command(startId: Int, action: String? = null) {
        withIntent(intent(action)).startCommand(0, startId)
        idle()
    }

    private val nm: NotificationManager get() = app.getSystemService(NotificationManager::class.java)
    private fun posted(): Notification? = shadowOf(nm).getNotification(PlaybackService.NOTIFICATION_ID)

    private fun title(n: Notification): String? = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
    private fun isOngoing(n: Notification): Boolean = n.flags and Notification.FLAG_ONGOING_EVENT != 0

    private fun assertImmutable(pi: PendingIntent?) {
        assertNotNull(pi)
        assertTrue("pending intent must be immutable", pi!!.isImmutable)
    }

    /** Steps the open loop to its end; the fake runner delivers onEnd. */
    private fun drain() {
        runner.stepUntilEnd()
        idle()
    }

    @Test
    fun `start while playing goes foreground with an ongoing MediaStyle notification`() {
        controller.play()
        val svc = start()
        val shadow = shadowOf(svc.get())
        val n = shadow.lastForegroundNotification
        assertNotNull(n)
        assertEquals(PlaybackService.NOTIFICATION_ID, shadow.lastForegroundNotificationId)
        assertFalse(shadow.isForegroundStopped)
        assertEquals(PlaybackNotifications.CHANNEL_ID, n.channelId)
        assertEquals("android.app.Notification\$MediaStyle", n.extras.getString(Notification.EXTRA_TEMPLATE))
        @Suppress("DEPRECATION")
        assertEquals(bridge.token, n.extras.getParcelable<MediaSession.Token>(Notification.EXTRA_MEDIA_SESSION))
        assertEquals("Pink noise", title(n))
        assertTrue(isOngoing(n))
        assertEquals(1, n.actions.size)
        assertEquals("Pause", n.actions[0].title.toString())
        assertImmutable(n.actions[0].actionIntent)
        assertImmutable(n.contentIntent)
        val content = shadowOf(n.contentIntent)
        assertTrue(content.isActivity)
        assertEquals(MainActivity::class.java.name, content.savedIntent.component?.className)
        assertNotNull(n.deleteIntent)
        assertImmutable(n.deleteIntent)
    }

    @Test
    fun `the notification channel exists`() {
        controller.play()
        start()
        assertNotNull(nm.getNotificationChannel(PlaybackNotifications.CHANNEL_ID))
        assertEquals("Playback", nm.getNotificationChannel(PlaybackNotifications.CHANNEL_ID).name.toString())
    }

    @Test
    fun `pause - not ongoing, foreground until the loop finishes, then detached and stopped`() {
        controller.play()
        val svc = start()
        val shadow = shadowOf(svc.get())
        runner.step(n = 10)
        controller.pause()
        idle()
        val paused = posted()
        assertNotNull(paused)
        assertFalse(isOngoing(paused!!))
        assertEquals("Play", paused.actions.single().title.toString())
        assertFalse(shadow.isForegroundStopped)
        assertFalse(shadow.isStoppedBySelf)
        runner.step(n = 10) // still fading
        idle()
        assertFalse(shadow.isForegroundStopped)

        drain()
        assertTrue(shadow.isForegroundStopped)
        assertFalse("the notification is kept", shadow.notificationShouldRemoved)
        assertNotNull(posted())
        assertTrue(shadow.isStoppedBySelf)
    }

    @Test
    fun `a type change re-posts the notification, a volume change doesn't`() {
        controller.play()
        start()
        val first = posted()
        assertNotNull(first)
        controller.setVolume(70)
        idle()
        assertSame(first, posted())
        controller.setType(NoiseType.WHITE)
        idle()
        val second = posted()
        assertNotSame(first, second)
        assertEquals("White noise", title(second!!))
    }

    @Test
    fun `ACTION_TOGGLE toggles`() {
        controller.play()
        val svc = start()
        svc.command(2, PlaybackService.ACTION_TOGGLE)
        assertFalse(controller.state.isPlaying)
        svc.command(3, PlaybackService.ACTION_TOGGLE)
        assertTrue(controller.state.isPlaying)
        assertFalse(shadowOf(svc.get()).isForegroundStopped)
    }

    @Test
    fun `ACTION_PLAY with focus refused still calls startForeground, then detaches and stops`() {
        focus.grant = false
        val svc = start(PlaybackService.ACTION_PLAY)
        val shadow = shadowOf(svc.get())
        assertFalse(controller.state.isPlaying)
        assertNotNull("startForeground was called", shadow.lastForegroundNotification)
        assertTrue(shadow.isForegroundStopped)
        assertTrue(shadow.isStoppedBySelf)
    }

    @Test
    fun `ACTION_PLAY plays`() {
        val svc = start(PlaybackService.ACTION_PLAY)
        assertTrue(controller.state.isPlaying)
        val shadow = shadowOf(svc.get())
        assertNotNull(shadow.lastForegroundNotification)
        assertFalse(shadow.isForegroundStopped)
    }

    @Test
    fun `play, pause, play before the second start command - the service stays in the foreground`() {
        controller.play()
        val svc = start()
        val shadow = shadowOf(svc.get())
        runner.step(n = 5)
        controller.pause()
        idle()
        controller.play()
        idle()
        assertFalse(shadow.isForegroundStopped)
        svc.command(2)
        assertFalse(shadow.isForegroundStopped)
        assertFalse(shadow.isStoppedBySelf)
        assertTrue(isOngoing(posted()!!))
        runner.step(n = 50)
        idle()
        assertFalse(shadow.isForegroundStopped)
        assertFalse(shadow.isStoppedBySelf)
    }

    @Test
    fun `cold start - ACTION_TOGGLE on a fresh service with nothing playing ends playing`() {
        val svc = start(PlaybackService.ACTION_TOGGLE)
        assertTrue(controller.state.isPlaying)
        val shadow = shadowOf(svc.get())
        assertNotNull(shadow.lastForegroundNotification)
        assertFalse(shadow.isForegroundStopped)
        assertTrue(isOngoing(shadow.lastForegroundNotification))
    }

    @Test
    fun `onBind returns null and onStartCommand is not sticky`() {
        controller.play()
        val svc = Robolectric.buildService(PlaybackService::class.java, intent()).create()
        assertEquals(null, svc.get().onBind(intent()))
        assertEquals(android.app.Service.START_NOT_STICKY, svc.get().onStartCommand(intent(), 0, 1))
    }
}
