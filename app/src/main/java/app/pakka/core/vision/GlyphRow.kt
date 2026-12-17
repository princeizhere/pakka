package app.pakka.core.vision

import kotlin.math.max
import kotlin.math.min

/** Pixel bounds of one connected pen stroke (right and bottom exclusive). */
data class GlyphBox(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top
    val centerY get() = (top + bottom) / 2

    fun union(o: GlyphBox) = GlyphBox(min(left, o.left), min(top, o.top), max(right, o.right), max(bottom, o.bottom))
}

/** Picks the row of handwritten digits out of all the marks found around a set of boxes. */
object GlyphRow {

    /**
     * The digits, left to right. Anything much shorter than a digit (the printed legend, a label,
     * specks), much taller (a box side) or much wider (a leftover rule) is dropped, and strokes
     * stacked over each other, such as the separate bar of a "5", are joined into one digit.
     */
    fun digits(marks: List<GlyphBox>): List<GlyphBox> {
        val plausible = marks.filter { it.width <= it.height * MAX_WIDTH_RATIO }
        if (plausible.isEmpty()) return emptyList()
        // Box sides are slivers; digits set the scale. A "1" is thin too, but never the only shape.
        val shaped = plausible.filter { it.width >= it.height * 0.25 }.map { it.height }.sorted()
        if (shaped.isEmpty()) return emptyList()
        val digitHeight = shaped[(shaped.size * 0.75).toInt().coerceAtMost(shaped.lastIndex)]
        val bodies = plausible.filter { it.height >= digitHeight * 0.6 && it.height <= digitHeight * 1.45 }
        if (bodies.isEmpty()) return emptyList()
        val rowY = bodies.map { it.centerY }.sorted()[bodies.size / 2]
        val row = bodies.filter { kotlin.math.abs(it.centerY - rowY) < digitHeight * 0.6 }
        val parts = marks.filter { m ->
            m !in row && m.height < digitHeight * 0.6 && m.width <= digitHeight &&
                row.any { overlap(it, m) > 0.5 && m.top >= it.top - digitHeight * 0.3 && m.bottom <= it.bottom + digitHeight * 0.1 }
        }
        return merge((row + parts).sortedBy { it.left })
    }

    private fun merge(sorted: List<GlyphBox>): List<GlyphBox> {
        val out = mutableListOf<GlyphBox>()
        for (g in sorted) {
            val last = out.lastOrNull()
            if (last != null && overlap(last, g) > 0.5) out[out.lastIndex] = last.union(g) else out += g
        }
        return out
    }

    /** Horizontal overlap as a share of the narrower mark. */
    private fun overlap(a: GlyphBox, b: GlyphBox): Double =
        (min(a.right, b.right) - max(a.left, b.left)).toDouble() / min(a.width, b.width).coerceAtLeast(1)

    private const val MAX_WIDTH_RATIO = 1.3
}
