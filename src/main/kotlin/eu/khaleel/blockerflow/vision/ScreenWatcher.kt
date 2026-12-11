package eu.khaleel.blockerflow.vision

import android.accessibilityservice.AccessibilityService
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.Display
import androidx.annotation.RequiresApi
import eu.khaleel.blockerflow.BuildConfig
import eu.khaleel.blockerflow.data.DiagnosticLog

/**
 * The image check, `:blocker` side: while [gate] allows and a covered app is in front, takes a
 * screenshot through the accessibility service and has `:vision` score it ([VisionClient]);
 * [WatcherCore] decides what the scores mean.
 *
 * The model is kept loaded while the screen is on and a covered app was in front in the last
 * [LookPolicy.UNLOAD_AFTER_MS]; it is given back at screen off (the gate closes) or after that.
 *
 * The screenshot goes straight to `:vision` as a hardware buffer; this process never reads its
 * pixels, and only numbers come back.
 */
@RequiresApi(Build.VERSION_CODES.R)
class ScreenWatcher(
    private val service: AccessibilityService,
    private val gate: () -> LookGate,
    private val foregroundApp: () -> String?,
    private val covers: (String) -> Boolean,
    /** Browsers whose private tabs are blocked ([eu.khaleel.blockerflow.detector.BrowserClassifier.checksPrivateTabs]). */
    private val checksPrivateTabs: (String) -> Boolean,
    private val onExplicit: (app: String, label: String, score: Float, single: Float) -> Unit,
    private val onWithheld: (app: String) -> Unit,
    /** When the user last scrolled anything (elapsed realtime), 0 if never. */
    private val lastScrollAt: () -> Long = { 0L },
    /** Whether the app is looked at full speed ([LookPolicy.fullSpeed]); other apps half as often. */
    private val fullSpeed: (String) -> Boolean = { true },
    /** Whether still pictures need one very sure look: galleries, players, private chats ([LookPolicy.strictStills]). */
    private val isGallery: (String) -> Boolean = { false }
) {
    private var worker: HandlerThread? = null
    private var handler: Handler? = null
    private var client: VisionClient? = null
    private val core = WatcherCore(::scoreOf)
    private var idleSince = -1L

    fun start() {
        if (worker != null) return
        val thread = HandlerThread("screen-watcher", android.os.Process.THREAD_PRIORITY_FOREGROUND).apply { start() }
        val h = Handler(thread.looper)
        worker = thread
        handler = h
        client = VisionClient(service, h)
        h.postDelayed(tick, LookPolicy.NORMAL_MS)
    }

    fun stop() {
        val h = handler ?: return
        val c = client
        h.removeCallbacksAndMessages(null)
        h.post { c?.unbind() }
        worker?.quitSafely()
        worker = null
        handler = null
        client = null
    }

    private val tick = object : Runnable {
        override fun run() {
            val h = handler ?: return
            val c = client ?: return
            val now = SystemClock.elapsedRealtime()
            if (!LookPolicy.gateOpen(gate())) {
                giveBackModel(c)
                h.postDelayed(this, LookPolicy.QUIET_MS)
                return
            }
            val app = foregroundApp()
            if (app == null || !covers(app)) {
                if (idleSince < 0) idleSince = now
                if (now - idleSince >= LookPolicy.UNLOAD_AFTER_MS) giveBackModel(c)
                h.postDelayed(this, LookPolicy.NORMAL_MS)
                return
            }
            idleSince = -1L
            c.bind()
            if (core.mayLook(now)) look(app, h, c, now)
            h.postDelayed(this, core.nextDelayMs(fullSpeed(app)))
        }
    }

    private fun giveBackModel(c: VisionClient) {
        if (c.isBound) c.unbind()
        core.forget()
        idleSince = -1L
    }

    private fun look(app: String, h: Handler, c: VisionClient, now: Long) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        core.lookStarted(now)
        val scrolled = lastScrollAt() > previousLookAt
        previousLookAt = now
        val callback = object : AccessibilityService.TakeScreenshotCallback {
            override fun onSuccess(screenshot: AccessibilityService.ScreenshotResult) {
                c.score(screenshot.hardwareBuffer) { reply -> onReply(app, reply, h, scrolled) }
            }

            override fun onFailure(errorCode: Int) {
                // Most often "asked too soon" (Android limits how often); the next tick tries again.
                DiagnosticLog.d(TAG) { "screenshot refused, code $errorCode" }
                core.lookFailed()
            }
        }
        try {
            val floating = floatingPackages()
            val shot = LookPolicy.shotFor(floating, Build.VERSION.SDK_INT)
            if (shot != lastShot) {
                lastShot = shot
                DiagnosticLog.i(TAG) { "screenshot kind $shot, floating windows $floating ($app)" }
            }
            when (shot) {
                LookPolicy.Shot.WHOLE_SCREEN -> service.takeScreenshot(Display.DEFAULT_DISPLAY, { h.post(it) }, callback)
                LookPolicy.Shot.ACTIVE_WINDOW -> {
                    val windowId = service.rootInActiveWindow?.windowId
                    if (windowId == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) core.lookFailed()
                    else service.takeScreenshotOfWindow(windowId, { h.post(it) }, callback)
                }
                LookPolicy.Shot.NONE -> {
                    DiagnosticLog.i(TAG) { "floating call on screen, no look ($app)" }
                    core.lookFailed()
                }
            }
        } catch (e: RuntimeException) {
            Log.w(TAG, "Screenshot request failed (${e.javaClass.simpleName})")
            core.lookFailed()
        }
    }

    private var previousLookAt = 0L
    private var lastShot: LookPolicy.Shot? = null

    /** Packages of the picture-in-picture windows on screen, e.g. a call shrunk to a small window. */
    private fun floatingPackages(): List<String> = try {
        service.windows.filter { it.isInPictureInPictureMode }.map { w ->
            w.root?.let { node -> node.packageName?.toString().also { node.recycle() } } ?: ""
        }
    } catch (e: RuntimeException) {
        emptyList()
    }

    private fun onReply(app: String, reply: VisionReply?, h: Handler, scrolled: Boolean) {
        val front = foregroundApp()
        val outcome = core.onReply(app, reply, front, SystemClock.elapsedRealtime(), scrolled, gallery = isGallery(app))
        // Info level: HyperOS drops debug-level lines from worker threads. DiagnosticLog is debug builds only.
        DiagnosticLog.i(TAG) {
            if (reply == null) "no reply ($app)" else {
                val label = AdultScoring.strongestLabel(reply.scores)
                "look ${reply.ms} ms, ${reply.looked}/${reply.regions} regions, best $label " +
                    "${"%.2f".format(reply.scores[NudeNetLabels.ALL.indexOf(label)])}, score ${"%.2f".format(scoreOf(reply.scores))}, " +
                    "evidence ${"%.2f".format(core.evidenceLevel)}, moving ${"%.2f".format(reply.freshExplicit)}${if (scrolled) " scrolled" else ""}${if (outcome is WatcherCore.Outcome.Block) " BLOCK" else ""} ($app)"
            }
        }
        if (outcome is WatcherCore.Outcome.Block && !logOnly()) {
            onExplicit(app, outcome.label, outcome.score, outcome.single)
        }
        if (reply != null && checksPrivateTabs(app)) {
            if (WatcherCore.mightBeWithheld(reply)) checkWithheld(app, h) else core.withheldSeen(app, false, front)
        }
        // Next look paced from now, not from the tick that started this one. Not for a lost look
        // (null): that is also how an unbind inside a tick reports, and the tick schedules itself.
        if (reply != null) {
            h.removeCallbacks(tick)
            h.postDelayed(tick, core.nextDelayMs(fullSpeed(app)))
        }
    }

    /**
     * A flat screen with no picture in a browser that only shows us the site name: is it a private
     * tab hidden from screenshots? Asked of Android itself, which answers exactly from Android 14
     * (the only versions where these browsers are let through at all; see
     * BrowserClassifier.allowedByImageCheck). Asked a moment later, because Android refuses
     * screenshots requested too close together.
     */
    private fun checkWithheld(app: String, h: Handler) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        h.postDelayed({
            val windowId = try { service.rootInActiveWindow?.windowId } catch (e: RuntimeException) { null } ?: return@postDelayed
            service.takeScreenshotOfWindow(windowId, { h.post(it) }, object : AccessibilityService.TakeScreenshotCallback {
                override fun onSuccess(screenshot: AccessibilityService.ScreenshotResult) {
                    screenshot.hardwareBuffer.close()
                    core.withheldSeen(app, false, foregroundApp())
                }

                override fun onFailure(errorCode: Int) {
                    if (errorCode == AccessibilityService.ERROR_TAKE_SCREENSHOT_SECURE_WINDOW &&
                        core.withheldSeen(app, true, foregroundApp())
                    ) onWithheld(app)
                }
            })
        }, WINDOW_CHECK_DELAY_MS)
    }

    /**
     * Normally [AdultScoring.frameScore]. DEBUG BUILDS ONLY, for testing the whole chain with a
     * harmless picture: `adb shell setprop log.tag.BF_VISION_TEST VERBOSE` makes a clearly visible
     * face count as explicit (off again with INFO, or a reboot). A release build has no such switch.
     */
    private fun scoreOf(scores: FloatArray): Float {
        if (BuildConfig.DEBUG && Log.isLoggable("BF_VISION_TEST", Log.VERBOSE)) {
            val face = maxOf(scores[NudeNetLabels.ALL.indexOf("FACE_FEMALE")], scores[NudeNetLabels.ALL.indexOf("FACE_MALE")])
            if (face >= TEST_FACE_SCORE) return face
        }
        return AdultScoring.frameScore(scores)
    }

    /**
     * DEBUG BUILDS ONLY: `adb shell setprop log.tag.BF_VISION_LOGONLY VERBOSE` keeps looking and
     * logging scores but never blocks, for measuring. A release build has no such switch.
     */
    private fun logOnly(): Boolean = BuildConfig.DEBUG && Log.isLoggable("BF_VISION_LOGONLY", Log.VERBOSE)

    private companion object {
        const val TAG = "ScreenWatcher"
        const val TEST_FACE_SCORE = 0.6f
        const val WINDOW_CHECK_DELAY_MS = 450L
    }
}
