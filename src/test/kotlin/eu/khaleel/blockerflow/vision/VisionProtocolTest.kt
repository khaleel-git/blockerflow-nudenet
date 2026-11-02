package eu.khaleel.blockerflow.vision

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VisionProtocolTest {
    @Test fun validReplyIsAccepted() {
        val s = FloatArray(NudeNetLabels.ALL.size) { it / 100f }
        val r = VisionProtocol.reply(s, looked = 3, regions = 4, ms = 120L)!!
        assertArrayEquals(s, r.scores, 0f)
        assertEquals(3, r.looked)
        assertEquals(4, r.regions)
        assertEquals(120L, r.ms)
    }

    @Test fun wrongLengthIsRefused() = assertNull(VisionProtocol.reply(FloatArray(5), 1, 1, 1L))

    @Test fun missingScoresIsRefused() = assertNull(VisionProtocol.reply(null, 1, 1, 1L))

    @Test fun outOfRangeScoreIsRefused() =
        assertNull(VisionProtocol.reply(FloatArray(NudeNetLabels.ALL.size) { 2f }, 1, 1, 1L))

    @Test fun notANumberIsRefused() =
        assertNull(VisionProtocol.reply(FloatArray(NudeNetLabels.ALL.size) { Float.NaN }, 1, 1, 1L))
}
