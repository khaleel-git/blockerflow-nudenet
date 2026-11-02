package eu.khaleel.blockerflow.vision

/**
 * The image check's decisions between looks, without any Android types: one look at a time, what a
 * reply means, when the next look comes. [ScreenWatcher] does the Android side.
 *
 * @param scoreOf how a look's class scores become one number; replaced only by the debug face test.
 */
class WatcherCore(
    private val scoreOf: (FloatArray) -> Float = { AdultScoring.frameScore(it) },
    private val followUpScoreOf: (FloatArray) -> Float = { AdultScoring.frameScore(it, AdultScoring.FOLLOW_UP_FLOOR) }
) {

    sealed class Outcome {
        object None : Outcome()
        data class Block(val label: String, val score: Float) : Outcome()
    }

    private val evidence = AdultEvidence()
    private val moving = MovingExplicit()
    private val withheld = WithheldStreak()
    private var busySince = -1L
    private var pausedUntil = 0L
    private var quietLooks = 0

    val evidenceLevel: Float get() = evidence.level

    /** Not while a look is out (unless it has been out so long it is lost), not just after a block. */
    fun mayLook(now: Long): Boolean {
        if (now < pausedUntil) return false
        return busySince < 0 || now - busySince >= STUCK_AFTER_MS
    }

    fun lookStarted(now: Long) {
        busySince = now
    }

    /** The screenshot was refused (asked too soon, window gone); the next tick may try again. */
    fun lookFailed() {
        busySince = -1L
    }

    /**
     * @param app the app in front when the screenshot was taken.
     * @param foregroundNow the app in front now. A verdict about an app the user has already left
     *   is dropped: blocking the new app for what the old one showed would be wrong. Null (not
     *   known right now) keeps the evidence but blocks nothing on this reply.
     * @param scrolled the user scrolled since the previous look: what changed on screen is the page
     *   moving under their finger, not a video playing, so it is no hit for [MovingExplicit].
     */
    fun onReply(app: String, reply: VisionReply?, foregroundNow: String?, now: Long, scrolled: Boolean = false): Outcome {
        busySince = -1L
        if (reply == null) return Outcome.None
        quietLooks = if (reply.looked == 0) quietLooks + 1 else 0
        // Not known for a moment during window changes (HyperOS): keep what was seen, block nothing.
        if (foregroundNow == null) return Outcome.None
        if (foregroundNow != app) {
            evidence.reset()
            moving.reset()
            return Outcome.None
        }
        val first = scoreOf(reply.scores)
        val score = if (first == 0f && evidence.followingUp(app)) followUpScoreOf(reply.scores) else first
        val still = evidence.add(app, score)
        val video = moving.add(app, if (scrolled) 0f else reply.freshExplicit)
        if (!still && !video) return Outcome.None
        evidence.reset()
        moving.reset()
        pausedUntil = now + PAUSE_AFTER_BLOCK_MS
        return Outcome.Block(AdultScoring.strongestLabel(reply.scores), if (still) score else reply.freshExplicit)
    }

    /** @return true once a screen has been hidden from screenshots on two looks in a row. */
    fun withheldSeen(app: String, isWithheld: Boolean, foregroundNow: String?): Boolean =
        withheld.record(app, isWithheld) && foregroundNow == app

    fun nextDelayMs(fullSpeed: Boolean = true): Long = LookPolicy.nextDelayMs(evidence.lastLookCounted, quietLooks, fullSpeed)

    fun forget() {
        evidence.reset()
        moving.reset()
        quietLooks = 0
    }

    companion object {
        /** A look that has not come back by then is lost (the model process died); carry on. */
        const val STUCK_AFTER_MS = 6000L

        /** After a block, give the block screen time to come up before looking again. */
        const val PAUSE_AFTER_BLOCK_MS = 2000L

        /** No picture anywhere and a flat middle: a window may have been hidden from the screenshot. */
        fun mightBeWithheld(reply: VisionReply): Boolean = reply.looked == 0 && reply.flatMiddle
    }
}
