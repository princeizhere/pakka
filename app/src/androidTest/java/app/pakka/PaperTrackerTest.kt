package app.pakka

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.pakka.agent.CheckAgent
import app.pakka.agent.Tracer
import app.pakka.core.geometry.Pt
import app.pakka.vision.ChequeReader
import app.pakka.vision.ImageSource
import app.pakka.vision.PaperTracker
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Rect
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.geometry.Geometry
import org.opencv.imgproc.Imgproc
import java.time.LocalDate

/** Tracking accuracy on rendered photos of a tilted cheque on a desk, where the true corners are known. */
@RunWith(AndroidJUnit4::class)
class PaperTrackerTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var tracker: PaperTracker

    @Before fun setUp() {
        assertTrue(OpenCVLoader.initLocal())
        tracker = PaperTracker(context)
    }

    private val tilted = listOf(Pt(0.10, 0.36), Pt(0.88, 0.40), Pt(0.93, 0.62), Pt(0.07, 0.59))
    private fun List<Pt>.shift(dx: Double, dy: Double) = map { Pt(it.x + dx, it.y + dy) }

    /** A portrait photo of the correct specimen with its corners at [quad] (0..1), on a grainy brown desk. */
    private fun photo(quad: List<Pt>, w: Int = PHOTO_W, h: Int = PHOTO_H): Mat {
        val sample = context.assets.open("samples/cheque_ok.jpg").use(BitmapFactory::decodeStream)
        val cheque = Mat(); Utils.bitmapToMat(sample, cheque)
        val scene = Mat(h, w, cheque.type(), Scalar(96.0, 70.0, 48.0, 255.0))
        val noise = Mat(h, w, cheque.type())
        Core.randn(noise, 0.0, 6.0)
        Core.add(scene, noise, scene)
        val from = MatOfPoint2f(Point(0.0, 0.0), Point(cheque.cols() - 1.0, 0.0),
            Point(cheque.cols() - 1.0, cheque.rows() - 1.0), Point(0.0, cheque.rows() - 1.0))
        val to = MatOfPoint2f(*quad.map { Point(it.x * w, it.y * h) }.toTypedArray())
        val m = Geometry.getPerspectiveTransform(from, to)
        Imgproc.warpPerspective(cheque, scene, m, Size(w.toDouble(), h.toDouble()), Imgproc.INTER_AREA, Core.BORDER_TRANSPARENT)
        return scene
    }

    private fun feed(scene: Mat): PaperTracker.Track {
        val gray = Mat(); Imgproc.cvtColor(scene, gray, Imgproc.COLOR_RGBA2GRAY)
        tracker.processFrame(gray, 0)
        return tracker.track.value!!
    }

    /** Largest corner error as a share of the cheque's width. */
    private fun error(found: List<Pt>, truth: List<Pt>): Double {
        fun px(p: Pt) = Pt(p.x * PHOTO_W, p.y * PHOTO_H)
        return found.indices.maxOf { px(found[it]).dist(px(truth[it])) } / px(truth[0]).dist(px(truth[1]))
    }

    @Test fun locksOntoATiltedCheque() {
        val t = feed(photo(tilted))
        assertNotNull("paper not found", t.quad)
        val e = error(t.quad!!, tilted)
        Log.i("PakkaTest", "track.jpg tilt error %.2f%% in %d ms".format(e * 100, t.frameMs))
        assertTrue("corner error $e", e < 0.02)
    }

    @Test fun followsAMovingCheque() {
        var worst = 0.0
        for (i in 0..8) {
            val truth = tilted.shift(0.004 * i, 0.012 * i)
            val t = feed(photo(truth))
            assertNotNull("lost at frame $i", t.quad)
            worst = maxOf(worst, error(t.quad!!, truth))
        }
        Log.i("PakkaTest", "track.jpg moving worst error %.2f%%".format(worst * 100))
        assertTrue("worst corner error $worst", worst < 0.05)
    }

    @Test fun keepsTrackWhenAHandCoversACorner() {
        repeat(3) { feed(photo(tilted)) }
        val covered = photo(tilted)
        val hand = Rect((0.78 * PHOTO_W).toInt(), (0.52 * PHOTO_H).toInt(), (0.2 * PHOTO_W).toInt(), (0.2 * PHOTO_H).toInt())
        Imgproc.rectangle(covered, hand, Scalar(170.0, 125.0, 100.0, 255.0), -1)
        val t = feed(covered)
        assertEquals(PaperTracker.Source.FEATURES, t.source)
        val e = error(t.quad!!, tilted)
        Log.i("PakkaTest", "track.jpg covered corner error %.2f%%".format(e * 100))
        assertTrue("corner error $e", e < 0.03)
    }

    /** What the camera button does: flatten the tracked paper, then run the normal check. */
    @Test fun tiltedPhotoIsFlattenedAndReadCorrectly() = runBlocking {
        val scene = photo(tilted, 1440, 2560)
        val quad = feed(photo(tilted)).quad!!
        val shot = Bitmap.createBitmap(scene.cols(), scene.rows(), Bitmap.Config.ARGB_8888)
        Utils.matToBitmap(scene, shot)
        val flat = PaperTracker.warp(shot, quad)!!
        val reader = ChequeReader()
        val today = LocalDate.of(2026, 12, 15)
        val r = CheckAgent(context, reader).run(ImageSource.FromBitmap(flat), null, Tracer(), today)
        reader.close()
        Log.i("PakkaTest", "photo.jpg ${r.reading} ${r.verdict.findings.map { it.code }}")
        assertEquals(47_850L, r.verdict.figuresValue)
        assertEquals(47_850L, r.verdict.wordsValue)
        assertEquals(today, r.verdict.date)
        assertTrue("${r.verdict.findings}", r.verdict.errors.isEmpty())
    }

    private companion object {
        const val PHOTO_W = 720
        const val PHOTO_H = 1280
    }
}
