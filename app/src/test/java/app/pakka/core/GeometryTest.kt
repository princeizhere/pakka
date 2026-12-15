package app.pakka.core

import app.pakka.core.geometry.Homography
import app.pakka.core.geometry.Pt
import app.pakka.core.geometry.QuadSmoother
import app.pakka.core.geometry.Quads
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeometryTest {
    private val tilted = listOf(Pt(0.12, 0.30), Pt(0.90, 0.26), Pt(0.93, 0.66), Pt(0.10, 0.70))

    @Test fun homographyMapsCornersExactly() {
        val h = Homography.unitTo(tilted)!!
        Homography.UNIT.forEachIndexed { i, p ->
            val m = h.map(p.x, p.y)
            assertEquals(tilted[i].x, m.x, 1e-9); assertEquals(tilted[i].y, m.y, 1e-9)
        }
    }

    @Test fun homographyKeepsStraightLinesAndCentre() {
        val h = Homography.unitTo(tilted)!!
        // The centre of the unit square maps to the intersection of the quad's diagonals.
        val c = h.map(0.5, 0.5)
        val (a, b, cc, d) = tilted
        // Point on diagonal a→cc and b→d: check collinearity via cross products.
        fun cross(p: Pt, q: Pt, r: Pt) = (q.x - p.x) * (r.y - p.y) - (q.y - p.y) * (r.x - p.x)
        assertEquals(0.0, cross(a, cc, c), 1e-9)
        assertEquals(0.0, cross(b, d, c), 1e-9)
    }

    @Test fun degenerateQuadIsRejected() {
        assertNull(Homography.unitTo(listOf(Pt(0.0, 0.0), Pt(1.0, 0.0), Pt(2.0, 0.0), Pt(3.0, 0.0))))
    }

    @Test fun ordersShuffledCorners() {
        val o = Quads.order(listOf(tilted[2], tilted[0], tilted[3], tilted[1]))
        assertEquals(tilted, o)
    }

    @Test fun aspectOfAChequeIsAboutTwoPointTwo() {
        val q = listOf(Pt(0.0, 0.0), Pt(2.2, 0.0), Pt(2.2, 1.0), Pt(0.0, 1.0))
        assertEquals(2.2, Quads.aspect(q), 1e-9)
        assertEquals(2.2, Quads.area(q), 1e-9)
    }

    @Test fun smootherDampsJitterButSnapsToRealMoves() {
        val s = QuadSmoother()
        s.update(tilted)
        val jitter = tilted.map { Pt(it.x + 0.01, it.y) }
        val smoothed = s.update(jitter)!!
        assertTrue(smoothed[0].x > tilted[0].x && smoothed[0].x < jitter[0].x)
        val moved = tilted.map { Pt(it.x + 0.2, it.y) }
        assertEquals(Quads.order(moved), s.update(moved))
    }

    @Test fun smootherHoldsBrieflyThenLoses() {
        val s = QuadSmoother(holdFrames = 2)
        s.update(tilted)
        assertNotNull(s.update(null)); assertNotNull(s.update(null))
        assertNull(s.update(null))
    }
}
