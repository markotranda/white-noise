package io.github.markotranda.whitenoise.playback

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The merged manifest (NF-0003.3). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class ManifestTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val pm: PackageManager = app.packageManager

    @Test
    fun `the requested permissions are exactly the four playback needs`() {
        val info = pm.getPackageInfo(app.packageName, PackageManager.GET_PERMISSIONS)
        val requested = info.requestedPermissions?.toList().orEmpty()
        assertEquals(
            setOf(
                Manifest.permission.FOREGROUND_SERVICE,
                Manifest.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK,
                Manifest.permission.POST_NOTIFICATIONS,
                Manifest.permission.WAKE_LOCK,
            ),
            requested.toSet(),
        )
        assertEquals(requested.toString(), 4, requested.size)
    }

    @Test
    fun `PlaybackService is declared, not exported, of type mediaPlayback`() {
        val info = pm.getPackageInfo(app.packageName, PackageManager.GET_SERVICES)
        val service = info.services?.singleOrNull { it.name == PlaybackService::class.java.name }
        assertNotNull("PlaybackService declared", service)
        assertFalse(service!!.exported)
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK, service.foregroundServiceType)
    }

    @Test
    fun `NotificationDismissedReceiver is declared and not exported`() {
        val info = pm.getPackageInfo(app.packageName, PackageManager.GET_RECEIVERS)
        val receiver = info.receivers?.singleOrNull { it.name == NotificationDismissedReceiver::class.java.name }
        assertNotNull("NotificationDismissedReceiver declared", receiver)
        assertFalse(receiver!!.exported)
    }
}
