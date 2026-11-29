package io.github.markotranda.whitenoise.settings

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class SettingsStoreTest {
    private val context: Application = RuntimeEnvironment.getApplication()

    private val prefs: SharedPreferences =
        context.getSharedPreferences(SettingsStore.PREFS_NAME, Context.MODE_PRIVATE)

    /** Writes raw values straight into the prefs file, bypassing the store. */
    private fun writeRaw(block: SharedPreferences.Editor.() -> Unit) {
        val editor = prefs.edit()
        editor.block()
        assertTrue(editor.commit())
    }

    /** Valid non-default values for all four fields: brown, 70, 90, true. */
    private fun writeNonDefaults() = writeRaw {
        putString(SettingsStore.KEY_NOISE_TYPE, "brown")
        putInt(SettingsStore.KEY_VOLUME, 70)
        putInt(SettingsStore.KEY_TIMER_MINUTES, 90)
        putBoolean(SettingsStore.KEY_LONG_FADE_IN, true)
    }

    private val nonDefaults = Settings(StoredNoiseType.BROWN, 70, 90, true)

    // --- Defaults (F-0013.2) ---

    @Test
    fun freshStoreLoadsDefaults() {
        val settings = SettingsStore(context).load()

        assertEquals(StoredNoiseType.PINK, settings.noiseType)
        assertEquals(50, settings.volume)
        assertEquals(Settings.TIMER_OFF, settings.timerMinutes)
        assertFalse(settings.longFadeIn)
        assertEquals(Settings.DEFAULTS, settings)
    }

    @Test
    fun freshStoreWritesSchemaVersionOne() {
        SettingsStore(context)

        assertEquals(1, SettingsStore.CURRENT_SCHEMA_VERSION)
        assertEquals(1, prefs.getInt(SettingsStore.KEY_SCHEMA_VERSION, -1))
    }

    @Test
    fun settingsConstantsMatchDefinition() {
        assertEquals(Settings(StoredNoiseType.PINK, 50, 0, false), Settings.DEFAULTS)
        assertEquals(Settings(), Settings.DEFAULTS)
        assertEquals(1..100, Settings.VOLUME_RANGE)
        assertEquals(0, Settings.TIMER_OFF)
        assertEquals(720, Settings.TIMER_MAX_MINUTES)
    }

    @Test
    fun settingsValidators() {
        assertFalse(Settings.isValidVolume(0))
        assertTrue(Settings.isValidVolume(1))
        assertTrue(Settings.isValidVolume(100))
        assertFalse(Settings.isValidVolume(101))

        assertFalse(Settings.isValidTimerMinutes(-1))
        assertTrue(Settings.isValidTimerMinutes(0))
        assertTrue(Settings.isValidTimerMinutes(1))
        assertTrue(Settings.isValidTimerMinutes(720))
        assertFalse(Settings.isValidTimerMinutes(721))
    }

    // --- Round trip (D-0001.1) ---

    @Test
    fun eachNoiseTypeRoundTrips() {
        val store = SettingsStore(context)
        for (type in StoredNoiseType.entries) {
            store.setNoiseType(type)
            assertEquals(type, store.load().noiseType)
        }
    }

    @Test
    fun noiseTypeKeys() {
        assertEquals("white", StoredNoiseType.WHITE.key)
        assertEquals("pink", StoredNoiseType.PINK.key)
        assertEquals("brown", StoredNoiseType.BROWN.key)
        assertEquals(3, StoredNoiseType.entries.size)
    }

    @Test
    fun noiseTypeFromKey() {
        for (type in StoredNoiseType.entries) {
            assertEquals(type, StoredNoiseType.fromKey(type.key))
        }
        assertNull(StoredNoiseType.fromKey("purple"))
        assertNull(StoredNoiseType.fromKey(""))
        assertNull(StoredNoiseType.fromKey(null))
    }

    @Test
    fun volumeRoundTripsIncludingBoundaries() {
        val store = SettingsStore(context)
        for (volume in listOf(1, 37, 100)) {
            store.setVolume(volume)
            assertEquals(volume, store.load().volume)
        }
    }

    @Test
    fun timerRoundTripsIncludingBoundaries() {
        val store = SettingsStore(context)
        for (minutes in listOf(1, 90, 720, 0)) {
            store.setTimerMinutes(minutes)
            assertEquals(minutes, store.load().timerMinutes)
        }
    }

    @Test
    fun longFadeInRoundTrips() {
        val store = SettingsStore(context)
        store.setLongFadeIn(true)
        assertTrue(store.load().longFadeIn)
        store.setLongFadeIn(false)
        assertFalse(store.load().longFadeIn)
    }

    @Test
    fun settersOnlyChangeTheirOwnField() {
        val store = SettingsStore(context)
        store.setVolume(80)
        assertEquals(Settings.DEFAULTS.copy(volume = 80), store.load())
        store.setTimerMinutes(30)
        assertEquals(Settings.DEFAULTS.copy(volume = 80, timerMinutes = 30), store.load())
    }

    @Test
    fun valuesAreStoredWithTheirTypesUnderTheirKeys() {
        val store = SettingsStore(context)
        store.setNoiseType(StoredNoiseType.WHITE)
        store.setVolume(42)
        store.setTimerMinutes(15)
        store.setLongFadeIn(true)

        val all = prefs.all
        assertEquals("white", all[SettingsStore.KEY_NOISE_TYPE])
        assertTrue(all[SettingsStore.KEY_NOISE_TYPE] is String)
        assertEquals(42, all[SettingsStore.KEY_VOLUME])
        assertTrue(all[SettingsStore.KEY_VOLUME] is Int)
        assertEquals(15, all[SettingsStore.KEY_TIMER_MINUTES])
        assertTrue(all[SettingsStore.KEY_TIMER_MINUTES] is Int)
        assertEquals(true, all[SettingsStore.KEY_LONG_FADE_IN])
        assertTrue(all[SettingsStore.KEY_LONG_FADE_IN] is Boolean)
        assertTrue(all[SettingsStore.KEY_SCHEMA_VERSION] is Int)
    }

    // --- Setter validation ---

    @Test
    fun setVolumeRejectsOutOfRange() {
        val store = SettingsStore(context)
        assertThrows(IllegalArgumentException::class.java) { store.setVolume(0) }
        assertThrows(IllegalArgumentException::class.java) { store.setVolume(101) }
        assertEquals(50, store.load().volume)
    }

    @Test
    fun setTimerMinutesRejectsOutOfRange() {
        val store = SettingsStore(context)
        assertThrows(IllegalArgumentException::class.java) { store.setTimerMinutes(-1) }
        assertThrows(IllegalArgumentException::class.java) { store.setTimerMinutes(721) }
        assertEquals(Settings.TIMER_OFF, store.load().timerMinutes)
    }

    // --- Persistence (F-0013.1) ---

    @Test
    fun newStoreInstanceReadsWhatWasWritten() {
        val writer = SettingsStore(context)
        writer.setNoiseType(StoredNoiseType.BROWN)
        writer.setVolume(70)
        writer.setTimerMinutes(90)
        writer.setLongFadeIn(true)

        val loaded = SettingsStore(context).load()

        assertEquals(StoredNoiseType.BROWN, loaded.noiseType)
        assertEquals(70, loaded.volume)
        assertEquals(90, loaded.timerMinutes)
        assertTrue(loaded.longFadeIn)
    }

    // --- Corruption (D-0001.2) ---

    @Test
    fun volumeOutOfRangeFallsBackToDefault() {
        writeNonDefaults()
        writeRaw { putInt(SettingsStore.KEY_VOLUME, 500) }

        assertEquals(nonDefaults.copy(volume = 50), SettingsStore(context).load())
    }

    @Test
    fun volumeOfWrongTypeFallsBackToDefault() {
        writeNonDefaults()
        writeRaw { putString(SettingsStore.KEY_VOLUME, "loud") }

        assertEquals(nonDefaults.copy(volume = 50), SettingsStore(context).load())
    }

    @Test
    fun timerAboveMaxFallsBackToDefault() {
        writeNonDefaults()
        writeRaw { putInt(SettingsStore.KEY_TIMER_MINUTES, 721) }

        assertEquals(nonDefaults.copy(timerMinutes = 0), SettingsStore(context).load())
    }

    @Test
    fun negativeTimerFallsBackToDefault() {
        writeNonDefaults()
        writeRaw { putInt(SettingsStore.KEY_TIMER_MINUTES, -5) }

        assertEquals(nonDefaults.copy(timerMinutes = 0), SettingsStore(context).load())
    }

    @Test
    fun unknownNoiseTypeFallsBackToDefault() {
        writeNonDefaults()
        writeRaw { putString(SettingsStore.KEY_NOISE_TYPE, "purple") }

        assertEquals(
            nonDefaults.copy(noiseType = StoredNoiseType.PINK),
            SettingsStore(context).load(),
        )
    }

    @Test
    fun noiseTypeOfWrongTypeFallsBackToDefault() {
        writeNonDefaults()
        writeRaw { putInt(SettingsStore.KEY_NOISE_TYPE, 2) }

        assertEquals(
            nonDefaults.copy(noiseType = StoredNoiseType.PINK),
            SettingsStore(context).load(),
        )
    }

    @Test
    fun longFadeInOfWrongTypeFallsBackToDefault() {
        writeNonDefaults()
        writeRaw { putString(SettingsStore.KEY_LONG_FADE_IN, "yes") }

        assertEquals(nonDefaults.copy(longFadeIn = false), SettingsStore(context).load())
    }

    // --- Schema version and migration ---

    @Test
    fun fileWithoutSchemaVersionKeepsValuesAndGetsVersionOne() {
        writeNonDefaults()
        assertFalse(prefs.contains(SettingsStore.KEY_SCHEMA_VERSION))

        val store = SettingsStore(context)

        assertEquals(1, prefs.getInt(SettingsStore.KEY_SCHEMA_VERSION, -1))
        assertEquals(nonDefaults, store.load())
    }

    @Test
    fun newerSchemaVersionIsKeptAndValidValuesStillLoad() {
        writeNonDefaults()
        writeRaw { putInt(SettingsStore.KEY_SCHEMA_VERSION, 99) }

        val store = SettingsStore(context)

        assertEquals(99, prefs.getInt(SettingsStore.KEY_SCHEMA_VERSION, -1))
        assertEquals(nonDefaults, store.load())
    }
}
