package app.pakka.vision

import android.graphics.Bitmap
import app.pakka.core.cheque.NRect
import app.pakka.core.vision.GlyphBox
import app.pakka.core.vision.GlyphRow
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Rect
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/**
 * Prepares digits written one per box (cheque dates, slip account numbers) for OCR.
 *
 * Text recognisers look for words, so widely spaced digits separated by printed box lines are
 * often skipped. This keeps only the pen strokes, drops the box lines and the small DDMMYYYY
 * legend, and sets the digits side by side so they read as one number.
 */
object BoxedDigits {

    /** The digits of [region] as a tight strip on white, or null if no row of digits is found. */
    fun strip(image: Bitmap, region: NRect): Bitmap? {
        if (!OpenCVLoader.initLocal()) return null
        val rgba = Mat(); Utils.bitmapToMat(image, rgba)
        val gray = Mat(); Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
        rgba.release()
        val x0 = (region.left * gray.cols()).toInt().coerceIn(0, gray.cols() - 2)
        val y0 = (region.top * gray.rows()).toInt().coerceIn(0, gray.rows() - 2)
        val x1 = (region.right * gray.cols()).toInt().coerceIn(x0 + 1, gray.cols())
        val y1 = (region.bottom * gray.rows()).toInt().coerceIn(y0 + 1, gray.rows())
        val crop = gray.submat(Rect(x0, y0, x1 - x0, y1 - y0))
        val ink = inkMask(crop)
        try {
            removeRules(ink)
            val digits = GlyphRow.digits(components(ink))
            return if (digits.size < MIN_DIGITS) null else compose(crop, ink, digits)
        } finally {
            ink.release(); crop.release(); gray.release()
        }
    }

    /** Pen strokes only: pixels at least halfway between the paper and the darkest ink. */
    private fun inkMask(crop: Mat): Mat {
        val px = ByteArray(crop.rows() * crop.cols())
        val packed = crop.clone()   // a submat isn't contiguous in memory
        packed.get(0, 0, px)
        packed.release()
        val hist = IntArray(256)
        px.forEach { hist[it.toInt() and 0xFF]++ }
        val paper = percentile(hist, px.size, 0.5)
        val pen = percentile(hist, px.size, 0.01)
        return Mat().also { Imgproc.threshold(crop, it, (paper + pen) / 2.0, 255.0, Imgproc.THRESH_BINARY_INV) }
    }

    private fun percentile(hist: IntArray, total: Int, p: Double): Int {
        var acc = 0
        for (i in hist.indices) { acc += hist[i]; if (acc >= total * p) return i }
        return 255
    }

    /** Erase long horizontal lines: box tops and bottoms printed as dark as the pen. */
    private fun removeRules(mask: Mat) {
        val length = (mask.cols() * 0.2).coerceAtLeast(20.0)
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(length, 1.0))
        val lines = Mat()
        Imgproc.morphologyEx(mask, lines, Imgproc.MORPH_OPEN, kernel)
        Core.subtract(mask, lines, mask)
        kernel.release(); lines.release()
    }

    private fun components(mask: Mat): List<GlyphBox> {
        val labels = Mat(); val stats = Mat(); val centroids = Mat()
        try {
            val n = Imgproc.connectedComponentsWithStats(mask, labels, stats, centroids)
            val row = IntArray(5)
            return (1 until n).mapNotNull { i ->   // 0 is the background
                stats.get(i, 0, row)
                if (row[4] < MIN_PIXELS) null else GlyphBox(row[0], row[1], row[0] + row[2], row[1] + row[3])
            }
        } finally {
            labels.release(); stats.release(); centroids.release()
        }
    }

    /** Copy each digit's own pixels (nothing from the box around it) next to the previous one. */
    private fun compose(crop: Mat, mask: Mat, digits: List<GlyphBox>): Bitmap {
        val top = digits.minOf { it.top }
        val height = digits.maxOf { it.bottom } - top
        val gap = (height * 0.28).toInt().coerceAtLeast(2)
        val margin = height / 2
        val canvas = Mat(height + 2 * margin, digits.sumOf { it.width + gap } + 2 * margin, CvType.CV_8UC1, Scalar(255.0))
        // Grow the mask slightly so the soft edges of each stroke come along.
        val soft = Mat()
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0))
        Imgproc.dilate(mask, soft, kernel)
        var x = margin
        for (g in digits) {
            val from = Rect(g.left, g.top, g.width, g.height)
            val to = Rect(x, margin + g.top - top, g.width, g.height)
            val src = crop.submat(from); val m = soft.submat(from); val dst = canvas.submat(to)
            src.copyTo(dst, m)
            src.release(); m.release(); dst.release()
            x += g.width + gap
        }
        val scale = TARGET_HEIGHT / height.toDouble()
        val big = Mat()
        Imgproc.resize(canvas, big, Size(), scale, scale, Imgproc.INTER_CUBIC)
        val out = Bitmap.createBitmap(big.cols(), big.rows(), Bitmap.Config.ARGB_8888)
        Utils.matToBitmap(big, out)
        canvas.release(); soft.release(); kernel.release(); big.release()
        return out
    }

    private const val MIN_DIGITS = 4
    private const val MIN_PIXELS = 12
    private const val TARGET_HEIGHT = 72
}
