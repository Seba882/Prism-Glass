package com.prismglass.launcher.settings

/** The NexoTV presets use their original swatches in dark mode. */
enum class ColorTheme(
    fillRgb: Int,
    highlightRgb: Int,
    backgroundRgb: Int,
    surfaceRgb: Int,
    containerRgb: Int,
    val alwaysDark: Boolean = false,
) {
    NIGHT_OWL(0x4ADE80, 0x86EFAC, 0x0B0F19, 0x151B2A, 0x1F2739),
    VAMPIRE(0x7E22CE, 0xE879F9, 0x282A36, 0x343746, 0x44475A),
    POLAR_BEAR(0x0E7490, 0x67E8F9, 0x2E3440, 0x3B4252, 0x4C566A),
    DEEP_SEA(0x2F6FE0, 0x5CD6FF, 0x06161F, 0x0D2530, 0x143546),
    WOODLAND(0x0A7F58, 0x4ADE80, 0x0C1510, 0x16241B, 0x203428),
    MIDNIGHT_SNACK(0x9A6414, 0xFFD166, 0x000000, 0x0B0C10, 0x15171E),
    SUNBURN(0xD93F46, 0xFFB454, 0x1A110C, 0x2A1B13, 0x3A2619),
    MATRIX(0x176B32, 0x70F597, 0x030806, 0x09140D, 0x112319, alwaysDark = true),
    GRAPHITE(0x45596A, 0xC1D1E0, 0x080A0D, 0x101419, 0x1B2129, alwaysDark = true),
    MIDNIGHT_INK(0x463899, 0xABA6FF, 0x080811, 0x100F1D, 0x19172B, alwaysDark = true);

    val fill = AccentPalette.opaque(fillRgb)
    val highlight = AccentPalette.opaque(highlightRgb)
    private val darkContainer = AccentPalette.opaque(containerRgb)
    private val darkTint = AccentPalette.mix(darkContainer, fill, .10f)
    private val dark = AccentPalette.Scheme(readableOn(highlight, darkTint), AccentPalette.opaque(backgroundRgb),
        AccentPalette.opaque(surfaceRgb), darkContainer)
    private val lightContainer = AccentPalette.mix(-1, fill, .14f)
    private val lightTint = AccentPalette.mix(lightContainer, fill, .06f)
    private val light = AccentPalette.Scheme(
        readableOn(fill, lightTint), AccentPalette.mix(-1, fill, .06f),
        AccentPalette.mix(-1, fill, .02f), lightContainer,
    )

    fun scheme(isDark: Boolean) = if (alwaysDark || isDark) dark else light

    fun glassTint(isDark: Boolean) = if (alwaysDark || isDark) darkTint else lightTint
}

internal fun contrastingInk(background: Int): Int =
    if (AccentPalette.contrast(-1, background) > AccentPalette.contrast(0xFF000000.toInt(), background)) -1 else 0xFF000000.toInt()

internal fun readableOn(color: Int, background: Int): Int {
    if (AccentPalette.contrast(color, background) >= 4.5) return color
    val ink = contrastingInk(background)
    for (step in 1..20) {
        val adjusted = AccentPalette.mix(color, ink, step / 20f)
        if (AccentPalette.contrast(adjusted, background) >= 4.5) return adjusted
    }
    return ink
}
