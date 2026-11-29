package io.github.markotranda.whitenoise.playback

import io.github.markotranda.whitenoise.audio.NoiseType

/**
 * What the UI shows. [isPlaying] is the app's playing/paused state (F-0003): it switches at once
 * on play and pause, and is never derived from the level engine's state.
 */
data class PlayerState(
    val isPlaying: Boolean,
    val type: NoiseType,
    val volumePercent: Int,
    val longFadeIn: Boolean,
)

fun interface PlayerStateListener {
    fun onPlayerStateChanged(state: PlayerState)
}
