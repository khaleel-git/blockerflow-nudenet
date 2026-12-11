package eu.khaleel.blockerflow.vision

import android.content.Context
import android.util.Log
import com.google.android.play.core.assetpacks.AssetPackManagerFactory
import java.io.File

/**
 * Where the NudeNet model comes from (owner, 2026-11-05: smaller Play download).
 *
 * 1. The app's own assets: debug builds carry it there (app/build.gradle.kts, sourceSets.debug).
 * 2. The "vision_model" asset pack that Play delivers right after the install (fast-follow,
 *    module :vision_model). Until it has arrived the image check simply waits; database
 *    blocking runs as always.
 *
 * If the pack is missing (Play has not fetched it yet, or it was cleared), [load] asks Play for it
 * and returns null. Play is asked again while the model is missing, after 1, 2, 4 ... up to 30
 * minutes ([ModelFetchPolicy]). `:vision` is only started once the model is here (LookGate.modelReady).
 */
object ModelSource {
    const val PACK = "vision_model"
    private const val TAG = "ModelSource"

    /**
     * Whether the model is on the phone, without reading it (main process, for the status line).
     * Asks Play for the pack if it is missing, like [load].
     */
    fun isAvailable(context: Context): Boolean {
        if (isBundled(context)) return true
        val manager = AssetPackManagerFactory.getInstance(context.applicationContext)
        val dir = try { manager.getPackLocation(PACK)?.assetsPath() } catch (e: RuntimeException) { null }
        if (dir != null && File(dir, NudeNetScorer.MODEL_ASSET).isFile) return true
        askPlay(context, manager)
        return false
    }

    @Volatile private var cachedAt = 0L
    @Volatile private var cachedAvailable = false

    /** [isAvailable], looked up at most every 30 seconds (the blocker asks on many events). */
    fun isAvailableCached(context: Context): Boolean {
        if (cachedAvailable) return true
        val now = android.os.SystemClock.elapsedRealtime()
        if (cachedAt == 0L || now - cachedAt > 30_000L) {
            cachedAt = now
            cachedAvailable = isAvailable(context)
        }
        return cachedAvailable
    }

    private fun isBundled(context: Context): Boolean = try {
        context.assets.list("vision")?.contains(NudeNetScorer.MODEL_ASSET.substringAfter('/')) == true
    } catch (e: java.io.IOException) {
        false
    }

    /**
     * Asks Play for the pack, at most as often as [ModelFetchPolicy] allows. When and how often it
     * asked is kept in a file shared by every process and kept across restarts (2026-12-01: kept in
     * memory, each of the app's processes asked on its own and asked again after every restart, and
     * HyperOS restarts them often), by wall clock; a clock set back counts as "just asked".
     */
    private fun askPlay(context: Context, manager: com.google.android.play.core.assetpacks.AssetPackManager) {
        val file = File(context.applicationContext.filesDir, ASKS_FILE)
        val (last, times) = ModelFetchPolicy.parse(try { file.readText() } catch (e: java.io.IOException) { "" })
        val now = System.currentTimeMillis()
        if (!ModelFetchPolicy.shouldAsk(last?.coerceAtMost(now), now, times)) return
        try { file.writeText("$now ${times + 1}") } catch (e: java.io.IOException) { return } // can't record it: don't ask unbounded
        Log.i(TAG, "Image model not on the phone yet; asking Play for the $PACK pack (request ${times + 1})")
        try { manager.fetch(listOf(PACK)) } catch (e: RuntimeException) {
            Log.w(TAG, "Could not ask Play for the image model (${e.javaClass.simpleName})")
        }
    }

    private const val ASKS_FILE = "model_pack_asks"

    /** The model's bytes, or null while it is not on the phone yet. */
    fun load(context: Context): ByteArray? {
        bundled(context)?.let { return it }
        val manager = AssetPackManagerFactory.getInstance(context.applicationContext)
        val dir = try { manager.getPackLocation(PACK)?.assetsPath() } catch (e: RuntimeException) { null }
        val file = dir?.let { File(it, NudeNetScorer.MODEL_ASSET) }
        if (file != null && file.isFile) return file.readBytes()
        askPlay(context, manager)
        return null
    }

    private fun bundled(context: Context): ByteArray? = try {
        context.assets.open(NudeNetScorer.MODEL_ASSET).use { it.readBytes() }
    } catch (e: java.io.IOException) {
        null
    }
}

/**
 * When to ask Play for the model pack again. Once per process was not enough (owner, 2026-11-10):
 * Play's handover right after an update can fail, and that first request then delivers nothing.
 */
object ModelFetchPolicy {
    const val RETRY_MS = 60_000L
    const val MAX_RETRY_MS = 30 * 60_000L

    /** The wait after the [timesAsked]-th request: doubles from a minute, at most half an hour (2026-11-13). */
    fun intervalMs(timesAsked: Int): Long =
        if (timesAsked <= 1) RETRY_MS else minOf(MAX_RETRY_MS, RETRY_MS shl minOf(timesAsked - 1, 10))

    /** Only once "Block explicit pictures" is on and the notice was accepted is the model fetched at all. */
    fun mayAsk(picturesOn: Boolean, consent: Boolean): Boolean = picturesOn && consent

    /** "<last asked, wall ms> <times asked>" from the asks file; (null, 0) when missing or broken. */
    fun parse(text: String): Pair<Long?, Int> = text.trim().split(' ').let { p ->
        val last = p.getOrNull(0)?.toLongOrNull(); val times = p.getOrNull(1)?.toIntOrNull()
        if (last == null || times == null || times < 0) null to 0 else last to times
    }

    fun shouldAsk(lastAskedAtMs: Long?, nowMs: Long, timesAsked: Int = 1): Boolean =
        lastAskedAtMs == null || nowMs - lastAskedAtMs >= intervalMs(timesAsked)
}

/** The model is not on the phone yet (the asset pack is still coming). */
class ModelNotReadyException : IllegalStateException("Image model not downloaded yet")
