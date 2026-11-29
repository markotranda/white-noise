package io.github.markotranda.whitenoise.playback

import android.app.Application
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Looper
import io.github.markotranda.whitenoise.audio.NoiseType
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy

/**
 * The lock-screen control (I-0001). Robolectric's MediaController doesn't read a real session,
 * so the test reaches the bridge's [MediaSession] (found by type among its fields), reads its
 * playback state, calls its callback directly, and records what it sends to the session binder.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class MediaSessionBridgeTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val focus = FakeFocusPort()
    private val runner = FakeLoopRunner()
    private lateinit var controller: PlaybackController
    private lateinit var bridge: MediaSessionBridge
    private var startPlays = 0

    @Before
    fun setUp() {
        controller = PlaybackController(
            NoiseType.PINK, 50, false, focus, FakeWakeLock(), FakeForeground(), FakeSinkFactory(), runner,
        )
        bridge = MediaSessionBridge(app, controller) { startPlays++ }
        Playback.install(controller, bridge)
    }

    @After
    fun tearDown() {
        Playback.reset()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun session(): MediaSession {
        var cls: Class<*>? = bridge.javaClass
        while (cls != null) {
            for (f in cls.declaredFields) {
                if (MediaSession::class.java.isAssignableFrom(f.type)) {
                    f.isAccessible = true
                    return f.get(bridge) as MediaSession
                }
            }
            cls = cls.superclass
        }
        fail("MediaSessionBridge holds no MediaSession field")
        throw IllegalStateException()
    }

    private fun playbackState(): PlaybackState? {
        val f = MediaSession::class.java.getDeclaredField("mPlaybackState")
        f.isAccessible = true
        return f.get(session()) as PlaybackState?
    }

    private fun callback(): MediaSession.Callback {
        val s = session()
        val handlerField = MediaSession::class.java.getDeclaredField("mCallback")
        handlerField.isAccessible = true
        val handler = checkNotNull(handlerField.get(s)) { "no callback set on the session" }
        if (handler is MediaSession.Callback) return handler
        for (f in handler.javaClass.declaredFields) {
            if (MediaSession.Callback::class.java.isAssignableFrom(f.type)) {
                f.isAccessible = true
                return f.get(handler) as MediaSession.Callback
            }
        }
        throw AssertionError("no MediaSession.Callback in ${handler.javaClass}")
    }

    /** Replaces the session's binder with one that records each call by name, then forwards it. */
    private fun recordBinderCalls(): MutableList<Pair<String, List<Any?>>> {
        val calls = mutableListOf<Pair<String, List<Any?>>>()
        val s = session()
        val f = MediaSession::class.java.getDeclaredField("mBinder")
        f.isAccessible = true
        val original = f.get(s)
        val proxy = Proxy.newProxyInstance(f.type.classLoader, arrayOf(f.type)) { _, method, args ->
            calls += method.name to (args?.toList() ?: emptyList())
            try {
                method.invoke(original, *(args ?: emptyArray()))
            } catch (e: InvocationTargetException) {
                throw e.targetException
            }
        }
        f.set(s, proxy)
        return calls
    }

    private fun titles(calls: List<Pair<String, List<Any?>>>): List<String?> =
        calls.filter { it.first == "setMetadata" }
            .map { (_, args) -> (args.firstOrNull { it is MediaMetadata } as MediaMetadata?)?.getString(MediaMetadata.METADATA_KEY_TITLE) }

    private val expectedActions =
        PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE

    @Test
    fun `the token is the session's token`() {
        assertEquals(session().sessionToken, bridge.token)
    }

    @Test
    fun `the state follows the controller, with only play, pause and play-pause actions`() {
        controller.play()
        idle()
        assertNotNull(playbackState())
        assertEquals(PlaybackState.STATE_PLAYING, playbackState()!!.state)
        assertEquals(expectedActions, playbackState()!!.actions)
        controller.pause()
        idle()
        assertEquals(PlaybackState.STATE_PAUSED, playbackState()!!.state)
        assertEquals(expectedActions, playbackState()!!.actions)
    }

    @Test
    fun `metadata carries the type's label and follows a type change`() {
        val calls = recordBinderCalls()
        controller.setType(NoiseType.WHITE)
        idle()
        assertEquals("White noise", titles(calls).lastOrNull())
        controller.setType(NoiseType.BROWN)
        idle()
        assertEquals("Brown noise", titles(calls).lastOrNull())
    }

    @Test
    fun `onPause pauses the controller`() {
        controller.play()
        idle()
        callback().onPause()
        idle()
        assertFalse(controller.state.isPlaying)
    }

    @Test
    fun `onPlay calls startPlay, not the controller`() {
        callback().onPlay()
        idle()
        assertEquals(1, startPlays)
        assertFalse(controller.state.isPlaying)
        assertTrue("the controller didn't request focus", focus.requests.isEmpty())
    }

    @Test
    fun `a volume change doesn't update the session`() {
        controller.play()
        idle()
        val calls = recordBinderCalls()
        controller.setVolume(80)
        idle()
        assertTrue(calls.toString(), calls.none { it.first == "setMetadata" || it.first == "setPlaybackState" })
        // Sanity: the recorder sees a real update.
        controller.pause()
        idle()
        assertTrue(calls.toString(), calls.any { it.first == "setPlaybackState" })
    }

    @Test
    fun `playing activates the session`() {
        controller.play()
        idle()
        assertTrue(bridge.isActive)
        assertTrue(session().isActive)
    }

    @Test
    fun `dismissing the notification deactivates the session and the next play activates it`() {
        controller.play()
        controller.pause()
        idle()
        Playback.onNotificationDismissed()
        idle()
        assertFalse(bridge.isActive)
        assertFalse(session().isActive)
        controller.play()
        idle()
        assertTrue(bridge.isActive)
    }

    @Test
    fun `the dismiss receiver deactivates the session`() {
        controller.play()
        controller.pause()
        idle()
        NotificationDismissedReceiver().onReceive(app, Intent())
        idle()
        assertFalse(bridge.isActive)
    }

    @Test
    fun `deactivate deactivates`() {
        controller.play()
        idle()
        bridge.deactivate()
        assertFalse(bridge.isActive)
    }
}
