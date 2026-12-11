package eu.khaleel.blockerflow.vision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Telegram's moving-video bar is 0.5; every other app keeps 0.6 (owner, 2026-12-11). */
class MovingExplicitTelegramTest {
    @Test fun `telegram videos scoring 0_5 to 0_6 now block`() {
        val rule = MovingExplicit()
        assertFalse(rule.add("org.telegram.messenger", 0.55f))
        assertFalse(rule.add("org.telegram.messenger", 0.52f))
        assertTrue(rule.add("org.telegram.messenger", 0.58f))
    }

    @Test fun `facebook teardown reels at 0_5 to 0_6 still do not block`() {
        val rule = MovingExplicit()
        repeat(8) { assertFalse(rule.add("com.facebook.katana", 0.55f)) }
    }

    @Test fun `bars per app`() {
        assertEquals(0.5f, MovingExplicit.floorFor("org.thunderdog.challegram"))
        assertEquals(0.6f, MovingExplicit.floorFor("com.reddit.frontpage"))
    }

    @Test fun `under 0_5 never counts in telegram`() {
        val rule = MovingExplicit()
        repeat(8) { assertFalse(rule.add("org.telegram.messenger", 0.49f)) }
    }
}
