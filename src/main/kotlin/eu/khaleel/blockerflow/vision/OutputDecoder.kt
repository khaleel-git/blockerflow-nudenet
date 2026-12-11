package eu.khaleel.blockerflow.vision

/**
 * Reads the detector's raw output.
 *
 * A YOLOv8 export emits `[1, 4 + classes, anchors]`: for every anchor, a box (4 numbers) and one
 * score per class. Whether the screen is explicit does not need the boxes, or the usual
 * non-maximum suppression: it is enough to know the best score each class reached at any anchor.
 */
object OutputDecoder {

    private const val BOX_VALUES = 4

    /**
     * @param output the tensor's values in row-major order.
     * @param dims the tensor's shape. Both `[1, 4 + classes, anchors]` and the transposed
     *   `[1, anchors, 4 + classes]` are accepted; the class axis is the short one.
     * @return best score per class, length [classCount].
     */
    fun maxPerClass(output: FloatArray, dims: LongArray, classCount: Int): FloatArray {
        require(dims.size == 3 && dims[0] == 1L) { "unexpected output shape ${dims.toList()}" }
        val a = dims[1].toInt()
        val b = dims[2].toInt()
        val fields = BOX_VALUES + classCount
        val best = FloatArray(classCount)
        when (fields) {
            a -> {                                   // [1, fields, anchors]
                for (c in 0 until classCount) {
                    val row = (BOX_VALUES + c) * b
                    var max = 0f
                    for (i in 0 until b) {
                        val v = output[row + i]
                        if (v > max) max = v
                    }
                    best[c] = max
                }
            }
            b -> {                                   // [1, anchors, fields]
                for (i in 0 until a) {
                    val row = i * b + BOX_VALUES
                    for (c in 0 until classCount) {
                        val v = output[row + c]
                        if (v > best[c]) best[c] = v
                    }
                }
            }
            else -> throw IllegalArgumentException("output shape ${dims.toList()} has no axis of $fields")
        }
        return best
    }

    /**
     * The box (centre x, centre y, width, height, in model pixels) of the anchor where [classIndex]
     * scored best: where in the picture the model saw it.
     */
    fun bestBox(output: FloatArray, dims: LongArray, classCount: Int, classIndex: Int): FloatArray {
        require(dims.size == 3 && dims[0] == 1L) { "unexpected output shape ${dims.toList()}" }
        val a = dims[1].toInt()
        val b = dims[2].toInt()
        val fields = BOX_VALUES + classCount
        var bestAnchor = 0
        var bestScore = -1f
        return when (fields) {
            a -> {                                   // [1, fields, anchors]
                val row = (BOX_VALUES + classIndex) * b
                for (i in 0 until b) if (output[row + i] > bestScore) { bestScore = output[row + i]; bestAnchor = i }
                FloatArray(BOX_VALUES) { k -> output[k * b + bestAnchor] }
            }
            b -> {                                   // [1, anchors, fields]
                for (i in 0 until a) { val v = output[i * b + BOX_VALUES + classIndex]; if (v > bestScore) { bestScore = v; bestAnchor = i } }
                FloatArray(BOX_VALUES) { k -> output[bestAnchor * b + k] }
            }
            else -> throw IllegalArgumentException("output shape ${dims.toList()} has no axis of $fields")
        }
    }
}
