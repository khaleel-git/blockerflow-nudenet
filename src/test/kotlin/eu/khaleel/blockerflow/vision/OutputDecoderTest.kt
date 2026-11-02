package eu.khaleel.blockerflow.vision

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class OutputDecoderTest {

    // 2 classes, 3 anchors. Fields per anchor: 4 box values, then one score per class.
    private val classA = floatArrayOf(0.1f, 0.9f, 0.2f)
    private val classB = floatArrayOf(0.3f, 0.0f, 0.7f)

    @Test
    fun channelsFirstLayout() {
        // [1, 6, 3]: every field is a row of 3 anchors.
        val out = FloatArray(6 * 3)
        for (i in 0 until 3) { out[4 * 3 + i] = classA[i]; out[5 * 3 + i] = classB[i] }
        // Box values are large on purpose: they must not be mistaken for scores.
        for (f in 0 until 4) for (i in 0 until 3) out[f * 3 + i] = 300f
        assertArrayEquals(floatArrayOf(0.9f, 0.7f), OutputDecoder.maxPerClass(out, longArrayOf(1, 6, 3), 2), 0f)
    }

    @Test
    fun anchorsFirstLayoutGivesTheSameAnswer() {
        // [1, 3, 6]: every anchor is a row of 6 fields.
        val out = FloatArray(3 * 6)
        for (i in 0 until 3) {
            for (f in 0 until 4) out[i * 6 + f] = 300f
            out[i * 6 + 4] = classA[i]; out[i * 6 + 5] = classB[i]
        }
        assertArrayEquals(floatArrayOf(0.9f, 0.7f), OutputDecoder.maxPerClass(out, longArrayOf(1, 3, 6), 2), 0f)
    }

    @Test
    fun theRealModelShapeIsAccepted() {
        val classes = NudeNetLabels.ALL.size
        val best = OutputDecoder.maxPerClass(FloatArray((4 + classes) * 2100), longArrayOf(1, 4L + classes, 2100), classes)
        assertEquals(18, best.size)
    }

    @Test(expected = IllegalArgumentException::class)
    fun aShapeWithNoClassAxisIsRejected() {
        OutputDecoder.maxPerClass(FloatArray(10 * 10), longArrayOf(1, 10, 10), 2)
    }
}
