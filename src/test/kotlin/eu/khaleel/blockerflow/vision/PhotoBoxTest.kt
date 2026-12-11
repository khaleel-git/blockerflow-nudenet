package eu.khaleel.blockerflow.vision

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * Report 2026-11-17/18 (Brave, sveegees.com, typing "Spinner"): a soft beige rounded icon tile
 * with an orange ring and dot was read as an exposed breast at 0.78 on every look. Its detection
 * box held 32 colours and 0.24 soft shading; boxes on real photos (faces, skin) held 0.43-0.80.
 * A large detection box that is flat interface does not count.
 */
class PhotoBoxTest {
    private val side = 320

    private fun tile(): IntArray {
        // A soft vertical gradient (beige), a ring of one orange and a dot: what the tile showed.
        val p = IntArray(side * side)
        for (y in 0 until side) for (x in 0 until side) {
            val shade = 240 - y / 40
            var c = (0xFF shl 24) or (shade shl 16) or ((shade - 6) shl 8) or (shade - 14)
            val dx = x - 160; val dy = y - 200; val r2 = dx * dx + dy * dy
            if (r2 in 900..1600) c = 0xFFFF8C00.toInt()
            if (r2 < 200) c = 0xFFFFC040.toInt()
            p[y * side + x] = c
        }
        return p
    }

    private fun photo(grey: Boolean = false): IntArray {
        val rnd = Random(7)
        return IntArray(side * side) { i ->
            val y = i / side; val x = i % side
            val base = 120 + (x + y) / 6 + rnd.nextInt(-9, 10)
            val r = base.coerceIn(0, 255)
            val g = (if (grey) base else base - 30 + rnd.nextInt(-6, 7)).coerceIn(0, 255)
            val b = (if (grey) base else base - 50 + rnd.nextInt(-6, 7)).coerceIn(0, 255)
            (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
    }

    @Test fun aLargeFlatBoxIsNotAPhoto() {
        assertFalse(PhotoLikeness.boxLooksLikePhoto(tile(), side, 149f, 224f, 171f, 183f))
    }

    @Test fun aLargeBoxOnAPhotoIsAPhoto() {
        assertTrue(PhotoLikeness.boxLooksLikePhoto(photo(), side, 160f, 160f, 170f, 180f))
    }

    @Test fun aBlackAndWhitePhotoStillCounts() {
        assertTrue(PhotoLikeness.boxLooksLikePhoto(photo(grey = true), side, 160f, 160f, 170f, 180f))
    }

    @Test fun smallBoxesAreNotJudged() {
        // A thumbnail in a chat: few pixels, so few colours, even on a real photo.
        assertTrue(PhotoLikeness.boxLooksLikePhoto(tile(), side, 149f, 224f, 40f, 40f))
    }

    @Test fun theBestBoxOfAClassIsRead() {
        // [1, 4 + 2 classes, 3 anchors]: anchor 1 has the best score for class 1.
        val out = floatArrayOf(
            10f, 20f, 30f,   // cx
            11f, 21f, 31f,   // cy
            12f, 22f, 32f,   // w
            13f, 23f, 33f,   // h
            0.1f, 0.2f, 0.3f,
            0.4f, 0.9f, 0.5f
        )
        assertArrayEquals(floatArrayOf(20f, 21f, 22f, 23f), OutputDecoder.bestBox(out, longArrayOf(1, 6, 3), 2, 1), 0f)
    }
}
