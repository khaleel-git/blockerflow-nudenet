package eu.khaleel.blockerflow.vision

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * Runs the NudeNet 320n detector (AGPL-3.0, notAI-tech; see NOTICE) on regions of a bitmap,
 * entirely on the phone. Lives only in the `:vision` process.
 *
 * Preprocessing follows NudeNet's own `_read_image`: pad the region to a square at the bottom and
 * right, resize to 320 x 320, scale to 0..1, RGB, channels first.
 *
 * Not thread safe: one worker thread calls [prepare] then [run].
 */
class NudeNetScorer(context: Context) : AutoCloseable {

    private val env: OrtEnvironment = OrtEnvironment.getEnvironment()
    private val session: OrtSession
    private val inputName: String

    /** Which backend the model ended up on, for the log. */
    val backend: String

    private val canvasBitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(canvasBitmap)
    // Filtered scaling: a whole screen shrinks about 3.4 times, and unfiltered (nearest pixel)
    // scaling turns fine detail into noise the model was never trained on.
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val pixels = IntArray(SIZE * SIZE)
    private val input: FloatBuffer =
        ByteBuffer.allocateDirect(3 * SIZE * SIZE * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    private val staging = FloatArray(3 * SIZE * SIZE)
    private var output = FloatArray(0)

    init {
        val model = ModelSource.load(context) ?: throw ModelNotReadyException()
        val options = OrtSession.SessionOptions().apply {
            // Four runtime threads that sleep instead of spinning while they wait. Device-measured on
            // the Xiaomi 23117RA68G (2026-11-01, behind the Gallery): one runtime thread took ~0.43 s
            // a region whatever XNNPACK was given (most of the model runs on the runtime's own
            // kernels); four took ~0.2 s. Spinning was slower there and burns CPU while waiting.
            setIntraOpNumThreads(THREADS)
            addConfigEntry("session.intra_op.allow_spinning", "0")
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        }
        backend = try {
            options.addXnnpack(mapOf("intra_op_num_threads" to THREADS.toString()))
            "xnnpack"
        } catch (e: Throwable) {
            "cpu (${e.javaClass.simpleName})"
        }
        session = env.createSession(model, options)
        inputName = session.inputNames.first()
    }

    /**
     * Draws [region] of [frame] as the model will see it.
     * @return the 320 x 320 pixels, row by row. The array is reused by the next call.
     */
    fun prepare(frame: Bitmap, region: Region): IntArray {
        val scale = SIZE.toFloat() / maxOf(region.width, region.height)
        val w = (region.width * scale).toInt().coerceIn(1, SIZE)
        val h = (region.height * scale).toInt().coerceIn(1, SIZE)
        canvas.drawColor(Color.BLACK)                      // the padding
        canvas.drawBitmap(
            frame,
            Rect(region.left, region.top, region.left + region.width, region.top + region.height),
            Rect(0, 0, w, h),
            paint
        )
        canvasBitmap.getPixels(pixels, 0, SIZE, 0, 0, SIZE, SIZE)
        return pixels
    }

    /** @return the best score each class reached, in [NudeNetLabels.ALL] order. */
    fun run(prepared: IntArray): FloatArray {
        val plane = SIZE * SIZE
        // Filled in a plain array, then copied into the native buffer in one call: 307,200 single
        // put() calls into a direct buffer took about half a second per region on the Xiaomi
        // (device-measured 2026-11-01), more than the model itself.
        val planes = staging
        for (i in 0 until plane) {
            val p = prepared[i]
            planes[i] = ((p shr 16) and 0xFF) * INV_255
            planes[plane + i] = ((p shr 8) and 0xFF) * INV_255
            planes[2 * plane + i] = (p and 0xFF) * INV_255
        }
        input.clear()
        input.put(planes)
        input.rewind()
        OnnxTensor.createTensor(env, input, longArrayOf(1, 3, SIZE.toLong(), SIZE.toLong())).use { tensor ->
            session.run(mapOf(inputName to tensor)).use { result ->
                val out = result[0] as OnnxTensor
                val buffer = out.floatBuffer
                if (output.size != buffer.remaining()) output = FloatArray(buffer.remaining())
                buffer.get(output)
                val shape = out.info.shape
                val scores = OutputDecoder.maxPerClass(output, shape, NudeNetLabels.ALL.size)
                // An exposed-body hit on flat interface (an icon tile) does not count (PhotoLikeness.boxLooksLikePhoto).
                for ((i, label) in NudeNetLabels.ALL.withIndex()) {
                    if (scores[i] < BOX_CHECK_FROM || (label !in NudeNetLabels.EXPLICIT && label !in NudeNetLabels.NUDITY)) continue
                    val box = OutputDecoder.bestBox(output, shape, NudeNetLabels.ALL.size, i)
                    if (!PhotoLikeness.boxLooksLikePhoto(prepared, SIZE, box[0], box[1], box[2], box[3])) scores[i] = 0f
                }
                return scores
            }
        }
    }

    override fun close() {
        session.close()
        canvasBitmap.recycle()
    }

    companion object {
        const val MODEL_ASSET = "vision/nudenet_320n.onnx"
        const val SIZE = 320
        /** Below this an exposed-body score cannot block anyway; its box is not looked at. */
        private const val BOX_CHECK_FROM = 0.5f
        private const val INV_255 = 1f / 255f
        // Four of the phone's eight cores. Two were not enough in the background, where Android
        // gives the app the slower cores at reduced speed (prototype, Redmi Note 13 Pro).
        const val THREADS = 4
    }
}
