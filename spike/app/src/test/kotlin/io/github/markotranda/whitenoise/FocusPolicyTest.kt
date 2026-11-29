package io.github.markotranda.whitenoise

import org.junit.Assert.assertEquals
import org.junit.Test

class FocusPolicyTest {
    @Test fun canDuckDucksToPointTwo() = assertEquals(FocusAction.Duck(0.2f), FocusPolicy.decide(-3))
    @Test fun transientLossPausesTransiently() = assertEquals(FocusAction.Pause(transient = true), FocusPolicy.decide(-2))
    @Test fun lossPausesForGood() = assertEquals(FocusAction.Pause(transient = false), FocusPolicy.decide(-1))
    @Test fun gainRestores() = assertEquals(FocusAction.Restore, FocusPolicy.decide(1))
    @Test fun unknownIsIgnored() = assertEquals(FocusAction.Ignore, FocusPolicy.decide(42))

    @Test fun names() {
        assertEquals("AUDIOFOCUS_GAIN", FocusPolicy.name(1))
        assertEquals("AUDIOFOCUS_LOSS", FocusPolicy.name(-1))
        assertEquals("AUDIOFOCUS_LOSS_TRANSIENT", FocusPolicy.name(-2))
        assertEquals("AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK", FocusPolicy.name(-3))
        assertEquals("UNKNOWN(42)", FocusPolicy.name(42))
    }
}
