package com.lechaka.airmouse

import org.junit.Assert.assertEquals
import org.junit.Test

class CursorCoordinateMapperTest {
    @Test
    fun mapsNormalizedCornersToOverlayBounds() {
        val mapper = CursorCoordinateMapper()
        assertEquals(CursorCoordinateMapper.Point(0f, 0f), mapper.mapNormalized(0f, 0f, 100, 200))
        assertEquals(CursorCoordinateMapper.Point(99f, 199f), mapper.mapNormalized(1f, 1f, 100, 200))
    }

    @Test
    fun clampsCoordinatesOutsideNormalizedRange() {
        val mapper = CursorCoordinateMapper()
        assertEquals(CursorCoordinateMapper.Point(0f, 199f), mapper.mapNormalized(-0.5f, 2f, 100, 200))
    }

    @Test
    fun smoothsMovementAndResetRemovesPreviousPosition() {
        val mapper = CursorCoordinateMapper(smoothingFactor = 0.5f)
        assertEquals(CursorCoordinateMapper.Point(0f, 0f), mapper.map(0f, 0f, 101, 101))
        assertEquals(CursorCoordinateMapper.Point(25f, 25f), mapper.map(0.5f, 0.5f, 101, 101))
        mapper.reset()
        assertEquals(CursorCoordinateMapper.Point(50f, 50f), mapper.map(0.5f, 0.5f, 101, 101))
    }
}
