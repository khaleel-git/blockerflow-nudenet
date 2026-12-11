package eu.khaleel.blockerflow.vision

import android.content.Context
import java.io.File

/**
 * Stops loading the model on a phone where loading it crashes the vision process (Play vitals
 * 2026-11-16: a Nokia C30, 32-bit ARM, SIGBUS inside OrtSession, 293 times from one user). A native
 * crash cannot be caught, so a load is written down before it starts and cleared when it finishes;
 * one that never finished crashed. After [MAX_FAILED] the model is tried once a day, and again
 * after an app update (a new ONNX Runtime may work).
 */
object ModelLoadGuard {
    const val MAX_FAILED = 2

    /**
     * After [MAX_FAILED] the model is tried once more a day later: Android can also kill the
     * process in the middle of a load (low memory, the app swiped away), which looks the same.
     */
    const val RETRY_AFTER_MS = 24 * 60 * 60 * 1000L

    fun mayTry(stored: String?, version: Long, now: Long): Boolean {
        val r = parse(stored) ?: return true
        return r.version != version || r.count < MAX_FAILED || now - r.at >= RETRY_AFTER_MS
    }

    /** The record to write just before a load. */
    fun starting(stored: String?, version: Long, now: Long): String {
        val count = parse(stored)?.takeIf { it.version == version }?.count ?: 0
        return "$version:${count + 1}:$now"
    }

    /** The record to write once a load has finished. */
    fun finished(version: Long): String = "$version:0:0"

    private class Record(val version: Long, val count: Int, val at: Long)

    /** "version:unfinished loads:time of the last start"; anything else is no record. */
    private fun parse(stored: String?): Record? {
        val parts = stored?.split(':') ?: return null
        if (parts.size != 3) return null
        val v = parts[0].toLongOrNull() ?: return null
        val c = parts[1].toIntOrNull() ?: return null
        val t = parts[2].toLongOrNull() ?: return null
        return Record(v, c, t)
    }

    private fun file(context: Context) = File(context.noBackupFilesDir, "vision_model_loads")

    fun read(context: Context): String? = runCatching { file(context).readText() }.getOrNull()

    fun write(context: Context, record: String) {
        runCatching { file(context).writeText(record) }
    }
}
