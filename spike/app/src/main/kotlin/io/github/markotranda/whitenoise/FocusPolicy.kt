package io.github.markotranda.whitenoise

sealed interface FocusAction {
    data class Duck(val gain: Float = FocusPolicy.DUCK_GAIN) : FocusAction
    data class Pause(val transient: Boolean) : FocusAction
    data object Restore : FocusAction
    data object Ignore : FocusAction
}

/**
 * The definition's I-0002 table as a pure function. Integer values of the AudioManager
 * constants, so it runs on the JVM.
 */
object FocusPolicy {
    const val DUCK_GAIN = 0.2f

    private const val GAIN = 1
    private const val LOSS = -1
    private const val LOSS_TRANSIENT = -2
    private const val LOSS_TRANSIENT_CAN_DUCK = -3

    fun decide(change: Int, inCall: Boolean): FocusAction = when (change) {
        LOSS_TRANSIENT_CAN_DUCK -> FocusAction.Duck(DUCK_GAIN)
        LOSS_TRANSIENT -> if (inCall) FocusAction.Pause(transient = true) else FocusAction.Duck(DUCK_GAIN)
        LOSS -> FocusAction.Pause(transient = false)
        GAIN -> FocusAction.Restore
        else -> FocusAction.Ignore
    }

    /** MODE_RINGTONE (1), MODE_IN_CALL (2), MODE_IN_COMMUNICATION (3), MODE_CALL_SCREENING (4). */
    fun isCallMode(mode: Int): Boolean = mode in 1..4

    fun name(change: Int): String = when (change) {
        GAIN -> "AUDIOFOCUS_GAIN"
        LOSS -> "AUDIOFOCUS_LOSS"
        LOSS_TRANSIENT -> "AUDIOFOCUS_LOSS_TRANSIENT"
        LOSS_TRANSIENT_CAN_DUCK -> "AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK"
        else -> "UNKNOWN($change)"
    }

    fun modeName(mode: Int): String = when (mode) {
        0 -> "MODE_NORMAL"
        1 -> "MODE_RINGTONE"
        2 -> "MODE_IN_CALL"
        3 -> "MODE_IN_COMMUNICATION"
        4 -> "MODE_CALL_SCREENING"
        5 -> "MODE_CALL_REDIRECT"
        6 -> "MODE_COMMUNICATION_REDIRECT"
        else -> "MODE($mode)"
    }
}
