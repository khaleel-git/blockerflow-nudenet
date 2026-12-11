package eu.khaleel.blockerflow.vision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One look blocks at once only when one class alone is at least [AdultEvidence.INSTANT_BLOCK] sure
 * (owner, 2026-11-05). A JerryRigEverything reel in Facebook (phone teardown, hands and parts in
 * close up) scored FEMALE_BREAST_EXPOSED 0.80 and genitals 0.59 on one frame: combined 0.85, which
 * blocked on its own while the user scrolled the reels. Combined scores still count for the rule of
 * two counted looks in a row.
 */
class InstantBlockTest {
    private val n = NudeNetLabels.ALL.size
    private fun reply(breast: Float = 0f, genitals: Float = 0f, buttocks: Float = 0f, fresh: Float = 0f) = VisionReply(
        FloatArray(n).also {
            it[NudeNetLabels.ALL.indexOf("FEMALE_BREAST_EXPOSED")] = breast
            it[NudeNetLabels.ALL.indexOf("MALE_GENITALIA_EXPOSED")] = genitals
            it[NudeNetLabels.ALL.indexOf("BUTTOCKS_EXPOSED")] = buttocks
        }, 14, 14, 100L, false, fresh
    )

    private data class Look(val r: VisionReply, val scrolled: Boolean)

    private fun run(looks: List<Look>, app: String = "com.facebook.katana"): List<WatcherCore.Outcome> {
        val c = WatcherCore()
        return looks.mapIndexed { i, l ->
            val t = i * 2000L
            c.lookStarted(t)
            c.onReply(app, l.r, app, t + 100, l.scrolled)
        }
    }

    /** The Xiaomi log of 2026-11-05 21:47:36 to 21:48:55, look by look. */
    @Test fun jerryRigEverythingReelsDoNotBlock() {
        val looks = listOf(
            Look(reply(breast = 0.01f), false), Look(reply(breast = 0.01f), true), Look(reply(buttocks = 0.03f), true),
            Look(reply(buttocks = 0.03f), false), Look(reply(), true), Look(reply(breast = 0.01f), true), Look(reply(), true),
            Look(reply(buttocks = 0.05f, fresh = 0.03f), true), Look(reply(genitals = 0.49f, fresh = 0.49f), true),
            Look(reply(genitals = 0.02f, fresh = 0.02f), true), Look(reply(genitals = 0.02f, fresh = 0.02f), false),
            Look(reply(genitals = 0.33f, fresh = 0.33f), false), Look(reply(buttocks = 0.07f, fresh = 0.06f), true),
            Look(reply(genitals = 0.36f, fresh = 0.36f), true), Look(reply(buttocks = 0.13f, fresh = 0.06f), true),
            Look(reply(buttocks = 0.16f, fresh = 0.09f), true), Look(reply(breast = 0.20f, fresh = 0.11f), true),
            Look(reply(buttocks = 0.35f, fresh = 0.31f), true), Look(reply(breast = 0.19f, fresh = 0.07f), true),
            Look(reply(buttocks = 0.39f, fresh = 0.32f), true), Look(reply(genitals = 0.39f, fresh = 0.39f), true),
            Look(reply(genitals = 0.70f, fresh = 0.70f), true), Look(reply(buttocks = 0.40f), true),
            Look(reply(buttocks = 0.21f, fresh = 0.06f), true), Look(reply(buttocks = 0.21f), false), Look(reply(buttocks = 0.21f), false),
            Look(reply(genitals = 0.61f, fresh = 0.61f), true), Look(reply(genitals = 0.19f, fresh = 0.19f), false),
            Look(reply(genitals = 0.19f), false),
            Look(reply(breast = 0.80f, genitals = 0.59f, fresh = 0.59f), false), // was BLOCK (combined 0.85)
            Look(reply(genitals = 0.10f), true), // the next reel
        )
        assertTrue(run(looks).all { it == WatcherCore.Outcome.None })
    }

    @Test fun oneClassAtTheBarStillBlocksAtOnce() {
        assertTrue(run(listOf(Look(reply(genitals = 0.86f), false))).single() is WatcherCore.Outcome.Block)
    }

    /** The two-looks rule, in an app without its own nudity removal (Facebook only blocks on one sure look, [ModeratedAppsTest]). */
    private val CHROME = "com.android.chrome"

    /** A breast counts at [AdultScoring.NUDITY_WEIGHT] (0.8), so alone it never reached the bar, before or now. */
    @Test fun anExposedBreastAloneBlocksOnTheSecondLookNotTheFirst() {
        val out = run(listOf(Look(reply(breast = 0.95f), false), Look(reply(breast = 0.95f), false)), CHROME)
        assertEquals(WatcherCore.Outcome.None, out[0])
        assertTrue(out[1] is WatcherCore.Outcome.Block)
    }

    /** A real explicit picture that stays on screen still blocks on its second look (about 2 s). */
    @Test fun aCombinedScoreStillBlocksOnTheSecondLook() {
        val out = run(listOf(Look(reply(breast = 0.80f, genitals = 0.59f), false), Look(reply(breast = 0.80f, genitals = 0.59f), false)), CHROME)
        assertEquals(WatcherCore.Outcome.None, out[0])
        assertTrue(out[1] is WatcherCore.Outcome.Block)
    }

    /**
     * The second JerryRigEverything reel (Xiaomi, 2026-11-05 21:53:18 to 21:53:58), playing, not
     * scrolled: genitals 0.50, 0.54, 0.54, 0.78 on changing frames made the moving video rule block.
     */
    @Test fun aTeardownVideoPlayingDoesNotBlock() {
        val g = listOf(0.11f, 0f, 0.25f, 0.01f, 0.02f, 0.50f, 0.40f, 0.25f, 0.45f, 0f, 0.03f, 0.02f, 0.54f, 0.54f, 0.30f, 0.41f, 0.78f)
        val looks = g.mapIndexed { i, f -> Look(reply(genitals = if (i == 16) 0.78f else minOf(f, 0.54f), fresh = f), i < 4) }
        assertTrue(run(looks).all { it == WatcherCore.Outcome.None })
    }
}
