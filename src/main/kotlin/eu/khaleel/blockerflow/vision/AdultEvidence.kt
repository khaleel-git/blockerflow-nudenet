package eu.khaleel.blockerflow.vision

/**
 * Turns what NudeNet saw in one look into one number, [frameScore].
 *
 * The strongest explicit class (genitals, anus) and the strongest nudity class (exposed breast,
 * buttocks) are combined as independent evidence, so the two together count for more than either.
 * A look counts only when its strongest explicit or nudity class reaches [COUNT_FLOOR]. A still
 * picture is looked at again and again, so a confident misreading that stays on screen would
 * otherwise block on its second look whatever the evidence rule. The Mac app's measured false
 * positives on ordinary pages (2026-10-14) reach 0.69 (thong swimwear), 0.66 (a man's chest),
 * 0.58 (a skin rash read as genitals), 0.53 (Michelangelo's David); its real explicit pictures
 * mostly scored 0.73-0.88. 0.75 is the bar the Mac measurements recommended.
 * [NUDITY_FLOOR] (Mac 1.1.2) still applies to the combined score.
 *
 * There is deliberately no "suggestive" rule (lingerie, swimwear): it blocks beach and gym photos.
 */
object AdultScoring {

    /** How much an exposed breast or buttock counts next to exposed genitals. */
    const val NUDITY_WEIGHT = 0.8f

    /** A look whose explicit + nudity score is below this counts as nothing. */
    const val NUDITY_FLOOR = 0.5f

    /** A look counts only if one explicit or nudity class alone is at least this sure. */
    const val COUNT_FLOOR = 0.75f

    /**
     * Right after a counted look in the same app, the next look counts from here (device,
     * 2026-11-01: a still explicit photo scored 0.77 once, then 0.68 on every look). Ordinary
     * pages never start this: none of the 498 looks of the false-positive run reached [COUNT_FLOOR].
     */
    const val FOLLOW_UP_FLOOR = 0.6f

    /** @param classScores the best score each class reached, in [NudeNetLabels.ALL] order. */
    fun frameScore(classScores: FloatArray, countFloor: Float = COUNT_FLOOR): Float {
        require(classScores.size == NudeNetLabels.ALL.size)
        var explicit = 0f
        var nudity = 0f
        for ((i, label) in NudeNetLabels.ALL.withIndex()) {
            when (label) {
                in NudeNetLabels.EXPLICIT -> explicit = maxOf(explicit, classScores[i])
                in NudeNetLabels.NUDITY -> nudity = maxOf(nudity, classScores[i])
            }
        }
        if (maxOf(explicit, nudity) < countFloor) return 0f
        val score = 1f - (1f - explicit) * (1f - NUDITY_WEIGHT * nudity)
        return if (score < NUDITY_FLOOR) 0f else score
    }

    /** The strongest explicit class (genitals, anus) of one region or look. */
    fun explicitScore(classScores: FloatArray): Float {
        var explicit = 0f
        for ((i, label) in NudeNetLabels.ALL.withIndex()) if (label in NudeNetLabels.EXPLICIT) explicit = maxOf(explicit, classScores[i])
        return explicit
    }

    /** The explicit or nudity class that scored highest, for the log. */
    fun strongestLabel(classScores: FloatArray): String {
        var best = -1f
        var label = NudeNetLabels.ALL[0]
        for ((i, name) in NudeNetLabels.ALL.withIndex()) {
            if ((name in NudeNetLabels.EXPLICIT || name in NudeNetLabels.NUDITY) && classScores[i] > best) {
                best = classScores[i]
                label = name
            }
        }
        return label
    }
}

/**
 * Decides when looks add up to "block", per app.
 *
 * - One look at or above [INSTANT_BLOCK] blocks at once.
 * - Otherwise two counted looks in a row (a counted look is one above the floor) must bring the
 *   evidence to [BLOCK_AT]. Evidence halves at every look. A clean look breaks the run, so one odd
 *   frame between ordinary ones never blocks.
 * - Switching app starts again from nothing; a block starts again from nothing.
 *
 * | looks             | evidence      | blocks        |
 * |-------------------|---------------|---------------|
 * | 0.86              | 0.86          | at once       |
 * | 0.84              | 0.84          | no            |
 * | 0.5, 0.5          | 0.50, 0.75    | second look   |
 * | 0.66, clean, 0.66 | 0.66, 0.33, … | no (run broken) |
 */
class AdultEvidence {
    private var app: String? = null
    private var previousCounted = false

    var level = 0f
        private set

    /** Whether the last look counted; the watcher then looks again sooner. */
    var lastLookCounted = false
        private set

    /** The last look in [app] counted: its next look counts from [AdultScoring.FOLLOW_UP_FLOOR]. */
    fun followingUp(app: String): Boolean = app == this.app && lastLookCounted

    /** @return true when this look makes it a block. Evidence then starts again from zero. */
    fun add(app: String, frameScore: Float): Boolean {
        if (app != this.app) {
            reset()
            this.app = app
        }
        val counted = frameScore > 0f
        level = level * DECAY + frameScore
        if (level < NEGLIGIBLE) level = 0f
        val block = frameScore >= INSTANT_BLOCK || (counted && previousCounted && level >= BLOCK_AT)
        if (block) {
            reset()
            this.app = app
            return true
        }
        previousCounted = counted
        lastLookCounted = counted
        return false
    }

    fun reset() {
        app = null
        level = 0f
        previousCounted = false
        lastLookCounted = false
    }

    companion object {
        const val INSTANT_BLOCK = 0.85f
        const val DECAY = 0.5f
        const val BLOCK_AT = 0.7f
        const val NEGLIGIBLE = 0.05f
    }
}

/**
 * A picture that keeps changing and keeps half-showing genitals: a playing video.
 *
 * Device-found 2026-11-01: a video in a Telegram adult channel scored 0.5-0.74 on genitals or
 * buttocks look after look and reached [AdultScoring.COUNT_FLOOR] only twice in 35 looks, so it
 * played on. A look is a hit when a region that changed since the last look ([VisionReply.freshExplicit])
 * scores at least [FLOOR] on genitals or anus; [NEEDED] hits within the last [WINDOW] looks in one
 * app block. Only genitals count (exposed buttocks and breasts are swimwear, sumo and statues), and
 * only changed regions: a still picture is new on one look, so a misread statue held on screen
 * (Michelangelo's David scored 0.53 on the Mac) adds one hit at most.
 *
 * Replayed on 2026-11-01 data: the Telegram video blocks at its 9th look (~20 s); none of the 41
 * hard ordinary pages of the false-positive run (498 looks) would have blocked.
 */
class MovingExplicit {
    private var app: String? = null
    private val hits = ArrayDeque<Boolean>()

    /** @return true when this look makes it a block; the count then starts again. */
    fun add(app: String, freshExplicit: Float): Boolean {
        if (app != this.app) {
            reset()
            this.app = app
        }
        hits.addLast(freshExplicit >= FLOOR)
        if (hits.size > WINDOW) hits.removeFirst()
        if (hits.count { it } >= NEEDED) {
            reset()
            this.app = app
            return true
        }
        return false
    }

    fun reset() {
        app = null
        hits.clear()
    }

    companion object {
        const val FLOOR = 0.5f
        const val WINDOW = 8
        const val NEEDED = 3
    }
}
