package com.lechaka.airmouse

/**
 * Maps normalized, already-oriented hand coordinates into the accessibility
 * overlay's coordinate space. Smoothing is deliberately separate from the
 * stateless mapping used for gesture paths.
 */
internal class CursorCoordinateMapper(
    private val smoothingFactor: Float = 0.35f
) {
    data class Point(val x: Float, val y: Float)

    private var previousX: Float? = null
    private var previousY: Float? = null

    init {
        require(smoothingFactor > 0f && smoothingFactor <= 1f) {
            "smoothingFactor must be in the interval (0, 1]"
        }
    }

    fun map(normalizedX: Float, normalizedY: Float, width: Int, height: Int): Point {
        val target = mapNormalized(normalizedX, normalizedY, width, height)
        val x = previousX?.let { it + smoothingFactor * (target.x - it) } ?: target.x
        val y = previousY?.let { it + smoothingFactor * (target.y - it) } ?: target.y
        previousX = x
        previousY = y
        return Point(x, y)
    }

    fun mapNormalized(normalizedX: Float, normalizedY: Float, width: Int, height: Int): Point {
        require(width > 0 && height > 0) { "Overlay dimensions must be positive" }
        val x = normalizedX.coerceIn(0f, 1f) * (width - 1).coerceAtLeast(0)
        val y = normalizedY.coerceIn(0f, 1f) * (height - 1).coerceAtLeast(0)
        return Point(x, y)
    }

    fun reset() {
        previousX = null
        previousY = null
    }
}
