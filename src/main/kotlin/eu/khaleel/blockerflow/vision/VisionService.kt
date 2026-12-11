package eu.khaleel.blockerflow.vision

import android.app.Application
import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.hardware.HardwareBuffer
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import android.os.SystemClock
import android.util.Log
import androidx.annotation.RequiresApi
import java.util.concurrent.atomic.AtomicInteger

/**
 * The `:vision` process: receives a screenshot from `:blocker`, scores it with NudeNet and sends
 * back 18 numbers. See [VisionProtocol].
 *
 * The model loads as soon as `:blocker` binds (so the first look is not slowed by it) and is
 * released when `:blocker` unbinds (screen off, or no covered app for a while), and the process
 * then ends so the memory goes back to the system ([endProcessIfIdle]). If Android kills
 * this process for memory, `:blocker` simply binds again on the next look.
 *
 * The screenshot is copied into this process's memory, scored and recycled. It is never written
 * anywhere and no part of it is logged.
 */
@RequiresApi(Build.VERSION_CODES.R)
class VisionService : Service() {

    private lateinit var worker: HandlerThread
    private lateinit var handler: Handler
    private lateinit var messenger: Messenger
    private var scorer: NudeNetScorer? = null
    private val looker = RegionLooker()

    override fun onCreate() {
        super.onCreate()
        alive.incrementAndGet()
        worker = HandlerThread("vision", android.os.Process.THREAD_PRIORITY_FOREGROUND).apply { start() }
        handler = Handler(worker.looper) { msg -> handle(msg); true }
        messenger = Messenger(handler)
        handler.post { loadModel() }
    }

    override fun onBind(intent: Intent?): IBinder = messenger.binder

    override fun onDestroy() {
        alive.decrementAndGet()
        handler.post {
            scorer?.close()
            scorer = null
            looker.forget()
            endProcessIfIdle()
        }
        worker.quitSafely()
        super.onDestroy()
    }

    /**
     * Ends `:vision` once the model is closed. Closing it frees ONNX Runtime's memory inside the
     * process, but Android keeps a cached process with all of it (~157 MB PSS measured on the
     * emulators, unchanged 30 s after screen off), so only ending the process gives it back.
     * Skipped if `:blocker` has already bound again (a new instance was created meanwhile); the
     * next bind starts a fresh process.
     */
    private fun endProcessIfIdle() {
        if (alive.get() > 0) return
        if (!Application.getProcessName().endsWith(":vision")) return
        Log.i(TAG, "Image model released; ending :vision")
        android.os.Process.killProcess(android.os.Process.myPid())
    }

    /** The guard refused the model in this process: not asked again on every look. */
    private var loadRefused = false

    private fun loadModel(): NudeNetScorer? {
        scorer?.let { return it }
        if (loadRefused) return null
        val version = runCatching {
            androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(packageManager.getPackageInfo(packageName, 0))
        }.getOrDefault(0L)
        val record = ModelLoadGuard.read(this)
        if (!ModelLoadGuard.mayTry(record, version, System.currentTimeMillis())) {
            Log.w(TAG, "Image model not loaded: loading it crashed twice on this phone, tried again in a day")
            loadRefused = true
            return null
        }
        val started = SystemClock.elapsedRealtime()
        return try {
            ModelLoadGuard.write(this, ModelLoadGuard.starting(record, version, System.currentTimeMillis()))
            NudeNetScorer(this).also {
                ModelLoadGuard.write(this, ModelLoadGuard.finished(version))
                scorer = it
                Log.i(TAG, "Image model ready on ${it.backend} in ${SystemClock.elapsedRealtime() - started} ms")
            }
        } catch (e: ModelNotReadyException) {
            ModelLoadGuard.write(this, ModelLoadGuard.finished(version)) // no load happened
            null // Play is still delivering the vision_model pack (ModelSource logs it once).
        } catch (e: Throwable) {
            ModelLoadGuard.write(this, ModelLoadGuard.finished(version)) // a caught failure is not a crash
            Log.e(TAG, "Image model could not be loaded (${e.javaClass.simpleName})")
            null
        }
    }

    private fun handle(msg: Message) {
        if (msg.what != VisionProtocol.MSG_SCORE) return
        val replyTo = msg.replyTo ?: return
        val data = msg.data.apply { classLoader = HardwareBuffer::class.java.classLoader }
        val buffer = frameOf(data)
        // A newer screenshot is already waiting: this one is stale (its caller gave up on it), so
        // skip it. Without this, one slow look made every later request wait behind the earlier
        // ones, each answer came too late, and the image check went quiet (device-found 2026-11-01).
        if (handler.hasMessages(VisionProtocol.MSG_SCORE)) {
            try { buffer?.close() } catch (_: Throwable) {}
            return
        }
        val started = SystemClock.elapsedRealtime()
        var result: LookResult? = null
        var flatMiddle = false
        var copyMs = 0L
        var prepMs = 0L
        var runMs = 0L
        try {
            val frame = buffer?.let { b ->
                Bitmap.wrapHardwareBuffer(b, null)?.let { hw -> hw.copy(Bitmap.Config.ARGB_8888, false).also { hw.recycle() } }
            }
            buffer?.close()
            copyMs = SystemClock.elapsedRealtime() - started
            val model = loadModel()
            if (frame != null && model != null) {
                try {
                    flatMiddle = middleIsOneColour(frame)
                    // Whole screen + screen-wide squares first; the grid of half-width squares after
                    // them is looked at only when those half see something (RegionLooker).
                    val regions = FrameRegions.forScreen(frame.width, frame.height, tiles = true, fine = true)
                    val coarseCount = FrameRegions.forScreen(frame.width, frame.height, tiles = true).size
                    result = looker.look(
                        regions, frame.width, frame.height,
                        { r -> val t = SystemClock.elapsedRealtime(); model.prepare(frame, r).also { prepMs += SystemClock.elapsedRealtime() - t } },
                        { px -> val t = SystemClock.elapsedRealtime(); model.run(px).also { runMs += SystemClock.elapsedRealtime() - t } },
                        coarseCount = coarseCount
                    )
                } finally {
                    frame.recycle()
                }
            }
        } catch (e: Throwable) {
            Log.e(TAG, "Look failed (${e.javaClass.simpleName})")
        } finally {
            try { buffer?.close() } catch (_: Throwable) {}
        }
        eu.khaleel.blockerflow.data.DiagnosticLog.i(TAG) {
            "scored ${result?.looked ?: 0}/${result?.regions ?: 0} regions in ${SystemClock.elapsedRealtime() - started} ms " +
                "(copy $copyMs, prepare $prepMs, model $runMs)"
        }
        val reply = Message.obtain(null, VisionProtocol.MSG_SCORES, msg.arg1, 0)
        reply.data = Bundle().apply {
            if (result != null) {
                putFloatArray(VisionProtocol.KEY_SCORES, result.scores)
                putInt(VisionProtocol.KEY_LOOKED, result.looked)
                putInt(VisionProtocol.KEY_REGIONS, result.regions)
                putFloat(VisionProtocol.KEY_FRESH_EXPLICIT, result.freshExplicit)
            }
            putLong(VisionProtocol.KEY_MS, SystemClock.elapsedRealtime() - started)
            putBoolean(VisionProtocol.KEY_FLAT_MIDDLE, flatMiddle)
        }
        try {
            replyTo.send(reply)
        } catch (e: RemoteException) {
            // :blocker is gone; nothing to tell.
        }
    }

    /** Whether the middle band of the screenshot is a single flat colour (see [ProtectedScreen]). */
    private fun middleIsOneColour(frame: Bitmap): Boolean {
        val top = (frame.height * ProtectedScreen.EDGE).toInt()
        val bottom = (frame.height * (1f - ProtectedScreen.EDGE)).toInt()
        val samples = IntArray(SAMPLE_COLUMNS * SAMPLE_ROWS)
        var n = 0
        for (row in 0 until SAMPLE_ROWS) {
            val y = top + (bottom - top) * row / SAMPLE_ROWS
            for (col in 0 until SAMPLE_COLUMNS) {
                samples[n++] = frame.getPixel(frame.width * col / SAMPLE_COLUMNS + frame.width / (2 * SAMPLE_COLUMNS), y)
            }
        }
        return ProtectedScreen.isOneFlatColour(samples)
    }

    @Suppress("DEPRECATION")
    private fun frameOf(data: Bundle): HardwareBuffer? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            data.getParcelable(VisionProtocol.KEY_FRAME, HardwareBuffer::class.java)
        } else {
            data.getParcelable(VisionProtocol.KEY_FRAME)
        }

    private companion object {
        const val TAG = "VisionService"

        /** VisionService instances created and not yet destroyed in this process. */
        val alive = AtomicInteger(0)
        const val SAMPLE_COLUMNS = 12
        const val SAMPLE_ROWS = 24
    }
}
