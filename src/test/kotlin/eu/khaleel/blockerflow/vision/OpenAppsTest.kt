package eu.khaleel.blockerflow.vision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Telegram, Reddit and X allow porn, so there one look blocks when its combined score reaches
 * [AdultEvidence.INSTANT_BLOCK] (owner, 2026-11-05: "lower the bar for telegram, reddit and x").
 * Device, 22:48:32: an adult channel scored 0.90 (buttocks 0.79 with more) and was not blocked
 * because the next look, while scrolling, was clean; the block came 15 s later.
 */
class OpenAppsTest {
    private val n = NudeNetLabels.ALL.size
    private fun reply(buttocks: Float = 0f, breast: Float = 0f, genitals: Float = 0f) = VisionReply(
        FloatArray(n).also {
            it[NudeNetLabels.ALL.indexOf("BUTTOCKS_EXPOSED")] = buttocks
            it[NudeNetLabels.ALL.indexOf("FEMALE_BREAST_EXPOSED")] = breast
            it[NudeNetLabels.ALL.indexOf("MALE_GENITALIA_EXPOSED")] = genitals
        }, 14, 14, 100L, false, genitals
    )

    private fun firstBlock(app: String, looks: List<VisionReply>): Int {
        val c = WatcherCore()
        looks.forEachIndexed { i, r ->
            val t = i * 2000L
            c.lookStarted(t)
            if (c.onReply(app, r, app, t + 100, true) is WatcherCore.Outcome.Block) return i
        }
        return -1
    }

    /** buttocks 0.79 and genitals 0.6 together: 0.90; then a clean look. */
    private val channel = listOf(reply(), reply(buttocks = 0.79f, genitals = 0.6f), reply(buttocks = 0.09f))

    @Test fun telegramRedditAndXBlockOnTheFirstStrongLook() {
        for (app in listOf("org.telegram.messenger", "org.telegram.messenger.web", "org.thunderdog.challegram", "com.reddit.frontpage", "com.twitter.android")) {
            assertEquals(app, 1, firstBlock(app, channel))
        }
    }

    @Test fun otherAppsStillNeedTwoLooks() {
        assertEquals(-1, firstBlock("com.android.chrome", channel))
    }

    @Test fun oneClassUnderTheBarAloneStillWaitsInTelegram() {
        assertTrue(firstBlock("org.telegram.messenger", listOf(reply(genitals = 0.79f), reply())) == -1)
    }

    /** A lockdown needs one sure class (critic review 2026-11-26): the block says which it was. */
    @Test fun aCombinedBlockReportsItsStrongestSingleClass() {
        val c = WatcherCore()
        c.lookStarted(0)
        val combined = c.onReply("org.telegram.messenger", reply(buttocks = 0.79f, genitals = 0.6f), "org.telegram.messenger", 100, true)
        assertTrue(combined is WatcherCore.Outcome.Block)
        assertTrue((combined as WatcherCore.Outcome.Block).single < AdultEvidence.INSTANT_BLOCK)
        val d = WatcherCore()
        d.lookStarted(0)
        val sure = d.onReply("org.telegram.messenger", reply(genitals = 0.95f), "org.telegram.messenger", 100, true)
        assertTrue((sure as WatcherCore.Outcome.Block).single >= AdultEvidence.INSTANT_BLOCK)
    }
}
