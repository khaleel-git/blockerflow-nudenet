package eu.khaleel.blockerflow.vision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WatcherCoreTest {
    private val n = NudeNetLabels.ALL.size
    private fun reply(genitals: Float = 0f, looked: Int = 4, flatMiddle: Boolean = false, fresh: Float = 0f) = VisionReply(
        FloatArray(n).also { it[NudeNetLabels.ALL.indexOf("FEMALE_GENITALIA_EXPOSED")] = genitals },
        looked, 4, 100L, flatMiddle, fresh
    )

    private fun looks(c: WatcherCore, app: String, vararg fresh: Float, startAt: Long = 0L) = fresh.mapIndexed { i, f ->
        val t = startAt + i * 2000L
        c.lookStarted(t)
        c.onReply(app, reply(genitals = f, fresh = f), app, t + 100)
    }

    /**
     * A video that the detector half-sees, look after look (2026-11-01: a Telegram adult channel's
     * video scored 0.5-0.74 and never reached the 0.75 bar, so it played on).
     */
    @Test fun aVideoHalfSeenOnThreeOfEightMovingLooksBlocks() {
        // The upper part of that video's 0.5 to 0.74 range: readings under 0.6 no longer count (2026-11-05).
        val out = looks(WatcherCore(), "a", 0.62f, 0f, 0.68f, 0f, 0f, 0.71f)
        assertTrue(out.dropLast(1).all { it == WatcherCore.Outcome.None })
        assertTrue(out.last() is WatcherCore.Outcome.Block)
    }

    @Test fun aStillPictureHalfSeenNeverBlocks() {
        // Michelangelo's David scored 0.53 on the Mac. Held on screen it is new only on the first look.
        val c = WatcherCore()
        val out = (0 until 40).map { i ->
            c.lookStarted(i * 2000L)
            c.onReply("a", reply(genitals = 0.53f, fresh = if (i == 0) 0.53f else 0f), "a", i * 2000L + 100)
        }
        assertTrue(out.all { it == WatcherCore.Outcome.None })
    }

    @Test fun movingHitsFarApartDoNotAddUp() {
        val clean = FloatArray(7)
        val out = looks(WatcherCore(), "a", 0.6f, *clean, 0.6f, *clean, 0.6f)
        assertTrue(out.all { it == WatcherCore.Outcome.None })
    }

    @Test fun movingHitsBelowHalfDoNotCount() {
        val out = looks(WatcherCore(), "a", 0.45f, 0.48f, 0.49f, 0.45f)
        assertTrue(out.all { it == WatcherCore.Outcome.None })
    }

    @Test fun scrollingAPageIsNotAPlayingVideo() {
        // Device, 2026-11-01: scrolling the Wikipedia page on Michelangelo's David gave 2 of the 3
        // hits (0.65): every region is new after a scroll. A video moves without being scrolled.
        val c = WatcherCore()
        val out = (0 until 8).map { i ->
            c.lookStarted(i * 2000L)
            c.onReply("a", reply(genitals = 0.65f, fresh = 0.65f), "a", i * 2000L + 100, scrolled = true)
        }
        assertTrue(out.all { it == WatcherCore.Outcome.None })
    }

    /**
     * Device, 2026-11-01: a still explicit photo in a Telegram channel scored 0.77 once, then 0.68
     * on every look, and stayed on screen. After a counted look, the next needs [AdultScoring.FOLLOW_UP_FLOOR].
     */
    @Test fun aSureLookThenAHalfSureOneBlocks() {
        val c = WatcherCore()
        c.lookStarted(0L)
        assertEquals(WatcherCore.Outcome.None, c.onReply("a", reply(genitals = 0.77f), "a", 100L))
        c.lookStarted(2000L)
        assertTrue(c.onReply("a", reply(genitals = 0.68f), "a", 2100L) is WatcherCore.Outcome.Block)
    }

    @Test fun halfSureLooksAloneNeverBlock() {
        // No look reached the counting bar first: an ordinary picture misread at 0.68 stays allowed.
        val c = WatcherCore()
        val out = (0 until 40).map { i -> c.lookStarted(i * 2000L); c.onReply("a", reply(genitals = 0.68f), "a", i * 2000L + 100) }
        assertTrue(out.all { it == WatcherCore.Outcome.None })
    }

    @Test fun theLowerBarIsForTheSameAppOnly() {
        val c = WatcherCore()
        c.lookStarted(0L)
        c.onReply("a", reply(genitals = 0.77f), "a", 100L)
        c.lookStarted(2000L)
        assertEquals(WatcherCore.Outcome.None, c.onReply("b", reply(genitals = 0.68f), "b", 2100L))
        c.lookStarted(4000L)
        assertEquals(WatcherCore.Outcome.None, c.onReply("b", reply(genitals = 0.68f), "b", 4100L))
    }

    @Test fun movingHitsAreCountedPerApp() {
        val c = WatcherCore()
        looks(c, "a", 0.6f, 0.6f)
        assertTrue(looks(c, "b", 0.6f, startAt = 10_000L).all { it == WatcherCore.Outcome.None })
    }


    @Test fun oneLookAtATime() {
        val c = WatcherCore()
        assertTrue(c.mayLook(0L))
        c.lookStarted(0L)
        assertFalse(c.mayLook(1000L))
        c.onReply("a", reply(), "a", 1100L)
        assertTrue(c.mayLook(1200L))
    }

    @Test fun stuckLookIsAbandoned() {
        val c = WatcherCore()
        c.lookStarted(0L)
        assertFalse(c.mayLook(WatcherCore.STUCK_AFTER_MS - 1))
        assertTrue(c.mayLook(WatcherCore.STUCK_AFTER_MS + 1))
    }

    @Test fun refusedScreenshotFreesTheNextLook() {
        val c = WatcherCore()
        c.lookStarted(0L)
        c.lookFailed()
        assertTrue(c.mayLook(10L))
    }

    @Test fun explicitLookBlocks() {
        val c = WatcherCore()
        c.lookStarted(0L)
        val out = c.onReply("a", reply(genitals = 0.9f), "a", 100L)
        assertTrue(out is WatcherCore.Outcome.Block)
        assertEquals("FEMALE_GENITALIA_EXPOSED", (out as WatcherCore.Outcome.Block).label)
    }

    @Test fun verdictForAppNoLongerInFrontIsDropped() {
        val c = WatcherCore()
        c.lookStarted(0L)
        assertEquals(WatcherCore.Outcome.None, c.onReply("a", reply(genitals = 0.9f), "b", 100L))
        // and nothing seen in "a" carries over
        c.lookStarted(200L)
        assertEquals(WatcherCore.Outcome.None, c.onReply("b", reply(genitals = 0.8f), "b", 300L))
    }

    @Test fun blockResetsEvidenceAndPausesTwoSeconds() {
        val c = WatcherCore()
        c.lookStarted(0L)
        c.onReply("a", reply(genitals = 0.9f), "a", 100L)
        assertFalse(c.mayLook(100L + WatcherCore.PAUSE_AFTER_BLOCK_MS - 1))
        assertTrue(c.mayLook(100L + WatcherCore.PAUSE_AFTER_BLOCK_MS))
        assertEquals(0f, c.evidenceLevel, 0f)
    }

    @Test fun noReplyChangesNothing() {
        val c = WatcherCore()
        c.lookStarted(0L)
        c.onReply("a", reply(genitals = 0.8f), "a", 100L)
        c.lookStarted(200L)
        assertEquals(WatcherCore.Outcome.None, c.onReply("a", null, "a", 300L))
        c.lookStarted(400L)
        assertTrue(c.onReply("a", reply(genitals = 0.8f), "a", 500L) is WatcherCore.Outcome.Block)
    }

    @Test fun paceFollowsWhatWasSeen() {
        val c = WatcherCore()
        c.lookStarted(0L); c.onReply("a", reply(genitals = 0.8f), "a", 1L)
        assertEquals(LookPolicy.CONFIRM_MS, c.nextDelayMs())
        repeat(4) { c.lookStarted(0L); c.onReply("a", reply(looked = 0), "a", 1L) }
        assertEquals(LookPolicy.QUIET_MS, c.nextDelayMs())
    }

    @Test fun withheldOnlyReportedAfterTwoLooks() {
        val c = WatcherCore()
        assertFalse(c.withheldSeen("a", true, "a"))
        assertTrue(c.withheldSeen("a", true, "a"))
        assertFalse(c.withheldSeen("a", true, "b"))
    }

    @Test fun flatScreenWithoutPicturesMayBeWithheld() {
        assertTrue(WatcherCore.mightBeWithheld(reply(looked = 0, flatMiddle = true)))
        assertFalse(WatcherCore.mightBeWithheld(reply(looked = 2, flatMiddle = true)))
        assertFalse(WatcherCore.mightBeWithheld(reply(looked = 0, flatMiddle = false)))
    }

    @Test fun unknownForegroundKeepsTheEvidence() {
        // rootInActiveWindow is null for a moment during window changes (HyperOS): that is not
        // "the user left", so what was seen is kept, but nothing is blocked on that reply.
        val c = WatcherCore()
        c.lookStarted(0L)
        assertEquals(WatcherCore.Outcome.None, c.onReply("a", reply(genitals = 0.8f), "a", 100L))
        c.lookStarted(200L)
        assertEquals(WatcherCore.Outcome.None, c.onReply("a", reply(genitals = 0.8f), null, 300L))
        c.lookStarted(400L)
        assertTrue(c.onReply("a", reply(genitals = 0.8f), "a", 500L) is WatcherCore.Outcome.Block)
    }

    /** Owner's Xiaomi, 2026-12-01: a nude at 0.81 held in the gallery was never blocked. */
    @Test fun aNudeHeldInAGalleryIsBlockedOnTheThirdLook() {
        val c = WatcherCore()
        val app = "com.miui.gallery"
        assertEquals(WatcherCore.Outcome.None, c.onReply(app, reply(genitals = 0.81f), app, 0L, gallery = true))
        assertEquals(WatcherCore.Outcome.None, c.onReply(app, reply(genitals = 0.81f), app, 2000L, gallery = true))
        assertTrue(c.onReply(app, reply(genitals = 0.81f), app, 4000L, gallery = true) is WatcherCore.Outcome.Block)
    }

    @Test fun scrollingOrAWeakPictureDoesNotAddUpInAGallery() {
        val c = WatcherCore()
        val app = "com.miui.gallery"
        assertEquals(WatcherCore.Outcome.None, c.onReply(app, reply(genitals = 0.81f), app, 0L, gallery = true))
        assertEquals(WatcherCore.Outcome.None, c.onReply(app, reply(genitals = 0.81f), app, 2000L, scrolled = true, gallery = true))
        assertEquals(WatcherCore.Outcome.None, c.onReply(app, reply(genitals = 0.81f), app, 4000L, gallery = true))
        for (t in 0..9) assertEquals(WatcherCore.Outcome.None, c.onReply(app, reply(genitals = 0.55f), app, 10_000L + t * 2000L, gallery = true))
    }

    /** Xiaomi 2026-12-01: a WhatsApp photo held on screen at 0.64 on every look was never blocked (female or anus since 2026-12-09). */
    @Test fun aWeakerNudeHeldTwiceAsLongIsBlockedOnTheSixthLook() {
        val c = WatcherCore()
        val app = "com.whatsapp"
        for (t in 0..4) assertEquals(WatcherCore.Outcome.None, c.onReply(app, reply(genitals = 0.64f), app, t * 2000L, gallery = true))
        assertTrue(c.onReply(app, reply(genitals = 0.64f), app, 10_000L, gallery = true) is WatcherCore.Outcome.Block)
    }

    @Test fun aWeakerNudeScrolledPastIsNotBlocked() {
        val c = WatcherCore()
        val app = "com.whatsapp"
        for (t in 0..9) assertEquals(WatcherCore.Outcome.None, c.onReply(app, reply(genitals = 0.64f), app, t * 2000L, scrolled = t == 3 || t == 8, gallery = true))
    }

    private fun male(score: Float) = VisionReply(FloatArray(n).also { it[NudeNetLabels.ALL.indexOf("MALE_GENITALIA_EXPOSED")] = score }, 4, 4, 100L, false, 0f)

    // Reports 3-7 Dec (kurorai2704, 3 reports): hand photos in Google Messages blocked, then Messages locked.
    // Measured 2026-12-09: 4 of 69 Wikimedia hand photos, zoomed in, read as male genitals 0.61-0.77 and nothing else.
    @Test fun aHandReadAsMaleGenitalsHeldOnScreenInAChatIsNotBlocked() {
        val c = WatcherCore()
        val app = "com.google.android.apps.messaging"
        for (t in 0..19) assertEquals(WatcherCore.Outcome.None, c.onReply(app, male(0.77f), app, t * 2000L, gallery = true))
    }

    @Test fun maleGenitalsStillBlockAtTheHigherBarOnThreeLooks() {
        val c = WatcherCore()
        val app = "com.whatsapp"
        assertEquals(WatcherCore.Outcome.None, c.onReply(app, male(0.78f), app, 0L, gallery = true))
        assertEquals(WatcherCore.Outcome.None, c.onReply(app, male(0.78f), app, 2000L, gallery = true))
        assertTrue(c.onReply(app, male(0.78f), app, 4000L, gallery = true) is WatcherCore.Outcome.Block)
    }
}
