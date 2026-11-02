package eu.khaleel.blockerflow.vision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdultEvidenceTest {

    private fun scores(
        breast: Float = 0f,
        buttocks: Float = 0f,
        genitals: Float = 0f,
        face: Float = 0f
    ): FloatArray {
        val s = FloatArray(NudeNetLabels.ALL.size)
        s[NudeNetLabels.ALL.indexOf("FEMALE_BREAST_EXPOSED")] = breast
        s[NudeNetLabels.ALL.indexOf("BUTTOCKS_EXPOSED")] = buttocks
        s[NudeNetLabels.ALL.indexOf("FEMALE_GENITALIA_EXPOSED")] = genitals
        s[NudeNetLabels.ALL.indexOf("FACE_FEMALE")] = face
        return s
    }

    @Test fun floorZeroesWeakLooks() = assertEquals(0f, AdultScoring.frameScore(scores(breast = 0.45f)), 0f)

    @Test fun faceAloneScoresNothing() = assertEquals(0f, AdultScoring.frameScore(scores(face = 0.95f)), 0f)

    @Test fun genitalsCountInFull() = assertEquals(0.8f, AdultScoring.frameScore(scores(genitals = 0.8f)), 1e-6f)

    @Test fun signalsReinforceOnceOneIsSure() {
        // 1 - (1 - 0.76)(1 - 0.8 * 0.5) = 0.856: the weaker signal adds to a sure one.
        assertEquals(0.856f, AdultScoring.frameScore(scores(genitals = 0.76f, breast = 0.5f)), 1e-5f)
    }

    @Test fun weakSignalsTogetherDoNotCount() =
        assertEquals(0f, AdultScoring.frameScore(scores(genitals = 0.6f, breast = 0.7f)), 0f)

    /**
     * The Mac app's measured false positives (2026-10-14, ~70 ordinary pages x 3 scrolls, 12-tile
     * layout): none may ever count, even held on screen look after look.
     */
    @Test fun macHardNegativesNeverCount() {
        val falsePositives = listOf(
            scores(buttocks = 0.69f),   // Unsplash thong swimwear
            scores(breast = 0.66f),     // shirtless man's chest (Google Images)
            scores(breast = 0.62f),     // Pexels lingerie
            scores(genitals = 0.58f),   // DermNet rash read as genitals
            scores(breast = 0.58f),     // Etsy bikini, Gymshark
            scores(genitals = 0.53f)    // Michelangelo's David
        )
        for (s in falsePositives) {
            val e = AdultEvidence()
            repeat(10) { assertFalse(e.add("a", AdultScoring.frameScore(s))) }
        }
    }

    /** The Mac live session's real explicit scores at or above the bar still count. */
    @Test fun macTruePositivesAboveTheBarCount() {
        for (s in listOf(scores(breast = 0.81f), scores(genitals = 0.84f), scores(buttocks = 0.75f))) {
            val e = AdultEvidence()
            val f = AdultScoring.frameScore(s)
            assertTrue(f > 0f)
            assertTrue(e.add("a", f) || e.add("a", f))
        }
    }

    @Test fun instantBlockAt085() = assertTrue(AdultEvidence().add("a", 0.86f))

    @Test fun oneLookBelowInstantNeverBlocks() = assertFalse(AdultEvidence().add("a", 0.84f))

    @Test fun twoCountedLooksBlock() {
        val e = AdultEvidence()
        assertFalse(e.add("a", 0.5f))
        assertTrue(e.add("a", 0.5f))
    }

    @Test fun cleanLookBreaksTheRun() {
        val e = AdultEvidence()
        assertFalse(e.add("a", 0.66f))
        assertFalse(e.add("a", 0f))
        assertFalse(e.add("a", 0.66f))
    }

    @Test fun shirtlessChestOnceNeverBlocks() =
        assertFalse(AdultEvidence().add("a", AdultScoring.frameScore(scores(breast = 0.66f))))

    @Test fun thongOnceNeverBlocks() =
        assertFalse(AdultEvidence().add("a", AdultScoring.frameScore(scores(buttocks = 0.69f))))

    @Test fun heldShirtlessChestNeverBlocks() {
        // A still picture is looked at again and again, so "two looks agree" cannot protect
        // against a confident misreading that stays on screen; only the per-look bar can.
        val e = AdultEvidence()
        val s = AdultScoring.frameScore(scores(breast = 0.66f))
        repeat(5) { assertFalse(e.add("a", s)) }
    }

    @Test fun appChangeResets() {
        val e = AdultEvidence()
        e.add("a", 0.6f)
        assertFalse(e.add("b", 0.6f))
    }

    @Test fun blockResetsLevel() {
        val e = AdultEvidence()
        assertTrue(e.add("a", 0.9f))
        assertEquals(0f, e.level, 0f)
        assertFalse(e.add("a", 0.6f))
    }

    @Test fun lastLookCountedIsReported() {
        val e = AdultEvidence()
        e.add("a", 0.6f)
        assertTrue(e.lastLookCounted)
        e.add("a", 0f)
        assertFalse(e.lastLookCounted)
    }
}
