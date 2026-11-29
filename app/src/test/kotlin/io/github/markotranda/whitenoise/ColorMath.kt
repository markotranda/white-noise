package io.github.markotranda.whitenoise

fun hslLightness(argb: Int): Float {
    val r = ((argb shr 16) and 0xFF) / 255f
    val g = ((argb shr 8) and 0xFF) / 255f
    val b = (argb and 0xFF) / 255f
    return (maxOf(r, g, b) + minOf(r, g, b)) / 2f
}
