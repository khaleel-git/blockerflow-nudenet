package eu.khaleel.blockerflow.vision

/**
 * Helps recognise a screen the app in front has protected from screenshots.
 *
 * An incognito tab comes back from `takeScreenshot` as a black rectangle, which the image check
 * would read as "nothing here" (device-observed, Xiaomi 23117RA68G). A flat middle band
 * ([isOneFlatColour]) is the cue to ask Android; on Android 14 and newer a screenshot of the
 * window itself is refused with `ERROR_TAKE_SCREENSHOT_SECURE_WINDOW`, which is the answer
 * (ScreenWatcher.checkWithheld). Older Android has no exact answer, and guessing (flat picture +
 * text in the page's description) could block ordinary pages, so it is not done.
 */
object ProtectedScreen {

    /** The top and bottom of the screen are left out: status bar, toolbars and navigation are drawn by the system or stay visible. */
    const val EDGE = 0.15f

    /** Looks in a row that must agree, so a page caught mid-load is not blocked. */
    const val LOOKS_TO_BLOCK = 2

    /**
     * @param middleSamples pixels sampled from the middle band of the screenshot.
     * @return true when they are all one colour (bucketed to 4 bits a channel).
     */
    fun isOneFlatColour(middleSamples: IntArray): Boolean {
        if (middleSamples.isEmpty()) return false
        val first = bucket(middleSamples[0])
        for (p in middleSamples) if (bucket(p) != first) return false
        return true
    }

    private fun bucket(argb: Int): Int = ((argb shr 12) and 0xF00) or ((argb shr 8) and 0x0F0) or ((argb shr 4) and 0x00F)
}

/** Counts agreeing looks in one app; see [ProtectedScreen.LOOKS_TO_BLOCK]. */
class WithheldStreak {
    private var app: String? = null
    private var count = 0

    /** @return true when enough looks in a row found the screen withheld. */
    fun record(app: String, withheld: Boolean): Boolean {
        if (app != this.app) {
            this.app = app
            count = 0
        }
        count = if (withheld) count + 1 else 0
        if (count >= ProtectedScreen.LOOKS_TO_BLOCK) {
            count = 0
            return true
        }
        return false
    }
}
