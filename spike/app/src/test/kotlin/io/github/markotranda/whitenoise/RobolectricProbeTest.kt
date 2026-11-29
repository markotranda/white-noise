package io.github.markotranda.whitenoise

import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Probe: does Robolectric run at SDK 37, and can it drive audio focus? */
@RunWith(RobolectricTestRunner::class)
class RobolectricProbeTest {
    @Test @Config(sdk = [37])
    fun runsOnSdk37() {
        assertEquals(37, Build.VERSION.SDK_INT)
        Robolectric.buildActivity(MainActivity::class.java).setup()
        val am = RuntimeEnvironment.getApplication().getSystemService(AudioManager::class.java)
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setOnAudioFocusChangeListener { }.build()
        assertEquals(AudioManager.AUDIOFOCUS_REQUEST_GRANTED, am.requestAudioFocus(req))
        assertEquals(req, shadowOf(am).lastAudioFocusRequest.audioFocusRequest)
    }
}
