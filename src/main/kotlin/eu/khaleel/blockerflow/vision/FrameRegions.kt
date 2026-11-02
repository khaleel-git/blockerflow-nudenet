package eu.khaleel.blockerflow.vision

/** A rectangle of the screenshot to look at, in screenshot pixels. */
data class Region(val left: Int, val top: Int, val width: Int, val height: Int)

/**
 * Which parts of a screenshot to run the model on.
 *
 * The model sees 320 x 320. A whole phone screen squeezed into that is about 144 pixels wide, so
 * a photo inside a chat shrinks to a thumbnail the model cannot read. The screen is therefore
 * also cut into overlapping squares along its long side, each seen at full model resolution.
 */
object FrameRegions {

    /**
     * @param tiles false looks at the whole screen only (one model run); true adds the squares.
     * @param fine also adds a grid of squares half as wide, for a classifier that sees the whole
     *   of whatever it is given: a picture inside a feed fills a small square far better than a
     *   screen-wide one, where text and buttons around it drown it out.
     */
    fun forScreen(width: Int, height: Int, tiles: Boolean, fine: Boolean = false): List<Region> {
        require(width > 0 && height > 0)
        val whole = Region(0, 0, width, height)
        if (!tiles) return listOf(whole)
        val short = minOf(width, height)
        val long = maxOf(width, height)
        // Close to square already: the whole frame loses little.
        if (long < short * 1.3f) return listOf(whole)

        val count = (long + short - 1) / short            // squares needed to cover the long side
        val step = if (count > 1) (long - short).toFloat() / (count - 1) else 0f
        val squares = (0 until count).map { i ->
            val offset = (i * step).toInt()
            if (height >= width) Region(0, offset, short, short) else Region(offset, 0, short, short)
        }
        if (!fine) return listOf(whole) + squares

        val side = short / 2
        val across = (short + side - 1) / side            // 2 squares side by side
        val down = (long + side - 1) / side
        val acrossStep = if (across > 1) (short - side).toFloat() / (across - 1) else 0f
        val downStep = if (down > 1) (long - side).toFloat() / (down - 1) else 0f
        val grid = (0 until down).flatMap { row ->
            (0 until across).map { col ->
                val a = (col * acrossStep).toInt()
                val b = (row * downStep).toInt()
                if (height >= width) Region(a, b, side, side) else Region(b, a, side, side)
            }
        }
        return listOf(whole) + squares + grid
    }
}
