package com.prismglass.launcher.ha

/** Only the edge next to the following launcher page can start a return swipe. */
internal fun isHaReturnEdge(x: Float, width: Int, density: Float, rightToLeft: Boolean = false): Boolean {
    if (width <= 0 || x < 0f || x > width) return false
    val edgeWidth = minOf(width / 4f, 48f * density)
    val distance = if (rightToLeft) x else width - x
    return distance <= edgeWidth
}
