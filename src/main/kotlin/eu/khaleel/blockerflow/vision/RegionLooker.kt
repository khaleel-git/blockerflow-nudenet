package eu.khaleel.blockerflow.vision

/**
 * One look's result before it is sent back to `:blocker`.
 *
 * @param freshExplicit the strongest explicit class (genitals, anus) among the regions whose pixels
 *   changed since the last look: what is new on screen. A still picture is new once; a playing
 *   video keeps being new ([MovingExplicit]).
 */
class LookResult(val scores: FloatArray, val looked: Int, val regions: Int, val freshExplicit: Float = 0f)

/**
 * Runs the model over the regions of one screenshot, as cheaply as it can:
 * - a region that is flat interface ([PhotoLikeness]) is skipped;
 * - a region whose pixels did not change since the last look ([RegionFingerprint]) reuses its last
 *   scores instead of running the model again, but at most [MAX_REUSE] looks in a row: the
 *   fingerprint is coarse, and a video that turns explicit in the same shot can keep it;
 * - the finer grid (regions from [coarseCount] on) is looked at only when the coarse regions half
 *   see an exposed body part ([FINE_FROM] up to the counting bar): a picture inside a page is
 *   small for the model, and the finer grid makes it bigger. Device-measured on 90 explicit
 *   screenshots (Xiaomi, 2026-11-01): 44 blocked with the coarse regions, 62 with the finer grid
 *   always, ~57 with it only when triggered; a finer look costs ~4x a coarse one.
 *
 * The first [coarseCount] regions are the whole screen and the screen-wide squares
 * ([FrameRegions.forScreen] returns them first).
 * Kept free of Android types, so the rules are unit tests; the caller supplies [look]'s drawing and
 * model functions.
 */
class RegionLooker {
    private class Seen(val fingerprint: Long, val scores: FloatArray, var reused: Int = 0)

    private val cache = HashMap<Int, Seen>()
    /** Each region's fingerprint at the last look, whether its scores were reused or not. */
    private val lastPrint = HashMap<Int, Long>()
    private var width = 0
    private var height = 0

    fun look(
        regions: List<Region>,
        frameWidth: Int,
        frameHeight: Int,
        prepare: (Region) -> IntArray,
        run: (IntArray) -> FloatArray,
        coarseCount: Int = regions.size
    ): LookResult {
        if (frameWidth != width || frameHeight != height) {
            cache.clear()
            lastPrint.clear()
            width = frameWidth
            height = frameHeight
        }
        val best = FloatArray(NudeNetLabels.ALL.size)
        var looked = 0
        var freshExplicit = 0f

        fun score(index: Int) {
            val pixels = prepare(regions[index])
            if (!PhotoLikeness.isWorthLooking(pixels)) {
                cache.remove(index)
                lastPrint.remove(index)
                return
            }
            val fingerprint = RegionFingerprint.of(pixels)
            val changed = lastPrint[index]?.let { !RegionFingerprint.same(it, fingerprint) } ?: true
            lastPrint[index] = fingerprint
            val seen = cache[index]?.takeIf { RegionFingerprint.same(it.fingerprint, fingerprint) && it.reused < MAX_REUSE }
            val scores = if (seen != null) {
                seen.reused++
                seen.scores
            } else {
                run(pixels).also { cache[index] = Seen(fingerprint, it) }
            }
            looked++
            for (i in best.indices) if (scores[i] > best[i]) best[i] = scores[i]
            if (changed) freshExplicit = maxOf(freshExplicit, AdultScoring.explicitScore(scores))
        }

        for (i in 0 until minOf(coarseCount, regions.size)) score(i)
        if (coarseCount < regions.size && halfSeen(best)) {
            for (i in coarseCount until regions.size) score(i)
        }
        return LookResult(best, looked, regions.size, freshExplicit)
    }

    fun forget() {
        cache.clear()
        lastPrint.clear()
    }

    /** An exposed body part at least [FINE_FROM] but under the counting bar. */
    private fun halfSeen(best: FloatArray): Boolean {
        var strongest = 0f
        for ((i, label) in NudeNetLabels.ALL.withIndex()) {
            if (label in NudeNetLabels.EXPLICIT || label in NudeNetLabels.NUDITY) strongest = maxOf(strongest, best[i])
        }
        return strongest >= FINE_FROM && strongest < AdultScoring.COUNT_FLOOR
    }

    companion object {
        const val FINE_FROM = 0.25f

        /** Looks in a row a region's scores may be reused before the model runs on it again. */
        const val MAX_REUSE = 2
    }
}
