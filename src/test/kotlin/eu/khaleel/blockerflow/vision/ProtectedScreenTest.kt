package eu.khaleel.blockerflow.vision

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtectedScreenTest {

    private val black = 0xFF000000.toInt()

    @Test
    fun aBlackScreenshotIsFlat() {
        // An incognito tab comes back black.
        assertTrue(ProtectedScreen.isOneFlatColour(IntArray(288) { black }))
    }

    @Test
    fun aDarkPageYouCanSeeIsNot() {
        // Dark mode with text: the text itself is a second colour.
        val page = IntArray(288) { if (it % 7 == 0) 0xFFDDDDDD.toInt() else 0xFF121212.toInt() }
        assertFalse(ProtectedScreen.isOneFlatColour(page))
    }

    @Test
    fun slightlyDifferentShadesOfTheSameColourStillCountAsFlat() {
        assertTrue(ProtectedScreen.isOneFlatColour(IntArray(288) { if (it % 2 == 0) 0xFF000000.toInt() else 0xFF050505.toInt() }))
    }

    @Test
    fun itTakesTwoLooksInARow() {
        val streak = WithheldStreak()
        assertFalse(streak.record("com.android.chrome", withheld = true))
        assertTrue(streak.record("com.android.chrome", withheld = true))
    }

    @Test
    fun aPageCaughtMidLoadDoesNotBlock() {
        val streak = WithheldStreak()
        assertFalse(streak.record("com.android.chrome", withheld = true))
        assertFalse(streak.record("com.android.chrome", withheld = false))
        assertFalse(streak.record("com.android.chrome", withheld = true))
        assertFalse("another app starts its own count", streak.record("com.whatsapp", withheld = true))
    }
}
