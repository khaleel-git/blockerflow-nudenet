package eu.khaleel.blockerflow.vision

/**
 * A 64-bit picture of a region (8 x 8 cells, each brighter or darker than the region's average),
 * so a region that has not changed since the last look can reuse its last scores instead of
 * running the model again. Reading a chat or looking at one photo then costs a screenshot and
 * this hash, not a model run.
 */
object RegionFingerprint {
    private const val CELLS = 8

    /** @param argb a square region, row by row (the model's 320 x 320 input). */
    fun of(argb: IntArray): Long {
        val side = kotlin.math.sqrt(argb.size.toDouble()).toInt()
        require(side * side == argb.size && side >= CELLS)
        val sums = LongArray(CELLS * CELLS)
        for (y in 0 until side) {
            val cy = y * CELLS / side
            for (x in 0 until side) {
                val p = argb[y * side + x]
                val luma = ((p shr 16) and 0xFF) * 3 + ((p shr 8) and 0xFF) * 6 + (p and 0xFF)
                sums[cy * CELLS + x * CELLS / side] += luma.toLong()
            }
        }
        val mean = sums.sum() / sums.size
        var bits = 0L
        for (i in sums.indices) if (sums[i] > mean) bits = bits or (1L shl i)
        return bits
    }

    /** Same picture, allowing for a little noise (a blinking cursor, a clock). */
    fun same(a: Long, b: Long): Boolean = java.lang.Long.bitCount(a xor b) <= 2
}
