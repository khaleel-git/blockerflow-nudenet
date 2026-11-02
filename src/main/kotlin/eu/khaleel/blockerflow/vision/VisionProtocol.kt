package eu.khaleel.blockerflow.vision

/** What `:vision` sends back for one look. */
class VisionReply(
    /** Best score per class over every region looked at, in [NudeNetLabels.ALL] order. */
    val scores: FloatArray,
    /** Regions the model ran on or reused; 0 means the screen was flat interface throughout. */
    val looked: Int,
    val regions: Int,
    val ms: Long,
    /** The middle of the screenshot is one flat colour: possibly a window hidden from screenshots. */
    val flatMiddle: Boolean = false,
    /** Strongest explicit class among the regions that changed since the last look ([LookResult]). */
    val freshExplicit: Float = 0f
)

/**
 * The message format between `:blocker` and `:vision` (a [android.os.Messenger] on each side).
 *
 * Request: `what = MSG_SCORE`, `arg1` = request id, `data` = { [KEY_FRAME]: HardwareBuffer }.
 * Reply:   `what = MSG_SCORES`, `arg1` = same id, `data` = { [KEY_SCORES], [KEY_LOOKED],
 * [KEY_REGIONS], [KEY_MS] }. Nothing but numbers comes back: the picture never leaves `:vision`'s
 * memory, and the buffer is closed as soon as it has been copied.
 */
object VisionProtocol {
    const val MSG_SCORE = 1
    const val MSG_SCORES = 2

    const val KEY_FRAME = "frame"
    const val KEY_SCORES = "scores"
    const val KEY_LOOKED = "looked"
    const val KEY_REGIONS = "regions"
    const val KEY_MS = "ms"
    const val KEY_FLAT_MIDDLE = "flatMiddle"
    const val KEY_FRESH_EXPLICIT = "freshExplicit"

    /** A reply that makes sense, or null; a broken reply is treated like no reply at all. */
    fun reply(
        scores: FloatArray?, looked: Int, regions: Int, ms: Long, flatMiddle: Boolean = false, freshExplicit: Float = 0f
    ): VisionReply? {
        if (scores == null || scores.size != NudeNetLabels.ALL.size) return null
        if (scores.any { it.isNaN() || it < 0f || it > 1f }) return null
        val fresh = if (freshExplicit.isNaN() || freshExplicit < 0f || freshExplicit > 1f) 0f else freshExplicit
        return VisionReply(scores, looked, regions, ms, flatMiddle, fresh)
    }
}
