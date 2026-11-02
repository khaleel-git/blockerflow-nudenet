package eu.khaleel.blockerflow.vision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameRegionsTest {

    @Test
    fun withoutTilesOnlyTheWholeScreen() {
        assertEquals(listOf(Region(0, 0, 1080, 2400)), FrameRegions.forScreen(1080, 2400, tiles = false))
    }

    @Test
    fun aTallPhoneScreenGetsThreeSquaresCoveringItAll() {
        val regions = FrameRegions.forScreen(1080, 2400, tiles = true)
        assertEquals(Region(0, 0, 1080, 2400), regions.first())
        val squares = regions.drop(1)
        assertEquals(3, squares.size)
        assertTrue(squares.all { it.width == 1080 && it.height == 1080 && it.left == 0 })
        assertEquals(0, squares.first().top)
        assertEquals("the last square must reach the bottom edge", 2400, squares.last().top + 1080)
        // No gap between neighbours.
        squares.zipWithNext { a, b -> assertTrue(b.top <= a.top + a.height) }
    }

    @Test
    fun landscapeIsCutAlongItsWidth() {
        val squares = FrameRegions.forScreen(2400, 1080, tiles = true).drop(1)
        assertEquals(3, squares.size)
        assertTrue(squares.all { it.top == 0 && it.width == 1080 })
        assertEquals(2400, squares.last().left + 1080)
    }

    @Test
    fun aNearlySquareScreenIsLeftWhole() {
        assertEquals(1, FrameRegions.forScreen(1200, 1400, tiles = true).size)
    }

    @Test
    fun fineTilesAddAGridOfHalfWidthSquaresThatCoversTheScreen() {
        val regions = FrameRegions.forScreen(1080, 2400, tiles = true, fine = true)
        val grid = regions.drop(1 + 3)
        assertEquals(2 * 5, grid.size)
        assertTrue(grid.all { it.width == 540 && it.height == 540 })
        assertEquals("left column reaches the left edge", 0, grid.minOf { it.left })
        assertEquals("right column reaches the right edge", 1080, grid.maxOf { it.left + 540 })
        assertEquals(0, grid.minOf { it.top })
        assertEquals("last row reaches the bottom edge", 2400, grid.maxOf { it.top + 540 })
        assertTrue(grid.all { it.left >= 0 && it.top >= 0 && it.left + 540 <= 1080 && it.top + 540 <= 2400 })
    }

    @Test
    fun fineTilesInLandscapeAreCutAlongTheWidth() {
        val grid = FrameRegions.forScreen(2400, 1080, tiles = true, fine = true).drop(1 + 3)
        assertEquals(10, grid.size)
        assertEquals(2400, grid.maxOf { it.left + 540 })
        assertEquals(1080, grid.maxOf { it.top + 540 })
    }

    @Test
    fun fineTilesDoNothingOnANearlySquareScreen() {
        assertEquals(1, FrameRegions.forScreen(1200, 1400, tiles = true, fine = true).size)
    }
}
