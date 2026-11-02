package eu.khaleel.blockerflow.vision

/**
 * A cheap test for "could this part of the screen be showing a picture at all".
 *
 * Most of what is on a phone screen most of the time is text on a flat background: a chat with
 * no media in view, a settings page, an article. Running a neural network over that every 1.5
 * seconds is the single largest waste in the screen check. A flat interface uses a handful of
 * colours; a photograph or a video frame uses hundreds.
 *
 * Deliberately **not** a skin-tone test. Skin-colour rules are tuned on light skin and miss dark
 * skin, and a filter that skips what it should have looked at fails silently in exactly the way
 * that matters here. Counting colours makes no assumption about who is in the picture.
 *
 * It errs towards looking: only regions that are unmistakably flat are skipped.
 */
object PhotoLikeness {

    /** Colours are bucketed to 4 bits a channel, 4096 buckets. */
    private const val BUCKETS = 4096

    /**
     * A bucket must be hit this many times to count as a colour in use. A count, not a share of
     * the region: a thumbnail in a chat covers a tenth of the screen, and each of its colours
     * only a sliver of that. Measuring by share skipped exactly the small picture this check
     * most needs to see (caught by PhotoLikenessTest).
     */
    private const val MIN_HITS = 2

    /**
     * Fewer colours in use than this is a flat interface. Smoothed text edges add a ramp of up
     * to 16 shades for each pair of text and background colours, so the bar sits above a few of
     * those. See the measurements in README.md.
     */
    const val FLAT_BELOW = 48

    /**
     * @param argb the region's pixels, any size; every [step]th pixel is sampled.
     * @return how many distinct colours are in real use.
     */
    fun coloursInUse(argb: IntArray, step: Int = 3): Int {
        val counts = IntArray(BUCKETS)
        var samples = 0
        var i = 0
        while (i < argb.size) {
            val p = argb[i]
            counts[((p shr 12) and 0xF00) or ((p shr 8) and 0x0F0) or ((p shr 4) and 0x00F)]++
            samples++
            i += step
        }
        if (samples == 0) return 0
        var used = 0
        for (c in counts) if (c >= MIN_HITS) used++
        return used
    }

    /**
     * A region is looked at when it uses many colours, or, for black-and-white pictures (which
     * fill only 16 of the 4096 colour buckets however rich they are), when it has the soft
     * shading of a photo: neighbouring pixels a little different from each other. Flat interface
     * has equal neighbours; text has sharp edges, even anti-aliased (device-found 2026-10-31: a
     * greyscale portrait filling the screen was skipped as flat).
     */
    fun isWorthLooking(argb: IntArray): Boolean =
        coloursInUse(argb) >= FLAT_BELOW || smoothShading(argb) >= SMOOTH_SHARE

    /** Share of horizontally neighbouring pixel pairs (sampled rows) whose brightness differs a little. */
    fun smoothShading(argb: IntArray, side: Int = 320, rowStep: Int = 4): Float {
        if (argb.size < side * 2) return 0f
        var pairs = 0
        var smooth = 0
        var y = 0
        while (y < argb.size / side) {
            val row = y * side
            var previous = luma(argb[row])
            for (x in 1 until side) {
                val current = luma(argb[row + x])
                val step = kotlin.math.abs(current - previous)
                if (step in 1..SMOOTH_STEP) smooth++
                pairs++
                previous = current
            }
            y += rowStep
        }
        return if (pairs == 0) 0f else smooth.toFloat() / pairs
    }

    private fun luma(p: Int): Int = (((p shr 16) and 0xFF) * 3 + ((p shr 8) and 0xFF) * 6 + (p and 0xFF)) / 10

    /** Largest brightness step between neighbours that still counts as shading. */
    private const val SMOOTH_STEP = 12

    /** A tenth of a screen-wide square showing a photo is enough; text and flat UI stay far below. */
    const val SMOOTH_SHARE = 0.03f
}
