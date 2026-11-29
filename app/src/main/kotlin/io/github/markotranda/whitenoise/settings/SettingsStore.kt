package io.github.markotranda.whitenoise.settings

import android.content.Context
import android.content.SharedPreferences

/**
 * The remembered settings (D-0001, F-0013), in a private platform SharedPreferences file.
 *
 * Every setter writes its one value immediately. [load] checks each value on its own: a missing,
 * wrongly typed or out-of-range value becomes that field's default, and the others are kept.
 * The file is excluded from cloud backup by `allowBackup="false"` and the `sharedpref` exclusion
 * in `res/xml/data_extraction_rules.xml`.
 */
class SettingsStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    init {
        migrate()
    }

    fun load(): Settings {
        val all = prefs.all
        val defaults = Settings.DEFAULTS
        return Settings(
            noiseType = StoredNoiseType.fromKey(all[KEY_NOISE_TYPE] as? String) ?: defaults.noiseType,
            volume = (all[KEY_VOLUME] as? Int)?.takeIf(Settings::isValidVolume) ?: defaults.volume,
            timerMinutes = (all[KEY_TIMER_MINUTES] as? Int)?.takeIf(Settings::isValidTimerMinutes)
                ?: defaults.timerMinutes,
            longFadeIn = all[KEY_LONG_FADE_IN] as? Boolean ?: defaults.longFadeIn,
        )
    }

    fun setNoiseType(type: StoredNoiseType) {
        prefs.edit().putString(KEY_NOISE_TYPE, type.key).apply()
    }

    /** @throws IllegalArgumentException outside [Settings.VOLUME_RANGE]. */
    fun setVolume(volume: Int) {
        require(Settings.isValidVolume(volume)) { "volume must be in ${Settings.VOLUME_RANGE}, got $volume" }
        prefs.edit().putInt(KEY_VOLUME, volume).apply()
    }

    /** @throws IllegalArgumentException unless 0 (Off) or 1..[Settings.TIMER_MAX_MINUTES]. */
    fun setTimerMinutes(minutes: Int) {
        require(Settings.isValidTimerMinutes(minutes)) {
            "timerMinutes must be 0 or 1..${Settings.TIMER_MAX_MINUTES}, got $minutes"
        }
        prefs.edit().putInt(KEY_TIMER_MINUTES, minutes).apply()
    }

    fun setLongFadeIn(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_LONG_FADE_IN, enabled).apply()
    }

    /**
     * Brings the file up to [CURRENT_SCHEMA_VERSION], one step at a time. A missing version is a
     * fresh install or a file from before versioning. A newer version than this app knows is left
     * alone; [load] still reads whatever values are valid.
     */
    private fun migrate() {
        var version = prefs.all[KEY_SCHEMA_VERSION] as? Int ?: 0
        if (version >= CURRENT_SCHEMA_VERSION) return
        val editor = prefs.edit()
        while (version < CURRENT_SCHEMA_VERSION) {
            when (version) {
                // 0 -> 1: nothing to convert; version 1 only starts recording the version.
                0 -> Unit
                // Future steps go here: read old keys, write new ones through `editor`.
            }
            version++
        }
        editor.putInt(KEY_SCHEMA_VERSION, version).apply()
    }

    companion object {
        const val PREFS_NAME = "settings"
        const val CURRENT_SCHEMA_VERSION = 1
        const val KEY_SCHEMA_VERSION = "schemaVersion"
        const val KEY_NOISE_TYPE = "noiseType"
        const val KEY_VOLUME = "volume"
        const val KEY_TIMER_MINUTES = "timerMinutes"
        const val KEY_LONG_FADE_IN = "longFadeIn"
    }
}
