package io.github.markotranda.whitenoise.playback

import android.app.Application
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAudioManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class AndroidAudioFocusTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val am: AudioManager = app.getSystemService(AudioManager::class.java)
    private val shadowAm: ShadowAudioManager = shadowOf(am)
    private val focus = AndroidAudioFocus(am, Handler(Looper.getMainLooper()))

    private class Recorder : FocusListener {
        var losses = 0
        var transient = 0
        var ducks = 0
        var gains = 0
        override fun onLoss() { losses++ }
        override fun onTransientLoss() { transient++ }
        override fun onDuck() { ducks++ }
        override fun onGain() { gains++ }
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun fire(request: ShadowAudioManager.AudioFocusRequest, change: Int) {
        assertNotNull("the request has a focus listener", request.listener)
        request.listener.onAudioFocusChange(change)
        idle()
    }

    @Test
    fun `the request is AUDIOFOCUS_GAIN for USAGE_MEDIA and pauses when ducked`() {
        shadowAm.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        focus.request(Recorder())
        val req = shadowAm.lastAudioFocusRequest.audioFocusRequest
        assertNotNull("requested with an AudioFocusRequest", req)
        assertEquals(AudioManager.AUDIOFOCUS_GAIN, req.focusGain)
        assertEquals(AudioAttributes.USAGE_MEDIA, req.audioAttributes.usage)
        assertTrue(req.willPauseWhenDucked())
    }

    @Test
    fun `granted is true`() {
        shadowAm.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        assertTrue(focus.request(Recorder()))
    }

    @Test
    fun `refused is false`() {
        shadowAm.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        assertFalse(focus.request(Recorder()))
    }

    @Test
    fun `AUDIOFOCUS_LOSS calls onLoss`() {
        shadowAm.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        val r = Recorder()
        assertTrue(focus.request(r))
        fire(shadowAm.lastAudioFocusRequest, AudioManager.AUDIOFOCUS_LOSS)
        assertEquals(1, r.losses)
    }

    @Test
    fun `transient losses don't call onLoss`() {
        shadowAm.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        val r = Recorder()
        assertTrue(focus.request(r))
        val req = shadowAm.lastAudioFocusRequest
        fire(req, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        fire(req, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)
        assertEquals(0, r.losses)
        // Still current: a real loss gets through.
        fire(req, AudioManager.AUDIOFOCUS_LOSS)
        assertEquals(1, r.losses)
    }

    @Test
    fun `abandon abandons the same request`() {
        shadowAm.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        focus.request(Recorder())
        val req = shadowAm.lastAudioFocusRequest.audioFocusRequest
        focus.abandon()
        assertSame(req, shadowAm.lastAbandonedAudioFocusRequest)
    }

    @Test
    fun `a loss for an abandoned request is dropped`() {
        shadowAm.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        val r = Recorder()
        assertTrue(focus.request(r))
        val req = shadowAm.lastAudioFocusRequest
        focus.abandon()
        fire(req, AudioManager.AUDIOFOCUS_LOSS)
        assertEquals(0, r.losses)
    }

    @Test
    fun `a loss posted before abandon but delivered after is dropped`() {
        shadowAm.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        val r = Recorder()
        assertTrue(focus.request(r))
        val req = shadowAm.lastAudioFocusRequest
        req.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS)
        focus.abandon()
        idle()
        assertEquals(0, r.losses)
    }
}
