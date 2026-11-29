package io.github.markotranda.whitenoise

import org.junit.Assert.assertEquals
import org.junit.Test

class ColorMathTest {
    private val delta = 0.005f

    @Test
    fun blackHasLightnessZero() {
        assertEquals(0f, hslLightness(0xFF000000.toInt()), delta)
    }

    @Test
    fun whiteHasLightnessOne() {
        assertEquals(1f, hslLightness(0xFFFFFFFF.toInt()), delta)
    }

    @Test
    fun pureRedHasLightnessOneHalf() {
        assertEquals(0.5f, hslLightness(0xFFFF0000.toInt()), delta)
    }
}
