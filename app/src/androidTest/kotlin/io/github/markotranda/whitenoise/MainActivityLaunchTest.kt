package io.github.markotranda.whitenoise

import android.graphics.drawable.ColorDrawable
import android.view.View
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainActivityLaunchTest {

    @Test
    fun launchesAndShowsScreen() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.moveToState(Lifecycle.State.RESUMED)
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()

            scenario.onActivity { activity ->
                val root = activity.findViewById<View>(R.id.root)
                assertNotNull(root)
                assertTrue("root is not shown", root.isShown)
                assertTrue("root has zero width", root.width > 0)
                assertTrue("root has zero height", root.height > 0)

                val background = root.background
                assertTrue("background is not a ColorDrawable", background is ColorDrawable)
                assertEquals(
                    activity.getColor(R.color.background),
                    (background as ColorDrawable).color,
                )
            }
        }
    }

    // Never presses play: that would start the foreground service and maybe the permission dialog.
    @Test
    fun showsTheFiveControls() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.moveToState(Lifecycle.State.RESUMED)
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()

            scenario.onActivity { activity ->
                val controls = mapOf(
                    "type_picker" to R.id.type_picker,
                    "play_pause" to R.id.play_pause,
                    "timer" to R.id.timer,
                    "volume" to R.id.volume,
                    "fade_in" to R.id.fade_in,
                )
                for ((name, id) in controls) {
                    val view = activity.findViewById<View>(id)
                    assertNotNull("$name is missing", view)
                    assertTrue("$name is not shown", view.isShown)
                }
            }
        }
    }

    @Test
    fun installedUnderAppId() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals("io.github.markotranda.whitenoise", context.packageName)
    }
}
