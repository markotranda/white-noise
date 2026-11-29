package io.github.markotranda.whitenoise

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FocusPolicyTest {
    @Test fun canDuckDucksEvenInCall() {
        assertEquals(FocusAction.Duck(0.2f), FocusPolicy.decide(-3, inCall = false))
        assertEquals(FocusAction.Duck(0.2f), FocusPolicy.decide(-3, inCall = true))
    }
    @Test fun transientLossOutsideCallDucks() = assertEquals(FocusAction.Duck(0.2f), FocusPolicy.decide(-2, inCall = false))
    @Test fun transientLossInCallPauses() = assertEquals(FocusAction.Pause(transient = true), FocusPolicy.decide(-2, inCall = true))
    @Test fun lossPausesForGood() {
        assertEquals(FocusAction.Pause(transient = false), FocusPolicy.decide(-1, inCall = false))
        assertEquals(FocusAction.Pause(transient = false), FocusPolicy.decide(-1, inCall = true))
    }
    @Test fun gainRestores() = assertEquals(FocusAction.Restore, FocusPolicy.decide(1, inCall = false))
    @Test fun unknownIsIgnored() = assertEquals(FocusAction.Ignore, FocusPolicy.decide(42, inCall = false))

    @Test fun callModes() {
        listOf(1, 2, 3, 4).forEach { assertTrue("mode $it", FocusPolicy.isCallMode(it)) }
        listOf(0, -1, 5).forEach { assertFalse("mode $it", FocusPolicy.isCallMode(it)) }
    }

    @Test fun names() {
        assertEquals("AUDIOFOCUS_GAIN", FocusPolicy.name(1))
        assertEquals("AUDIOFOCUS_LOSS", FocusPolicy.name(-1))
        assertEquals("AUDIOFOCUS_LOSS_TRANSIENT", FocusPolicy.name(-2))
        assertEquals("AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK", FocusPolicy.name(-3))
        assertEquals("UNKNOWN(42)", FocusPolicy.name(42))
    }
}
