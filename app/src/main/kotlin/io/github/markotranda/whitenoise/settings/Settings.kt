package io.github.markotranda.whitenoise.settings

/** The four remembered values (D-0001). The defaults are the ones a fresh install shows (F-0013). */
data class Settings(
    val noiseType: StoredNoiseType = StoredNoiseType.PINK,
    val volume: Int = 50,
    val timerMinutes: Int = TIMER_OFF,
    val longFadeIn: Boolean = false,
) {
    companion object {
        val DEFAULTS = Settings()

        /** Set volume in percent; 0 is not allowed (F-0007). */
        val VOLUME_RANGE: IntRange = 1..100

        /** Timer Off. Any other valid value is 1..[TIMER_MAX_MINUTES] (F-0005). */
        const val TIMER_OFF: Int = 0
        const val TIMER_MAX_MINUTES: Int = 720

        fun isValidVolume(volume: Int): Boolean = volume in VOLUME_RANGE

        fun isValidTimerMinutes(minutes: Int): Boolean = minutes in TIMER_OFF..TIMER_MAX_MINUTES
    }
}
