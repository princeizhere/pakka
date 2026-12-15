package app.pakka.core.geometry

import kotlin.math.abs
import kotlin.math.hypot

data class Pt(val x: Double, val y: Double) {
    fun dist(o: Pt) = hypot(x - o.x, y - o.y)
}

/**
 * A 3×3 projective transform, solved exactly from 4 point pairs. Used to draw the cheque's field
 * boxes on the paper as the phone moves: unit cheque coordinates → camera image coordinates.
 */
class Homography private constructor(private val h: DoubleArray) {

    fun map(x: Double, y: Double): Pt {
        val w = h[6] * x + h[7] * y + h[8]
        return Pt((h[0] * x + h[1] * y + h[2]) / w, (h[3] * x + h[4] * y + h[5]) / w)
    }

    companion object {
        /** Unit square corners in the order TL, TR, BR, BL. */
        val UNIT = listOf(Pt(0.0, 0.0), Pt(1.0, 0.0), Pt(1.0, 1.0), Pt(0.0, 1.0))

        /** Solve H with H·src[i] = dst[i]. Returns null for degenerate quads. */
        fun fromPoints(src: List<Pt>, dst: List<Pt>): Homography? {
            require(src.size == 4 && dst.size == 4)
            val a = Array(8) { DoubleArray(9) }
            for (i in 0 until 4) {
                val (x, y) = src[i]; val (u, v) = dst[i]
                a[2 * i] = doubleArrayOf(x, y, 1.0, 0.0, 0.0, 0.0, -u * x, -u * y, u)
                a[2 * i + 1] = doubleArrayOf(0.0, 0.0, 0.0, x, y, 1.0, -v * x, -v * y, v)
            }
            // Gaussian elimination with partial pivoting on the augmented 8×9 system.
            for (c in 0 until 8) {
                val p = (c until 8).maxBy { abs(a[it][c]) }
                if (abs(a[p][c]) < 1e-12) return null
                val t = a[c]; a[c] = a[p]; a[p] = t
                for (r in 0 until 8) if (r != c) {
                    val f = a[r][c] / a[c][c]
                    for (k in c until 9) a[r][k] -= f * a[c][k]
                }
            }
            return Homography(DoubleArray(9) { i -> if (i == 8) 1.0 else a[i][8] / a[i][i] })
        }

        fun unitTo(quad: List<Pt>) = fromPoints(UNIT, quad)
    }
}

object Quads {
    /** Order 4 corners as TL, TR, BR, BL (by x+y and y−x), the convention the overlay uses. */
    fun order(p: List<Pt>): List<Pt> {
        require(p.size == 4)
        val tl = p.minBy { it.x + it.y }
        val br = p.maxBy { it.x + it.y }
        val tr = p.minBy { it.y - it.x }
        val bl = p.maxBy { it.y - it.x }
        return if (setOf(tl, tr, br, bl).size == 4) listOf(tl, tr, br, bl) else p
    }

    /** Shoelace area. */
    fun area(q: List<Pt>): Double {
        var s = 0.0
        for (i in q.indices) { val a = q[i]; val b = q[(i + 1) % q.size]; s += a.x * b.y - b.x * a.y }
        return abs(s) / 2
    }

    /** Long side / short side, averaged over opposite edges. */
    fun aspect(q: List<Pt>): Double {
        val top = q[0].dist(q[1]); val bottom = q[3].dist(q[2])
        val left = q[0].dist(q[3]); val right = q[1].dist(q[2])
        val w = (top + bottom) / 2; val h = (left + right) / 2
        return maxOf(w, h) / minOf(w, h).coerceAtLeast(1e-9)
    }
}

/**
 * Steadies the tracked quad across frames so the overlay doesn't jitter, without lagging when the
 * paper really moves: small motion is smoothed, a big jump snaps. A few missed frames keep the last
 * quad; after that tracking is reported lost.
 */
class QuadSmoother(
    private val alpha: Double = 0.45,
    /** Corner movement (fraction of image diagonal, 0..1 coordinates) treated as a real move. */
    private val snap: Double = 0.08,
    private val holdFrames: Int = 4,
) {
    private var cur: List<Pt>? = null
    private var missed = 0

    fun update(q: List<Pt>?): List<Pt>? {
        if (q == null) {
            if (++missed > holdFrames) cur = null
            return cur
        }
        missed = 0
        val o = Quads.order(q)
        val prev = cur
        cur = if (prev == null || o.indices.any { o[it].dist(prev[it]) > snap }) o
        else o.indices.map { i -> Pt(prev[i].x + alpha * (o[i].x - prev[i].x), prev[i].y + alpha * (o[i].y - prev[i].y)) }
        return cur
    }

    fun reset() { cur = null; missed = 0 }
}
