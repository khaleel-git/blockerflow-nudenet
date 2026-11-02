package eu.khaleel.blockerflow.vision

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoLikenessTest {

    private val size = 320 * 320

    @Test
    fun aBlankScreenIsNotWorthLookingAt() {
        assertFalse(PhotoLikeness.isWorthLooking(IntArray(size) { 0xFF101010.toInt() }))
    }

    @Test
    fun textOnAFlatBackgroundIsNotWorthLookingAt() {
        // Dark background, light text, one accent colour, some anti-aliasing greys: a chat list.
        val greys = intArrayOf(0xFF303030.toInt(), 0xFF707070.toInt(), 0xFFB0B0B0.toInt())
        val screen = IntArray(size) { i ->
            when {
                i % 9 == 0 -> 0xFFEEEEEE.toInt()
                i % 31 == 0 -> 0xFF5B5BEF.toInt()
                i % 17 == 0 -> greys[i % 3]
                else -> 0xFF121212.toInt()
            }
        }
        assertFalse(PhotoLikeness.isWorthLooking(screen))
    }

    @Test
    fun aPhotographIsWorthLookingAt() {
        // Smooth gradients in three channels, as a photo has: hundreds of colours in use.
        val photo = IntArray(size) { i ->
            val x = i % 320
            val y = i / 320
            (0xFF shl 24) or ((x * 255 / 319) shl 16) or ((y * 255 / 319) shl 8) or ((x + y) * 255 / 638)
        }
        assertTrue(PhotoLikeness.isWorthLooking(photo))
    }

    @Test
    fun aDarkPhotographIsStillWorthLookingAt() {
        // The same picture at a fifth of the brightness. The test is about variety, not light,
        // and certainly not about any particular skin tone.
        val dark = IntArray(size) { i ->
            val x = i % 320
            val y = i / 320
            (0xFF shl 24) or ((x * 110 / 319) shl 16) or ((y * 90 / 319) shl 8) or ((x + y) * 70 / 638)
        }
        assertTrue(PhotoLikeness.isWorthLooking(dark))
    }

    @Test
    fun aSmallPictureInsideAnInterfaceIsStillWorthLookingAt() {
        // A thumbnail filling a tenth of an otherwise flat screen.
        val screen = IntArray(size) { i ->
            val x = i % 320
            val y = i / 320
            if (x < 100 && y < 100) (0xFF shl 24) or ((x * 255 / 99) shl 16) or ((y * 255 / 99) shl 8) or 0x40
            else 0xFF121212.toInt()
        }
        assertTrue(PhotoLikeness.isWorthLooking(screen))
    }

    private fun grey(v: Int): Int { val c = v.coerceIn(0, 255); return (0xFF shl 24) or (c shl 16) or (c shl 8) or c }

    /** A black-and-white photo: smooth shading plus a little grain. Only 16 of 4096 colour buckets. */
    private fun bwPixel(x: Int, y: Int): Int = grey(40 + (x + y) * 170 / 638 + ((x * 7919 + y * 104729) % 7) - 3)

    @Test
    fun aBlackAndWhitePhotographIsWorthLookingAt() {
        // Device-found 2026-10-31: a greyscale portrait filling the screen was skipped as "flat",
        // because greys fill only 16 colour buckets. Explicit black-and-white pictures exist.
        val photo = IntArray(size) { i -> bwPixel(i % 320, i / 320) }
        assertTrue(PhotoLikeness.isWorthLooking(photo))
    }

    @Test
    fun aSmallBlackAndWhitePictureInsideAnInterfaceIsStillWorthLookingAt() {
        val screen = IntArray(size) { i ->
            val x = i % 320
            val y = i / 320
            if (x < 100 && y < 100) bwPixel(x, y) else 0xFFFFFFFF.toInt()
        }
        assertTrue(PhotoLikeness.isWorthLooking(screen))
    }

    @Test
    fun antiAliasedBlackTextOnWhiteIsNotWorthLookingAt() {
        // Glyph-like strokes with the 2-pixel grey ramps anti-aliasing gives, on a white page.
        val ramp = intArrayOf(255, 170, 70, 20, 20, 20, 70, 170)
        val screen = IntArray(size) { i ->
            val x = i % 320
            val y = i / 320
            if ((y / 12) % 2 == 0 && x % 23 < ramp.size && y % 12 in 2..9) grey(ramp[x % 23]) else grey(255)
        }
        assertFalse(PhotoLikeness.isWorthLooking(screen))
    }
}
