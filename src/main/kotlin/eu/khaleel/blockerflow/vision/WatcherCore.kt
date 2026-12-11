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
        data class Block(val label: String, val score: Float, val single: Float = score) : Outcome()
    }

    private val evidence = AdultEvidence()
    private val moving = MovingExplicit()
    private val withheld = WithheldStreak()
    private var busySince = -1L
    private var pausedUntil = 0L
    private var quietLooks = 0
    /** Looks in a row with the same exposed genitals on screen in a gallery or private chat ([STEADY_GENITALS]). */
    private var steadyLooks = 0
    /** The same at the lower bar ([STEADY_GENITALS_LOW]), which needs more looks ([STEADY_LOOKS_LOW]). */
    private var steadyLowLooks = 0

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
     * @param gallery the app is a gallery or player ([LookPolicy.isGallery]): the user's own photos
     *   (owner, 2026-11-16: wrong blocks in Photos). A still picture blocks only on one look at
     *   [AdultEvidence.INSTANT_BLOCK]; half-sure looks do not add up. A playing video keeps
     *   [MovingExplicit], so a saved porn video is still blocked.
     */
    fun onReply(app: String, reply: VisionReply?, foregroundNow: String?, now: Long, scrolled: Boolean = false, gallery: Boolean = false): Outcome {
        busySince = -1L
        if (reply == null) return Outcome.None
        quietLooks = if (reply.looked == 0) quietLooks + 1 else 0
        // Not known for a moment during window changes (HyperOS): keep what was seen, block nothing.
        if (foregroundNow == null) return Outcome.None
        if (foregroundNow != app) {
            steadyLooks = 0; steadyLowLooks = 0
            evidence.reset()
            moving.reset()
            return Outcome.None
        }
        if (app in MODERATED_APPS) {
            // Only one very sure look blocks here: the looks-in-a-row and moving-video rules are off.
            evidence.reset()
            moving.reset()
            val single = AdultScoring.singleClassScore(reply.scores)
            if (scoreOf(reply.scores) == 0f || single < AdultEvidence.INSTANT_BLOCK) return Outcome.None
            pausedUntil = now + PAUSE_AFTER_BLOCK_MS
            return Outcome.Block(AdultScoring.strongestLabel(reply.scores), single)
        }
        if (gallery) {
            evidence.reset()
            val single = AdultScoring.singleClassScore(reply.scores)
            val sure = scoreOf(reply.scores) > 0f && single >= AdultEvidence.INSTANT_BLOCK
            val video = moving.add(app, if (scrolled) 0f else reply.freshExplicit)
            // A nude held on screen (owner's Xiaomi, 2026-12-01: genitals 0.81-0.83 on every look for a
            // minute in WhatsApp and the gallery, never blocked). Only exposed genitals or anus count,
            // never breasts or buttocks (swimwear and baby photos), and only unchanged on 3 looks.
            // Xiaomi 2026-12-01: a WhatsApp photo held for a minute scored male genitals 0.64 on every look
            // and was never blocked: a lower bar, held twice as long (that photo blocks no longer, see below).
            // Reports 3-7 Dec (hand photos in Messages and Discord, then Messages locked): measured 2026-12-09,
            // 4 of 69 hand photos zoomed in read as male genitals 0.61-0.77 and nothing else, so the lower bar
            // counts female genitals and anus only (owner's pick); male genitals need the higher bar.
            val genitals = if (scrolled) 0f else genitalScore(reply.scores)
            val lowGenitals = if (scrolled) 0f else genitalScore(reply.scores, LOW_BAR_CLASSES)
            steadyLooks = if (genitals >= STEADY_GENITALS) steadyLooks + 1 else 0
            steadyLowLooks = if (lowGenitals >= STEADY_GENITALS_LOW) steadyLowLooks + 1 else 0
            val steady = steadyLooks >= STEADY_LOOKS || steadyLowLooks >= STEADY_LOOKS_LOW
            if (!sure && !video && !steady) return Outcome.None
            steadyLooks = 0; steadyLowLooks = 0
            moving.reset()
            pausedUntil = now + PAUSE_AFTER_BLOCK_MS
            return Outcome.Block(AdultScoring.strongestLabel(reply.scores), if (sure) single else reply.freshExplicit, single)
        }
        val first = scoreOf(reply.scores)
        val score = if (first == 0f && evidence.followingUp(app)) followUpScoreOf(reply.scores) else first
        val single = AdultScoring.singleClassScore(reply.scores)
        // Apps that allow porn: the combined score may block on one look too.
        val still = evidence.add(app, score, if (app in OPEN_APPS) maxOf(single, score) else single)
        val video = moving.add(app, if (scrolled) 0f else reply.freshExplicit)
        if (!still && !video) return Outcome.None
        evidence.reset()
        moving.reset()
        pausedUntil = now + PAUSE_AFTER_BLOCK_MS
        return Outcome.Block(AdultScoring.strongestLabel(reply.scores), if (still) score else reply.freshExplicit, single)
    }

    /** @return true once a screen has been hidden from screenshots on two looks in a row. */
    fun withheldSeen(app: String, isWithheld: Boolean, foregroundNow: String?): Boolean =
        withheld.record(app, isWithheld) && foregroundNow == app

    fun nextDelayMs(fullSpeed: Boolean = true): Long = LookPolicy.nextDelayMs(evidence.lastLookCounted, quietLooks, fullSpeed)

    fun forget() {
        steadyLooks = 0; steadyLowLooks = 0
        evidence.reset()
        moving.reset()
        quietLooks = 0
    }

    companion object {
        /**
         * Apps that delete nudity themselves (owner, 2026-11-05): what reaches the image check there
         * is mostly a misreading (a JerryRigEverything teardown reel read as genitals 0.79, then
         * 0.69), so only one look of one class at [AdultEvidence.INSTANT_BLOCK] blocks. X, Reddit,
         * Telegram and browsers allow porn and keep the normal rules.
         */
        /**
         * Apps that allow porn (owner, 2026-11-05: "lower the bar for telegram, reddit and x"): one
         * look also blocks when explicit and nudity classes together reach [AdultEvidence.INSTANT_BLOCK].
         * Device: a Telegram adult channel scored 0.90 on a look, the next look was clean, and the
         * block came 15 s later.
         */
        val OPEN_APPS: Set<String> = setOf(
            "org.telegram.messenger", "org.telegram.messenger.web", "org.thunderdog.challegram",
            "com.reddit.frontpage", "com.twitter.android",
        )

        val MODERATED_APPS: Set<String> = setOf(
            "com.facebook.katana", "com.facebook.lite", "com.instagram.android", "com.instagram.lite",
            "com.instagram.barcelona", "com.google.android.youtube", "com.google.android.apps.youtube.music",
            "com.zhiliaoapp.musically", "com.zhiliaoapp.musically.go", "com.ss.android.ugc.trill", "com.tiktok.lite.go",
            // Owner, 2026-11-10: apps that ban nudity and show mostly products, places, food or people
            // at work (swimwear, skin coloured food and pool photos were the risk). Left out on purpose,
            // porn found there or allowed: Pinterest, Spotify, eBay, AliExpress, Vinted, Snapchat,
            // Tumblr, Bluesky, Twitch, Kick; and every chat app (private pictures).
            "com.linkedin.android", "com.google.android.apps.youtube.kids", "com.android.vending",
            "com.google.android.apps.maps", "com.amazon.mShop.android.shopping", "de.zalando.mobile",
            "com.hm.goe", "com.inditex.zara", "com.zzkko", "com.einnovation.temu", "com.booking",
            "com.airbnb.android", "com.ubercab.eats", "com.deliveroo.orderapp", "com.dd.doordash",
            "com.wolt.android", // Duolingo moved to TrustedApps (never looked at), 2026-11-23.
            // Report 2026-11-22: a Roblox fishing game was blocked. Roblox bans nudity.
            "com.roblox.client",
            // Report 2026-12-01: "Explicit picture in ChatGPT", the user's own photo. AI chat apps ban nudity.
            "com.openai.chatgpt", "com.google.android.apps.bard", "com.anthropic.claude", "com.microsoft.copilot", "ai.perplexity.app.android",
            "com.deepseek.chat", "ai.mistral.chat",
        )

        const val STEADY_GENITALS = 0.78f
        const val STEADY_LOOKS = 3
        const val STEADY_GENITALS_LOW = 0.6f
        const val STEADY_LOOKS_LOW = 6
        private val GENITAL_CLASSES = listOf("FEMALE_GENITALIA_EXPOSED", "MALE_GENITALIA_EXPOSED", "ANUS_EXPOSED").map { NudeNetLabels.ALL.indexOf(it) }
        /** The classes [STEADY_GENITALS_LOW] counts: never male genitals, which hands are read as (2026-12-09). */
        private val LOW_BAR_CLASSES = listOf("FEMALE_GENITALIA_EXPOSED", "ANUS_EXPOSED").map { NudeNetLabels.ALL.indexOf(it) }
        fun genitalScore(scores: FloatArray, classes: List<Int> = GENITAL_CLASSES): Float = classes.maxOf { scores.getOrElse(it) { 0f } }

        /** A look that has not come back by then is lost (the model process died); carry on. */
        const val STUCK_AFTER_MS = 6000L

        /** After a block, give the block screen time to come up before looking again. */
        const val PAUSE_AFTER_BLOCK_MS = 2000L

        /** No picture anywhere and a flat middle: a window may have been hidden from the screenshot. */
        fun mightBeWithheld(reply: VisionReply): Boolean = reply.looked == 0 && reply.flatMiddle
    }
}
