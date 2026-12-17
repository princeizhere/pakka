package app.pakka.vision

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.util.Log
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import app.pakka.core.geometry.Pt
import app.pakka.core.geometry.QuadSmoother
import app.pakka.core.geometry.Quads
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfDMatch
import org.opencv.core.MatOfKeyPoint
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Size
import org.opencv.features.BFMatcher
import org.opencv.features.ORB
import org.opencv.geometry.Geometry
import org.opencv.imgproc.Imgproc

/**
 * Finds the paper in each camera frame so the guide boxes stick to it as the phone moves.
 *
 * 1. Edges: the largest convex 4-sided contour with a cheque-like shape.
 * 2. When the edges are lost for a frame (a hand over a corner, glare), ORB features matched
 *    against the last good frame carry the quad forward through a RANSAC homography.
 * 3. [QuadSmoother] removes jitter.
 *
 * Runs at most ~12 fps on a 480-px grayscale frame (320 px when the phone is warm), never touches
 * the LLM, and reports its own fps, per-frame time and process CPU share.
 */
class PaperTracker(context: Context) : ImageAnalysis.Analyzer {

    enum class Source { EDGES, FEATURES }

    data class Track(
        /** Corners TL, TR, BR, BL in 0..1 coordinates of the upright frame; null when lost. */
        val quad: List<Pt>?,
        val source: Source?,
        /** Upright frame aspect (width / height), to map onto the preview. */
        val frameAspect: Float,
        val fps: Float,
        val frameMs: Long,
        val cpuPercent: Float?,
        val workWidth: Int,
    )

    private val power = context.getSystemService(PowerManager::class.java)
    private val ready = OpenCVLoader.initLocal()
    private val smoother = QuadSmoother()
    private val orb by lazy { ORB.create(400) }
    private val matcher by lazy { BFMatcher.create(Core.NORM_HAMMING, true) }

    private val _track = MutableStateFlow<Track?>(null)
    val track: StateFlow<Track?> = _track

    @Volatile var lastQuad: List<Pt>? = null
        private set

    private var lastRun = 0L
    private var prevGray: Mat? = null
    private var prevKp: MatOfKeyPoint? = null
    private var prevDesc: Mat? = null
    private var prevQuadPx: List<Pt>? = null
    private var featureFrames = 0
    private val frameTimes = ArrayDeque<Long>()
    private var cpuT0 = Process.getElapsedCpuTime()
    private var wallT0 = SystemClock.elapsedRealtime()
    private var cpu: Float? = null

    /** Guards the native Mats: the screen can close (release) while a frame is still being processed. */
    private val lock = Any()
    private var released = false

    override fun analyze(image: ImageProxy) {
        image.use { img ->
            synchronized(lock) {
                val now = SystemClock.elapsedRealtime()
                if (ready && !released && now - lastRun >= MIN_INTERVAL_MS) {
                    lastRun = now
                    // One bad frame must not take the app down: the guide falls back to the fixed frame.
                    try { processFrame(lumaMat(img), img.imageInfo.rotationDegrees) } catch (e: Exception) { Log.w("Pakka", "Skipped a camera frame", e) }
                }
            }
        }
    }

    /** Track one upright-able grayscale frame. Takes ownership of [luma]. */
    internal fun processFrame(luma: Mat, rotationDegrees: Int) {
        val now = SystemClock.elapsedRealtime()

        val workWidth = if (hot()) 320 else 480
        val gray = upright(luma, rotationDegrees, workWidth)
        val w = gray.cols().toDouble(); val h = gray.rows().toDouble()

        var source: Source? = null
        var quadPx = findQuad(gray)
        if (quadPx != null) {
            source = Source.EDGES; featureFrames = 0
        } else if (prevQuadPx != null && featureFrames < MAX_FEATURE_FRAMES) {
            quadPx = carryWithFeatures(gray)
            if (quadPx != null) { source = Source.FEATURES; featureFrames++ }
        }
        remember(gray, quadPx)

        val smoothed = smoother.update(quadPx?.map { Pt(it.x / w, it.y / h) })
        lastQuad = smoothed
        val ms = SystemClock.elapsedRealtime() - now
        _track.value = Track(smoothed, if (smoothed == null) null else source ?: Source.FEATURES,
            (w / h).toFloat(), fps(now), ms, cpuShare(now), workWidth)
    }

    // ---------------------------------------------------------------- detection

    private fun findQuad(gray: Mat): List<Pt>? {
        val blur = Mat(); val edges = Mat(); val hierarchy = Mat()
        try {
            Imgproc.GaussianBlur(gray, blur, Size(5.0, 5.0), 0.0)
            Imgproc.Canny(blur, edges, 40.0, 120.0)
            Imgproc.dilate(edges, edges, Mat())
            val contours = ArrayList<MatOfPoint>()
            Imgproc.findContours(edges, contours, hierarchy, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)
            val frameArea = gray.cols().toDouble() * gray.rows()
            var best: List<Pt>? = null
            var bestArea = 0.0
            for (c in contours) {
                val area = Geometry.contourArea(c)
                if (area < frameArea * MIN_AREA || area <= bestArea) { c.release(); continue }
                val c2f = MatOfPoint2f(*c.toArray())
                val approx = MatOfPoint2f()
                Geometry.approxPolyDP(c2f, approx, 0.02 * Geometry.arcLength(c2f, true), true)
                val pts = approx.toArray()
                if (pts.size == 4 && Geometry.isContourConvex(MatOfPoint(*pts))) {
                    val q = Quads.order(pts.map { Pt(it.x, it.y) })
                    if (Quads.aspect(q) in MIN_ASPECT..MAX_ASPECT) { best = q; bestArea = area }
                }
                c2f.release(); approx.release(); c.release()
            }
            return best
        } finally {
            blur.release(); edges.release(); hierarchy.release()
        }
    }

    /** Follow the last good quad into this frame with ORB matches + RANSAC homography. */
    private fun carryWithFeatures(gray: Mat): List<Pt>? {
        val pg = prevGray ?: return null
        val pk = prevKp ?: return null
        val pd = prevDesc ?: return null
        val q = prevQuadPx ?: return null
        if (pd.empty() || pg.size() != gray.size()) return null
        val kp = MatOfKeyPoint(); val desc = Mat(); val matches = MatOfDMatch()
        try {
            orb.detectAndCompute(gray, Mat(), kp, desc)
            if (desc.empty()) return null
            matcher.match(pd, desc, matches)
            val m = matches.toArray().sortedBy { it.distance }.take(120)
            if (m.size < MIN_MATCHES) return null
            val a = pk.toArray(); val b = kp.toArray()
            val src = MatOfPoint2f(*m.map { a[it.queryIdx].pt }.toTypedArray())
            val dst = MatOfPoint2f(*m.map { b[it.trainIdx].pt }.toTypedArray())
            val mask = Mat()
            val hm = Geometry.findHomography(src, dst, Geometry.RANSAC, 4.0, mask)
            val inliers = Core.countNonZero(mask)
            src.release(); dst.release(); mask.release()
            if (hm.empty() || inliers < MIN_MATCHES) { hm.release(); return null }
            val corners = MatOfPoint2f(*q.map { Point(it.x, it.y) }.toTypedArray())
            val out = MatOfPoint2f()
            Core.perspectiveTransform(corners, out, hm)
            val res = out.toArray().map { Pt(it.x, it.y) }
            hm.release(); corners.release(); out.release()
            return res
        } finally {
            kp.release(); desc.release(); matches.release()
        }
    }

    private fun remember(gray: Mat, quadPx: List<Pt>?) {
        if (quadPx == null) { gray.release(); return }
        prevGray?.release(); prevKp?.release(); prevDesc?.release()
        val kp = MatOfKeyPoint(); val desc = Mat()
        orb.detectAndCompute(gray, Mat(), kp, desc)
        prevGray = gray; prevKp = kp; prevDesc = desc; prevQuadPx = quadPx
    }

    // ---------------------------------------------------------------- frame plumbing

    /** Y plane of a YUV_420_888 frame as an 8-bit Mat (honours row stride). */
    private fun lumaMat(img: ImageProxy): Mat {
        val plane = img.planes[0]
        val buf = plane.buffer.duplicate().apply { rewind() }
        val w = img.width; val h = img.height; val stride = plane.rowStride
        val m = Mat(h, w, CvType.CV_8UC1)
        val row = ByteArray(w)
        if (stride == w) {
            val all = ByteArray(w * h); buf.get(all, 0, minOf(all.size, buf.remaining())); m.put(0, 0, all)
        } else for (y in 0 until h) {
            buf.position(y * stride); buf.get(row, 0, w); m.put(y, 0, row)
        }
        return m
    }

    private fun upright(src: Mat, rotation: Int, targetLong: Int): Mat {
        val rotated = Mat()
        when (rotation) {
            90 -> Core.rotate(src, rotated, Core.ROTATE_90_CLOCKWISE)
            180 -> Core.rotate(src, rotated, Core.ROTATE_180)
            270 -> Core.rotate(src, rotated, Core.ROTATE_90_COUNTERCLOCKWISE)
            else -> src.copyTo(rotated)
        }
        src.release()
        val long = maxOf(rotated.cols(), rotated.rows())
        if (long <= targetLong) return rotated
        val s = targetLong.toDouble() / long
        val out = Mat()
        Imgproc.resize(rotated, out, Size(rotated.cols() * s, rotated.rows() * s), 0.0, 0.0, Imgproc.INTER_AREA)
        rotated.release()
        return out
    }

    /** Thermal headroom: drop resolution well before the phone throttles. */
    private fun hot(): Boolean {
        val pm = power ?: return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val headroom = pm.getThermalHeadroom(10)
            if (!headroom.isNaN() && headroom >= 0.75f) return true
        }
        return pm.currentThermalStatus >= PowerManager.THERMAL_STATUS_MODERATE
    }

    private fun fps(now: Long): Float {
        frameTimes.addLast(now)
        while (frameTimes.size > 1 && now - frameTimes.first() > 1000) frameTimes.removeFirst()
        return if (frameTimes.size < 2) 0f else (frameTimes.size - 1) * 1000f / (now - frameTimes.first()).coerceAtLeast(1)
    }

    /** Share of the whole phone's CPU capacity used by this app over the last second. */
    private fun cpuShare(now: Long): Float? {
        if (now - wallT0 >= 1000) {
            val c = Process.getElapsedCpuTime()
            val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
            cpu = 100f * (c - cpuT0) / ((now - wallT0) * cores)
            cpuT0 = c; wallT0 = now
        }
        return cpu
    }

    fun release() = synchronized(lock) {
        released = true
        prevGray?.release(); prevKp?.release(); prevDesc?.release()
        prevGray = null; prevKp = null; prevDesc = null
    }

    companion object {
        private const val MIN_INTERVAL_MS = 80L       // ≤ 12.5 fps
        private const val MIN_AREA = 0.12
        private const val MIN_ASPECT = 1.6             // CTS cheque is 2.2; allow tilt and slips
        private const val MAX_ASPECT = 3.2
        private const val MIN_MATCHES = 15
        private const val MAX_FEATURE_FRAMES = 8

        /**
         * Perspective-correct a captured photo using the tracked quad (0..1 coordinates of the upright
         * photo). Gives OCR a flat, cheque-shaped image even when the phone was tilted.
         */
        fun warp(photo: Bitmap, quad: List<Pt>, outWidth: Int = 2000, aspect: Float = 2.2f): Bitmap? {
            if (!OpenCVLoader.initLocal()) return null
            val src = Mat(); Utils.bitmapToMat(photo, src)
            val px = quad.map { Pt(it.x * photo.width, it.y * photo.height) }
            // Keep the paper's own orientation: a cheque seen sideways gives a portrait image, which
            // the reader then tries in both rotations.
            val sideways = px[0].dist(px[3]) + px[1].dist(px[2]) > px[0].dist(px[1]) + px[3].dist(px[2])
            val longSide = outWidth; val shortSide = (outWidth / aspect).toInt()
            val ow = if (sideways) shortSide else longSide
            val oh = if (sideways) longSide else shortSide
            val from = MatOfPoint2f(*px.map { Point(it.x, it.y) }.toTypedArray())
            val to = MatOfPoint2f(Point(0.0, 0.0), Point(ow.toDouble(), 0.0),
                Point(ow.toDouble(), oh.toDouble()), Point(0.0, oh.toDouble()))
            val m = Geometry.getPerspectiveTransform(from, to)
            val dst = Mat()
            Imgproc.warpPerspective(src, dst, m, Size(ow.toDouble(), oh.toDouble()), Imgproc.INTER_LINEAR)
            val out = Bitmap.createBitmap(ow, oh, Bitmap.Config.ARGB_8888)
            Utils.matToBitmap(dst, out)
            src.release(); dst.release(); m.release(); from.release(); to.release()
            return out
        }
    }
}
