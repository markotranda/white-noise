package io.github.markotranda.whitenoise.ui

import android.Manifest
import android.app.Application
import android.content.ComponentName
import android.content.pm.ActivityInfo
import android.content.res.ColorStateList
import android.graphics.drawable.ColorDrawable
import android.os.Looper
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import io.github.markotranda.whitenoise.MainActivity
import io.github.markotranda.whitenoise.R
import io.github.markotranda.whitenoise.audio.NoiseType
import io.github.markotranda.whitenoise.hslLightness
import io.github.markotranda.whitenoise.playback.FakeFocusPort
import io.github.markotranda.whitenoise.playback.FakeForeground
import io.github.markotranda.whitenoise.playback.FakeLoopRunner
import io.github.markotranda.whitenoise.playback.FakeSinkFactory
import io.github.markotranda.whitenoise.playback.FakeWakeLock
import io.github.markotranda.whitenoise.playback.Playback
import io.github.markotranda.whitenoise.playback.PlaybackController
import io.github.markotranda.whitenoise.settings.SettingsStore
import io.github.markotranda.whitenoise.settings.StoredNoiseType
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

/**
 * The main screen (S-0001) through MainActivity and the view IDs of activity_main.xml, on a
 * fake-port controller. Each test launches its own activity.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], qualifiers = "w411dp-h891dp-xxhdpi")
class MainScreenTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val focus = FakeFocusPort()
    private lateinit var controller: PlaybackController

    @Before
    fun setUp() {
        Playback.reset()
        controller = PlaybackController(
            NoiseType.PINK, 50, false,
            focus, FakeWakeLock(), FakeForeground(), FakeSinkFactory(), FakeLoopRunner(),
        )
        Playback.install(controller, null)
    }

    @After
    fun tearDown() {
        Playback.reset()
    }

    // --- Helpers ---

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun launchController(): ActivityController<MainActivity> =
        Robolectric.buildActivity(MainActivity::class.java).setup().also { idle() }

    private fun launch(): MainActivity = launchController().get()

    private fun MainActivity.content(): View =
        findViewById<ViewGroup>(android.R.id.content).getChildAt(0)

    private fun MainActivity.typeButton(type: NoiseType): RadioButton = findViewById(
        when (type) {
            NoiseType.WHITE -> R.id.type_white
            NoiseType.PINK -> R.id.type_pink
            NoiseType.BROWN -> R.id.type_brown
        },
    )

    private fun MainActivity.playPause(): ImageButton = findViewById(R.id.play_pause)
    private fun MainActivity.timer(): TextView = findViewById(R.id.timer)
    private fun MainActivity.volume(): SeekBar = findViewById(R.id.volume)
    private fun MainActivity.fadeIn(): Switch = findViewById(R.id.fade_in)

    /** The type buttons, the timer, the slider and the switch: every control but play/pause. */
    private fun MainActivity.otherControls(): List<Pair<String, View>> = listOf(
        "type_white" to typeButton(NoiseType.WHITE),
        "type_pink" to typeButton(NoiseType.PINK),
        "type_brown" to typeButton(NoiseType.BROWN),
        "timer" to timer(),
        "volume" to volume(),
        "fade_in" to fadeIn(),
    )

    /** A user move of the slider, as the platform reports it. */
    private fun MainActivity.dragVolumeTo(percent: Int) {
        val seekBar = volume()
        seekBar.progress = percent
        shadowOf(seekBar).onSeekBarChangeListener.onProgressChanged(seekBar, percent, true)
        idle()
    }

    private fun MainActivity.clickPlayPause() {
        playPause().performClick()
        idle()
    }

    private fun MainActivity.dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun isDescendant(view: View, ancestor: View): Boolean {
        var v: View? = view
        while (v != null) {
            if (v === ancestor) return true
            v = v.parent as? View
        }
        return false
    }

    private fun textViewsUnder(view: View): List<TextView> = when (view) {
        is TextView -> listOf(view)
        is ViewGroup -> (0 until view.childCount).flatMap { textViewsUnder(view.getChildAt(it)) }
        else -> emptyList()
    }

    private fun assertNotTooLight(what: String, colors: ColorStateList?) {
        assertNotNull("$what is not set", colors)
        for ((state, set) in STATES) {
            val color = colors!!.getColorForState(set, colors.defaultColor)
            val l = hslLightness(color)
            assertTrue("$what ($state) has lightness $l > 0.75", l <= 0.75f)
        }
    }

    /** Each text colour in each state, keyed by view ID name and state. */
    private fun MainActivity.textColorsByState(): Map<String, Int> {
        val views = otherControls().filter { it.second is TextView }
        return views.flatMap { (name, view) ->
            val colors = (view as TextView).textColors
            STATES.map { (state, set) -> "$name/$state" to colors.getColorForState(set, colors.defaultColor) }
        }.toMap()
    }

    private val playIcon get() = R.drawable.ic_play
    private val pauseIcon get() = R.drawable.ic_pause

    // --- S-0001.1: one screen, five controls ---

    @Test
    fun `all five controls are shown on the one content view`() {
        val activity = launch()
        val content = activity.content()
        val controls: List<Pair<String, View?>> = listOf(
            "type_picker" to activity.findViewById<RadioGroup>(R.id.type_picker),
            "play_pause" to activity.findViewById<ImageButton>(R.id.play_pause),
            "timer" to activity.findViewById<TextView>(R.id.timer),
            "volume" to activity.findViewById<SeekBar>(R.id.volume),
            "fade_in" to activity.findViewById<Switch>(R.id.fade_in),
        )
        for ((name, view) in controls) {
            assertNotNull("$name is missing", view)
            assertTrue("$name is not shown", view!!.isShown)
            assertTrue("$name is not on the content view", isDescendant(view, content))
        }
    }

    @Test
    fun `the type picker holds the three type buttons`() {
        val activity = launch()
        val picker = activity.findViewById<RadioGroup>(R.id.type_picker)
        for (type in NoiseType.entries) {
            val button = activity.typeButton(type)
            assertNotNull("button for $type is missing", button)
            assertTrue("button for $type is not shown", button.isShown)
            assertTrue("button for $type is not in the picker", isDescendant(button, picker))
        }
    }

    @Test
    fun `there is no action bar`() {
        assertNull(launch().actionBar)
    }

    // --- S-0001.2: colour lightness limits ---

    @Test
    fun `every colour resource is at most 0_75 lightness in every state`() {
        val fields = R.color::class.java.fields
        assertTrue("no colour resources found", fields.isNotEmpty())
        for (field in fields) {
            assertNotTooLight("@color/${field.name}", app.getColorStateList(field.getInt(null)))
        }
    }

    @Test
    fun `every text on screen is at most 0_75 lightness in every state`() {
        val activity = launch()
        val textViews = textViewsUnder(activity.content())
        val expected = NoiseType.entries.map { activity.typeButton(it) } + activity.timer() + activity.fadeIn()
        for (view in expected) {
            assertTrue("${view.javaClass.simpleName} is not on screen", textViews.any { it === view })
        }
        for (view in textViews) {
            val name = activity.resources.getResourceEntryNameOrNull(view.id) ?: view.javaClass.simpleName
            assertNotTooLight("text colour of $name", view.textColors)
        }
    }

    @Test
    fun `switch tints are set and at most 0_75 lightness`() {
        val fadeIn = launch().fadeIn()
        assertNotTooLight("fade_in thumb tint", fadeIn.thumbTintList)
        assertNotTooLight("fade_in track tint", fadeIn.trackTintList)
    }

    @Test
    fun `slider tints are set and at most 0_75 lightness`() {
        val volume = launch().volume()
        assertNotTooLight("volume progress tint", volume.progressTintList)
        assertNotTooLight("volume track tint", volume.progressBackgroundTintList)
        assertNotTooLight("volume thumb tint", volume.thumbTintList)
    }

    @Test
    fun `screen drawables have no hex colour literals`() {
        // The unit-test working directory is the app module.
        val dir = File("src/main/res/drawable")
        val files = dir.listFiles { f ->
            f.name.endsWith(".xml") && !f.name.startsWith("ic_launcher_") && f.name != "ic_notification.xml"
        }.orEmpty()
        assertTrue("no screen drawables found in ${dir.absolutePath}", files.any { it.name == "ic_play.xml" })
        val hex = Regex("\"\\s*#[0-9a-fA-F]{3,8}\\s*\"")
        for (file in files) {
            val match = hex.find(file.readText())
            assertNull("${file.name} has a colour literal ${match?.value}", match)
        }
    }

    // --- S-0001.4: dark under the light system theme ---

    @Test
    @Config(qualifiers = "+notnight")
    fun `root background is the background colour under the light theme`() {
        val activity = launch()
        val background = activity.content().background
        assertTrue("root background is not a ColorDrawable", background is ColorDrawable)
        assertEquals(activity.getColor(R.color.background), (background as ColorDrawable).color)
    }

    @Test
    @Config(qualifiers = "+notnight")
    fun `window background is the background colour under the light theme`() {
        val activity = launch()
        val value = TypedValue()
        assertTrue(activity.theme.resolveAttribute(android.R.attr.windowBackground, value, true))
        val color = if (value.type in TypedValue.TYPE_FIRST_COLOR_INT..TypedValue.TYPE_LAST_COLOR_INT) {
            value.data
        } else {
            (activity.getDrawable(value.resourceId) as ColorDrawable).color
        }
        assertEquals(activity.getColor(R.color.background), color)
    }

    @Test
    @Config(qualifiers = "+notnight")
    fun `text colours are the same under the light and night themes`() {
        val light = launchController()
        val lightColors = light.get().textColorsByState()
        light.pause().stop().destroy()

        RuntimeEnvironment.setQualifiers("+night")
        val nightColors = launch().textColorsByState()

        assertTrue(lightColors.isNotEmpty())
        assertEquals(nightColors, lightColors)
    }

    // --- S-0001.5: portrait ---

    @Test
    fun `main activity is locked to portrait`() {
        val info = app.packageManager.getActivityInfo(ComponentName(app, MainActivity::class.java), 0)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, info.screenOrientation)
    }

    // --- S-0001.7: sizes ---

    @Test
    fun `play button is at least 96 dp in both dimensions`() {
        val activity = launch()
        val play = activity.playPause()
        assertTrue("width ${play.width}px < 96 dp", play.width >= activity.dp(96))
        assertTrue("height ${play.height}px < 96 dp", play.height >= activity.dp(96))
    }

    @Test
    fun `play button has a larger area than every other control`() {
        val activity = launch()
        val play = activity.playPause()
        val playArea = play.width.toLong() * play.height
        for ((name, view) in activity.otherControls()) {
            val area = view.width.toLong() * view.height
            assertTrue("$name area $area >= play area $playArea", playArea > area)
        }
    }

    @Test
    fun `play button is taller than every other control`() {
        val activity = launch()
        val play = activity.playPause()
        for ((name, view) in activity.otherControls()) {
            assertTrue("$name height ${view.height} >= play height ${play.height}", play.height > view.height)
        }
    }

    @Test
    fun `other touch targets are at least 48 dp in both dimensions`() {
        val activity = launch()
        val min = activity.dp(48)
        for ((name, view) in activity.otherControls()) {
            assertTrue("$name width ${view.width}px < 48 dp", view.width >= min)
            assertTrue("$name height ${view.height}px < 48 dp", view.height >= min)
        }
    }

    // --- F-0007.1: the slider never reaches 0 ---

    @Test
    fun `slider runs from 1 to 100`() {
        val volume = launch().volume()
        assertEquals(1, volume.min)
        assertEquals(100, volume.max)
    }

    @Test
    fun `setting the slider to 0 leaves it at 1`() {
        val volume = launch().volume()
        volume.progress = 0
        assertEquals(1, volume.progress)
    }

    // --- NF-0007.1: content and state descriptions ---

    @Test
    fun `play button shows Play while paused`() {
        val play = launch().playPause()
        assertEquals("Play", play.contentDescription)
        assertEquals(playIcon, play.tag)
    }

    @Test
    fun `play button shows Pause after play`() {
        val activity = launch()
        activity.clickPlayPause()
        assertEquals("Pause", activity.playPause().contentDescription)
        assertEquals(pauseIcon, activity.playPause().tag)
    }

    @Test
    fun `type buttons are described by their full names`() {
        val activity = launch()
        assertEquals("White noise", activity.typeButton(NoiseType.WHITE).contentDescription)
        assertEquals("Pink noise", activity.typeButton(NoiseType.PINK).contentDescription)
        assertEquals("Brown noise", activity.typeButton(NoiseType.BROWN).contentDescription)
    }

    @Test
    fun `slider is described as Volume with its percent as state`() {
        val volume = launch().volume()
        assertEquals("Volume", volume.contentDescription)
        assertEquals("50 percent", volume.stateDescription)
        assertEquals(50, volume.progress)
    }

    @Test
    fun `slider state description follows a user change`() {
        val activity = launch()
        activity.dragVolumeTo(70)
        assertEquals("Volume", activity.volume().contentDescription)
        assertEquals("70 percent", activity.volume().stateDescription)
    }

    @Test
    fun `fade-in switch is described as One-minute fade-in`() {
        val fadeIn = launch().fadeIn()
        assertEquals("One-minute fade-in", fadeIn.contentDescription)
        assertFalse(fadeIn.isChecked)
    }

    @Test
    fun `timer shows Off and is not clickable`() {
        val timer = launch().timer()
        assertEquals("Off", timer.text.toString())
        assertEquals("Timer", timer.contentDescription)
        assertEquals("Off", timer.stateDescription)
        assertFalse(timer.isClickable)
    }

    @Test
    fun `exactly the controller's type is checked`() {
        val activity = launch()
        assertTrue(activity.typeButton(NoiseType.PINK).isChecked)
        assertFalse(activity.typeButton(NoiseType.WHITE).isChecked)
        assertFalse(activity.typeButton(NoiseType.BROWN).isChecked)
    }

    // --- F-0013.1 (UI part): saved settings show at start ---

    @Test
    fun `saved settings show at start`() {
        val store = SettingsStore(app)
        store.setNoiseType(StoredNoiseType.BROWN)
        store.setVolume(70)
        store.setLongFadeIn(true)
        Playback.reset() // the real controller, built from the saved settings

        val activity = launch()

        assertTrue(activity.typeButton(NoiseType.BROWN).isChecked)
        assertFalse(activity.typeButton(NoiseType.WHITE).isChecked)
        assertFalse(activity.typeButton(NoiseType.PINK).isChecked)
        assertEquals(70, activity.volume().progress)
        assertTrue(activity.fadeIn().isChecked)
    }

    // --- Saving each change ---

    @Test
    fun `picking a type updates the controller and saves it`() {
        val activity = launch()
        activity.typeButton(NoiseType.WHITE).performClick()
        idle()
        assertEquals(NoiseType.WHITE, controller.state.type)
        assertEquals(StoredNoiseType.WHITE, SettingsStore(app).load().noiseType)
    }

    @Test
    fun `moving the slider updates the controller and saves it`() {
        val activity = launch()
        activity.dragVolumeTo(70)
        assertEquals(70, controller.state.volumePercent)
        assertEquals(70, SettingsStore(app).load().volume)
    }

    @Test
    fun `toggling fade-in updates the controller and saves it`() {
        val activity = launch()
        activity.fadeIn().performClick()
        idle()
        assertTrue(controller.state.longFadeIn)
        assertTrue(SettingsStore(app).load().longFadeIn)
    }

    @Test
    fun `noise types map to stored types by name`() {
        for (type in NoiseType.entries) {
            val stored = with(Playback) { type.toStored() }
            assertEquals(type.name, stored.name)
            assertEquals(type, with(Playback) { stored.toNoiseType() })
        }
    }

    // --- F-0008.3 (logic part): opening while playing ---

    @Test
    fun `opening while playing shows the pause icon and the current type`() {
        controller.setType(NoiseType.BROWN)
        controller.play()

        val activity = launch()

        assertEquals(pauseIcon, activity.playPause().tag)
        assertEquals("Pause", activity.playPause().contentDescription)
        assertTrue(activity.typeButton(NoiseType.BROWN).isChecked)
    }

    // --- Live state ---

    @Test
    fun `pausing the controller from outside turns the button back to play`() {
        val activity = launch()
        activity.clickPlayPause()
        assertEquals(pauseIcon, activity.playPause().tag)

        controller.pause() // as from the notification
        idle()

        assertEquals(playIcon, activity.playPause().tag)
        assertEquals("Play", activity.playPause().contentDescription)
    }

    @Test
    fun `changes from outside show but are not saved by the screen`() {
        val activity = launch()

        controller.setType(NoiseType.BROWN)
        controller.setVolume(30)
        controller.setLongFadeIn(true)
        idle()

        assertTrue(activity.typeButton(NoiseType.BROWN).isChecked)
        assertEquals(30, activity.volume().progress)
        assertEquals("30 percent", activity.volume().stateDescription)
        assertTrue(activity.fadeIn().isChecked)
        // The render doesn't echo back into the controller or the store.
        val saved = SettingsStore(app).load()
        assertEquals(StoredNoiseType.PINK, saved.noiseType)
        assertEquals(50, saved.volume)
        assertFalse(saved.longFadeIn)
    }

    @Test
    fun `a pause while in the background shows when the screen comes back`() {
        val activityController = launchController()
        activityController.get().clickPlayPause()
        activityController.pause().stop()
        idle()

        controller.pause() // from the notification while the app is in the background
        idle()
        assertEquals(pauseIcon, activityController.get().playPause().tag) // not listening while stopped

        activityController.restart().resume()
        idle()
        assertEquals(playIcon, activityController.get().playPause().tag)
        assertEquals("Play", activityController.get().playPause().contentDescription)
    }

    @Test
    fun `a refused play leaves the button showing play`() {
        focus.grant = false
        val activity = launch()

        activity.clickPlayPause()

        assertFalse(controller.state.isPlaying)
        assertEquals(playIcon, activity.playPause().tag)
        assertEquals("Play", activity.playPause().contentDescription)
    }

    // --- Notification permission ---

    @Test
    fun `the first play requests the notification permission once playing`() {
        val activity = launch()

        activity.clickPlayPause()

        val request = shadowOf(activity).lastRequestedPermission
        assertNotNull("no permission request", request)
        assertTrue(request.requestedPermissions.contains(Manifest.permission.POST_NOTIFICATIONS))
        assertTrue("controller is not playing", controller.state.isPlaying)
    }

    @Test
    fun `a second play does not ask again`() {
        val activity = launch()
        activity.clickPlayPause()
        val first = shadowOf(activity).lastRequestedPermission
        assertNotNull(first)

        activity.clickPlayPause() // pause
        activity.clickPlayPause() // play again

        assertSame(first, shadowOf(activity).lastRequestedPermission)
    }

    @Test
    fun `a new activity does not ask again`() {
        val first = launchController()
        first.get().clickPlayPause()
        assertNotNull(shadowOf(first.get()).lastRequestedPermission)
        first.get().clickPlayPause() // pause
        first.pause().stop().destroy()

        val second = launch()
        second.clickPlayPause()

        assertTrue(controller.state.isPlaying)
        assertNull(shadowOf(second).lastRequestedPermission)
    }

    @Test
    fun `no request when the permission is already granted`() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val activity = launch()

        activity.clickPlayPause()

        assertTrue(controller.state.isPlaying)
        assertNull(shadowOf(activity).lastRequestedPermission)
    }

    @Test
    fun `no request when the play is refused`() {
        focus.grant = false
        val activity = launch()

        activity.clickPlayPause()

        assertFalse(controller.state.isPlaying)
        assertNull(shadowOf(activity).lastRequestedPermission)
    }

    private companion object {
        /** The states every colour is checked in (S-0001.2). An absent state means "not". */
        val STATES: List<Pair<String, IntArray>> = listOf(
            "checked" to intArrayOf(android.R.attr.state_enabled, android.R.attr.state_checked),
            "unchecked" to intArrayOf(android.R.attr.state_enabled),
            "pressed" to intArrayOf(android.R.attr.state_enabled, android.R.attr.state_pressed),
            "disabled" to intArrayOf(),
            "disabled checked" to intArrayOf(android.R.attr.state_checked),
        )
    }
}

private fun android.content.res.Resources.getResourceEntryNameOrNull(id: Int): String? =
    if (id == View.NO_ID) null else runCatching { getResourceEntryName(id) }.getOrNull()
