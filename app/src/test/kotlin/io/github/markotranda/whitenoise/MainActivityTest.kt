package io.github.markotranda.whitenoise

import android.content.pm.PackageManager
import android.graphics.Insets
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.FrameLayout
import io.github.markotranda.whitenoise.playback.Playback
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class MainActivityTest {
    private lateinit var activity: MainActivity

    // Playback is a process singleton: start and end each test without a controller (W-0012).
    @Before
    fun setUp() {
        Playback.reset()
        activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
    }

    @After
    fun tearDown() {
        Playback.reset()
    }

    private fun contentView(): View =
        activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)

    @Test
    fun contentViewIsRootFrameLayout() {
        val view = contentView()
        assertEquals(R.id.root, view.id)
        assertTrue(view is FrameLayout)
    }

    @Test
    fun rootBackgroundIsBackgroundColor() {
        val background = contentView().background
        assertTrue(background is ColorDrawable)
        assertEquals(activity.getColor(R.color.background), (background as ColorDrawable).color)
    }

    @Test
    fun backgroundColorIsDark() {
        assertTrue(hslLightness(activity.getColor(R.color.background)) <= 0.10f)
    }

    @Test
    fun accentColorIsNotTooLight() {
        assertTrue(hslLightness(activity.getColor(R.color.accent)) <= 0.75f)
    }

    @Test
    fun rootIsPaddedByLargerOfSystemBarsAndCutoutInsets() {
        val root = contentView()
        val insets = WindowInsets.Builder()
            .setInsets(WindowInsets.Type.systemBars(), Insets.of(0, 63, 0, 48))
            .setInsets(WindowInsets.Type.displayCutout(), Insets.of(0, 80, 0, 0))
            .build()

        root.dispatchApplyWindowInsets(insets)

        assertEquals(0, root.paddingLeft)
        assertEquals(80, root.paddingTop)
        assertEquals(0, root.paddingRight)
        assertEquals(48, root.paddingBottom)
    }

    @Test
    fun packageRequestsNoNetworkPermission() {
        // The full permission list is checked in playback/ManifestTest (NF-0003.3).
        val info = activity.packageManager
            .getPackageInfo(activity.packageName, PackageManager.GET_PERMISSIONS)
        val requested = info.requestedPermissions.orEmpty().toSet()
        assertTrue(requested.none { it == "android.permission.INTERNET" || it == "android.permission.ACCESS_NETWORK_STATE" })
    }

    @Test
    fun appLabelIsWhiteNoise() {
        assertEquals(
            "White Noise",
            activity.applicationInfo.loadLabel(activity.packageManager).toString(),
        )
    }

    @Test
    fun applicationIdIsWhiteNoisePackage() {
        assertEquals("io.github.markotranda.whitenoise", activity.packageName)
    }

    @Test
    fun applicationHasIcon() {
        assertNotEquals(0, activity.applicationInfo.icon)
    }
}
