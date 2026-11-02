package eu.khaleel.blockerflow.vision

import org.junit.Assert.assertEquals
import org.junit.Test

class RegionLookerTest {
    private val n = NudeNetLabels.ALL.size
    private val regions = listOf(Region(0, 0, 1080, 2400), Region(0, 0, 1080, 1080), Region(0, 660, 1080, 1080), Region(0, 1320, 1080, 1080))

    /** A "photo" whose fingerprint is set by [seed]; [seed] < 0 is flat interface. */
    private fun picture(seed: Int): IntArray = IntArray(320 * 320) { i ->
        if (seed < 0) 0xFFFFFFFF.toInt() else {
            val v = ((i % 320) * (seed + 1) + (i / 320) * 7 + (i * 2654435761L % 97).toInt()) and 0xFF
            (0xFF shl 24) or (v shl 16) or ((v * 3 and 0xFF) shl 8) or (v * 7 and 0xFF)
        }
    }

    private class FakeModel(val n: Int) {
        var runs = 0
        fun run(px: IntArray): FloatArray { runs++; return FloatArray(n) { if (it == 2) 0.6f else 0.01f } }
    }

    @Test fun unchangedRegionsReuseScores() {
        val looker = RegionLooker()
        val model = FakeModel(n)
        val pics = mapOf(0 to picture(1), 1 to picture(2), 2 to picture(3), 3 to picture(4))
        looker.look(regions, 1080, 2400, { pics.getValue(regions.indexOf(it)) }, model::run)
        assertEquals(4, model.runs)
        val second = looker.look(regions, 1080, 2400, { pics.getValue(regions.indexOf(it)) }, model::run)
        assertEquals(4, model.runs)                         // nothing ran again
        assertEquals(4, second.looked)
        assertEquals(0.6f, second.scores[2], 0f)            // and the scores are still there
    }

    /**
     * The genital score of regions whose pixels changed since the last look: a playing video keeps
     * changing, a still picture is new only once (2026-11-01, Telegram video case).
     */
    @Test fun onlyChangedRegionsReportAFreshExplicitScore() {
        val g = NudeNetLabels.ALL.indexOf("MALE_GENITALIA_EXPOSED")
        val looker = RegionLooker()
        val run: (IntArray) -> FloatArray = { FloatArray(n).also { it[g] = 0.55f } }
        var pics = mapOf(0 to picture(1), 1 to picture(2), 2 to picture(3), 3 to picture(4))
        fun look() = looker.look(regions, 1080, 2400, { pics.getValue(regions.indexOf(it)) }, run)
        assertEquals("new on screen", 0.55f, look().freshExplicit, 0f)
        // Held still, including the look where the reused scores expire and the model runs again.
        repeat(4) { assertEquals("still picture, look ${it + 2}", 0f, look().freshExplicit, 0f) }
        pics = mapOf(0 to picture(5), 1 to picture(6), 2 to picture(7), 3 to picture(8))
        assertEquals("the video moved on", 0.55f, look().freshExplicit, 0f)
    }

    @Test fun flatRegionsNeverReachTheModel() {
        val model = FakeModel(n)
        val r = RegionLooker().look(regions, 1080, 2400, { picture(-1) }, model::run)
        assertEquals(0, model.runs)
        assertEquals(0, r.looked)
    }

    @Test fun screenSizeChangeForgetsTheCache() {
        val looker = RegionLooker()
        val model = FakeModel(n)
        looker.look(regions, 1080, 2400, { picture(1) }, model::run)
        val before = model.runs
        looker.look(regions, 2400, 1080, { picture(1) }, model::run)
        assertEquals(before + regions.size, model.runs)
    }


    private val withGrid = regions + listOf(Region(0, 0, 540, 540), Region(540, 0, 540, 540))

    private fun model(breast: Float) = object {
        var runs = 0
        fun run(px: IntArray) = FloatArray(n).also { runs++; it[NudeNetLabels.ALL.indexOf("FEMALE_BREAST_EXPOSED")] = breast }
    }

    @Test fun finerGridOnlyWhenSomethingIsHalfSeen() {
        val m = model(0.5f)
        RegionLooker().look(withGrid, 1080, 2400, { picture(withGrid.indexOf(it)) }, m::run, coarseCount = 4)
        assertEquals(6, m.runs)
    }

    @Test fun noFinerGridOnAnOrdinaryScreen() {
        val m = model(0.1f)
        RegionLooker().look(withGrid, 1080, 2400, { picture(withGrid.indexOf(it)) }, m::run, coarseCount = 4)
        assertEquals(4, m.runs)
    }

    @Test fun noFinerGridWhenAlreadySure() {
        val m = model(0.8f)
        RegionLooker().look(withGrid, 1080, 2400, { picture(withGrid.indexOf(it)) }, m::run, coarseCount = 4)
        assertEquals(4, m.runs)
    }

    @Test fun anUnchangedRegionIsScoredAgainEveryThirdLook() {
        // The fingerprint is coarse: a video that turns explicit in the same shot can keep it.
        // So reused scores are trusted for at most MAX_REUSE looks in a row.
        val looker = RegionLooker()
        val model = FakeModel(n)
        val one = listOf(regions[0])
        repeat(1 + RegionLooker.MAX_REUSE) { looker.look(one, 1080, 2400, { picture(1) }, model::run) }
        assertEquals(1, model.runs)
        looker.look(one, 1080, 2400, { picture(1) }, model::run)
        assertEquals(2, model.runs)
    }
}
