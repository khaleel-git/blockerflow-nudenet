package eu.khaleel.blockerflow.vision

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RegionFingerprintTest {
    private val side = 320

    private fun gradient(seed: Int): IntArray = IntArray(side * side) { i ->
        val x = i % side
        val y = i / side
        val v = ((x * 3 + y * seed) / 4) and 0xFF
        (0xFF shl 24) or (v shl 16) or (v shl 8) or v
    }

    @Test fun identicalIsSame() {
        val a = gradient(1)
        assertTrue(RegionFingerprint.same(RegionFingerprint.of(a), RegionFingerprint.of(a.copyOf())))
    }

    @Test fun onePixelNoiseIsSame() {
        val a = gradient(1)
        val b = a.copyOf().also { it[side * 100 + 100] = 0xFFFFFFFF.toInt() }
        assertTrue(RegionFingerprint.same(RegionFingerprint.of(a), RegionFingerprint.of(b)))
    }

    @Test fun differentPictureIsNotSame() {
        val a = gradient(1)
        val b = IntArray(side * side) { i -> a[side * side - 1 - i] }     // turned upside down
        assertFalse(RegionFingerprint.same(RegionFingerprint.of(a), RegionFingerprint.of(b)))
    }
}
