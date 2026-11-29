package io.github.markotranda.whitenoise.ui

import android.app.Activity
import android.widget.ImageButton
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import io.github.markotranda.whitenoise.R
import io.github.markotranda.whitenoise.audio.NoiseType
import io.github.markotranda.whitenoise.playback.PlayerState

/**
 * The views of the main screen (S-0001), bound from `activity_main.xml`.
 *
 * [render] shows a [PlayerState] and touches a view only when its value changes, so a repeated
 * state redraws nothing (NF-0001.3). User actions go to the callbacks; changes made by [render]
 * itself never reach them.
 */
internal class MainScreen(
    activity: Activity,
    private val onTypePicked: (NoiseType) -> Unit,
    private val onPlayPausePressed: () -> Unit,
    private val onVolumeChanged: (Int) -> Unit,
    private val onLongFadeInChanged: (Boolean) -> Unit,
) {
    private val res = activity.resources
    private val typePicker: RadioGroup = activity.findViewById(R.id.type_picker)
    private val typeButtons: Map<NoiseType, RadioButton> = mapOf(
        NoiseType.WHITE to activity.findViewById(R.id.type_white),
        NoiseType.PINK to activity.findViewById(R.id.type_pink),
        NoiseType.BROWN to activity.findViewById(R.id.type_brown),
    )
    private val playPause: ImageButton = activity.findViewById(R.id.play_pause)
    private val timer: TextView = activity.findViewById(R.id.timer)
    private val volume: SeekBar = activity.findViewById(R.id.volume)
    private val fadeIn: Switch = activity.findViewById(R.id.fade_in)

    /** True while [render] changes views, so their listeners don't echo the change back. */
    private var rendering = false
    private var shownPlaying: Boolean? = null

    init {
        // Static until the timer arrives in M-0004; TalkBack reads "Timer, Off" (NF-0007.1).
        timer.stateDescription = res.getString(R.string.timer_off)

        typePicker.setOnCheckedChangeListener { _, checkedId ->
            if (rendering) return@setOnCheckedChangeListener
            val type = typeButtons.entries.firstOrNull { it.value.id == checkedId }?.key
            if (type != null) onTypePicked(type)
        }
        playPause.setOnClickListener { onPlayPausePressed() }
        volume.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                showVolumePercent(progress)
                if (!rendering && fromUser) onVolumeChanged(progress)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar) = Unit
        })
        fadeIn.setOnCheckedChangeListener { _, isChecked ->
            if (!rendering) onLongFadeInChanged(isChecked)
        }
    }

    fun render(state: PlayerState) {
        rendering = true
        try {
            renderPlaying(state.isPlaying)
            val checkedId = typeButtons.getValue(state.type).id
            if (typePicker.checkedRadioButtonId != checkedId) typePicker.check(checkedId)
            if (volume.progress != state.volumePercent) volume.progress = state.volumePercent
            showVolumePercent(volume.progress)
            if (fadeIn.isChecked != state.longFadeIn) fadeIn.isChecked = state.longFadeIn
        } finally {
            rendering = false
        }
    }

    /** "Volume, 50 percent" for TalkBack (NF-0007.1); compared apart from the progress itself. */
    private fun showVolumePercent(progress: Int) {
        val percent = res.getQuantityString(R.plurals.volume_percent, progress, progress)
        if (volume.stateDescription?.toString() != percent) volume.stateDescription = percent
    }

    private fun renderPlaying(playing: Boolean) {
        if (shownPlaying == playing) return
        shownPlaying = playing
        val icon = if (playing) R.drawable.ic_pause else R.drawable.ic_play
        playPause.setImageResource(icon)
        playPause.tag = icon
        playPause.contentDescription = res.getString(if (playing) R.string.action_pause else R.string.action_play)
    }
}
