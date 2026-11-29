package io.github.markotranda.whitenoise.settings

/**
 * The noise type as stored in [SettingsStore] (D-0001 `noiseType`). Kept local to the settings
 * package: the audio engine has its own type, and the two are mapped where the app is wired up.
 */
enum class StoredNoiseType(val key: String) {
    WHITE("white"),
    PINK("pink"),
    BROWN("brown");

    companion object {
        /** The type stored as [key], or null for a missing or unknown key. */
        fun fromKey(key: String?): StoredNoiseType? = entries.firstOrNull { it.key == key }
    }
}
