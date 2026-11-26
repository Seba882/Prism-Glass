package com.prismglass.launcher.settings

/** Accent colours as opaque ARGB ints. Pure Kotlin, so the colour math is unit-testable without Compose. */
object AccentPalette {
    const val VIOLET = 0xFF7041A6.toInt()
    const val DEFAULT = VIOLET
    val presets = listOf(
        VIOLET,
        0xFF1565C0.toInt(), // niebieski
        0xFF00838F.toInt(), // morski
        0xFF2E7D32.toInt(), // zielony
        0xFFE65100.toInt(), // pomarańczowy
        0xFFC62828.toInt(), // czerwony
        0xFFAD1457.toInt(), // różowy
        0xFF546E7A.toInt(), // grafitowy
    )
    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val BLACK = 0xFF000000.toInt()

    data class Scheme(val primary: Int, val background: Int, val surface: Int, val surfaceContainer: Int)

    fun opaque(color: Int) = color or BLACK

    fun mix(from: Int, to: Int, amount: Float): Int {
        val t = amount.coerceIn(0f, 1f)
        fun channel(shift: Int): Int {
            val a = from shr shift and 0xFF
            val b = to shr shift and 0xFF
            return (a + (b - a) * t + .5f).toInt().coerceIn(0, 255) shl shift
        }
        return BLACK or channel(16) or channel(8) or channel(0)
    }

    /** The default violet keeps the exact upstream Violet Glass colours. */
    fun light(accent: Int): Scheme = if (opaque(accent) == VIOLET)
        Scheme(VIOLET, 0xFFF9F5FF.toInt(), 0xFFFFFBFF.toInt(), 0xFFEEE5F7.toInt())
    else opaque(accent).let { Scheme(it, mix(WHITE, it, .04f), mix(WHITE, it, .01f), mix(WHITE, it, .12f)) }

    fun dark(accent: Int): Scheme = if (opaque(accent) == VIOLET)
        Scheme(0xFFD0B4FF.toInt(), 0xFF171121.toInt(), 0xFF211A2D.toInt(), 0xFF2C233B.toInt())
    else opaque(accent).let { val base = 0xFF101014.toInt()
        Scheme(mix(it, WHITE, .55f), mix(base, it, .10f), mix(base, it, .16f), mix(base, it, .24f)) }

    /** Tint for glass panels. Violet returns the upstream values. */
    fun glassTint(accent: Int, dark: Boolean, compact: Boolean): Int {
        val a = opaque(accent)
        if (a == VIOLET) return when {
            compact -> 0xFF8F63C5.toInt(); dark -> 0xFF4C3071.toInt(); else -> 0xFFE2CCFA.toInt()
        }
        return when {
            compact -> mix(a, WHITE, .2f); dark -> mix(BLACK, a, .55f); else -> mix(WHITE, a, .22f)
        }
    }

    /** Relative luminance (WCAG) used by tests to keep text readable. */
    fun luminance(color: Int): Double {
        fun lin(c: Int): Double { val s = c / 255.0; return if (s <= .03928) s / 12.92 else Math.pow((s + .055) / 1.055, 2.4) }
        return .2126 * lin(color shr 16 and 0xFF) + .7152 * lin(color shr 8 and 0xFF) + .0722 * lin(color and 0xFF)
    }
    fun contrast(a: Int, b: Int): Double {
        val (hi, lo) = luminance(a).let { la -> luminance(b).let { lb -> maxOf(la, lb) to minOf(la, lb) } }
        return (hi + .05) / (lo + .05)
    }
}
