package app.pakka.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.net.Uri
import android.provider.Settings
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.pakka.core.geometry.Homography
import app.pakka.core.geometry.Pt
import app.pakka.ui.AppViewModel
import app.pakka.ui.PkIcons
import app.pakka.ui.t
import app.pakka.ui.WriteItem
import app.pakka.ui.theme.Handwriting
import app.pakka.ui.theme.Pk
import app.pakka.vision.ImageSource
import app.pakka.vision.PaperTracker
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min

private const val MAX_CAPTURE_PIXELS = 13_000_000L
private const val FRAME_RADIUS = 24f

/** The cheque-shaped frame inside the preview, in view pixels. */
private fun frameFor(view: IntSize, aspect: Float): Rect {
    val w = view.width.toFloat()
    val h = view.height.toFloat()
    val fw = min(w * 0.92f, h * 0.8f * aspect)
    val fh = fw / aspect
    val left = (w - fw) / 2
    val top = (h - fh) / 2
    return Rect(left, top, left + fw, top + fh)
}

@Composable
fun CameraScreen(vm: AppViewModel, guideMode: Boolean, onScanner: () -> Unit) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var askedOnce by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it; askedOnce = true }
    LaunchedEffect(Unit) { if (!granted) ask.launch(Manifest.permission.CAMERA) }
    val activity = context as? Activity
    // After a denial with "don't ask again" the system dialog no longer appears: send the user to Settings.
    val blocked = askedOnce && !granted && activity != null &&
        !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.CAMERA)

    val kind = vm.docKind
    val items = if (guideMode) vm.writeItems() else emptyList()
    val active = vm.guide.activeField

    val tracker = remember { PaperTracker(context) }
    DisposableEffect(tracker) { onDispose { tracker.release() } }
    val track by tracker.track.collectAsState()

    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    var capture by remember { mutableStateOf<ImageCapture?>(null) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var torch by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        Box(Modifier.weight(1f).fillMaxWidth().onSizeChanged { viewSize = it }) {
            if (granted) {
                CameraPreview(
                    tracker,
                    onReady = { c, cam -> capture = c; camera = cam; error = null },
                    onFailed = { error = it },
                )
                GuideOverlay(viewSize, kind, items.map { it.field to it.text }, if (guideMode) active else -1, track)
                TrackChip(track, Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp))
            } else {
                Column(
                    Modifier.align(Alignment.Center).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(t("कैमरा की अनुमति चाहिए", "Camera permission needed"), color = Color.White, style = MaterialTheme.typography.headlineMedium)
                    Text(t("काग़ज़ देखने के लिए पक्का को कैमरा चाहिए। फ़ोटो इसी फ़ोन पर रहती हैं।", "Pakka needs the camera to see the paper. Photos stay on this phone."),
                        color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                    Gap(18.dp)
                    PrimaryButton(if (blocked) t("सेटिंग्स खोलें", "Open settings") else t("कैमरा चालू करें", "Allow camera"), onClick = {
                        if (blocked) {
                            context.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        } else ask.launch(Manifest.permission.CAMERA)
                    })
                    QuietButton(t("डॉक्यूमेंट स्कैनर से करें", "Use document scanner instead"), onScanner, color = Color.White)
                }
            }
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { vm.back() }) { Icon(PkIcons.Back, t("पीछे", "Back"), tint = Color.White) }
                Text(
                    if (granted) t("${kind.hi} को फ़्रेम में रखें", "Fit the ${kind.en.lowercase()} in the frame") else "",
                    color = Color.White, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f),
                )
                if (granted) IconButton(
                    onClick = { torch = !torch; camera?.cameraControl?.enableTorch(torch) },
                    modifier = Modifier.clip(CircleShape).background(if (torch) Color.White else Color.Transparent),
                ) { Icon(PkIcons.Torch, if (torch) t("टॉर्च बंद करें", "Turn torch off") else t("टॉर्च जलाएँ", "Turn torch on"), tint = if (torch) Pk.Ink else Color.White) }
            }
        }

        // Nothing to write or capture until there is a picture.
        if (granted) Column(
            Modifier.fillMaxWidth().background(Pk.Card).navigationBarsPadding().padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            if (guideMode) WriteStep(vm, items, active)
            val lastStep = active == items.lastIndex
            if (!guideMode || lastStep) {
                if (!guideMode) {
                    Text(t("फ़ोन स्थिर रखें, और काग़ज़ पर चमक न पड़े।", "Hold steady, and avoid glare on the paper."), style = MaterialTheme.typography.bodyLarge, color = Pk.Ink)
                    Gap(12.dp)
                } else if (lastStep) Gap(10.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PrimaryButton(
                        if (busy) t("हिलाएँ नहीं…", "Hold still…") else t(if (kind.isSlip) "मेरी पर्ची जाँचें" else "मेरा चेक जाँचें", "Check my ${if (kind.isSlip) "slip" else "cheque"}"),
                        onClick = {
                            val c = capture ?: return@PrimaryButton
                            busy = true
                            takeFramed(c, viewSize, kind.aspect, tracker.lastQuad,
                                onBitmap = { bmp -> busy = false; vm.check(ImageSource.FromBitmap(bmp), fromGuide = guideMode) },
                                onError = { busy = false; error = it })
                        },
                        modifier = Modifier.weight(1f), icon = PkIcons.Camera, enabled = capture != null && !busy,
                    )
                    SecondaryButton(t("स्कैन", "Scan"), onScanner, icon = PkIcons.Scan)
                }
            }
            error?.let { Gap(8.dp); Text(it, color = Pk.Red, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

/** What to write in the highlighted box, shown as it should look on the paper. */
@Composable
private fun WriteStep(vm: AppViewModel, items: List<WriteItem>, active: Int) {
    val item = items[active]
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            FieldLabel(item.field.hi, item.field.en, Pk.Ink, MaterialTheme.typography.titleMedium)
            Text(t("${active + 1} / ${items.size}", "${active + 1} of ${items.size}"), style = MaterialTheme.typography.bodySmall, color = Pk.InkSoft)
        }
        IconButton(onClick = vm::speakActive) { Icon(PkIcons.Speaker, t("पढ़कर सुनाएँ", "Read aloud"), tint = Pk.InkSoft) }
    }
    Text(item.text, style = MaterialTheme.typography.headlineLarge.copy(fontFamily = Handwriting), color = Pk.Pen)
    Gap(4.dp)
    Text(t(item.hi, item.en).substringBefore(": "), style = MaterialTheme.typography.bodyMedium, color = Pk.InkSoft)
    Gap(14.dp)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SecondaryButton(t("पीछे", "Back"), { vm.moveField(-1) }, Modifier.weight(1f), enabled = active > 0)
        if (active < items.lastIndex) PrimaryButton(t("लिख लिया, आगे", "Written, next"), { vm.moveField(1) }, Modifier.weight(1.4f))
    }
}

@Composable
private fun CameraPreview(tracker: PaperTracker, onReady: (ImageCapture, Camera) -> Unit, onFailed: (String) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val view = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(analysisExecutor) { onDispose { analysisExecutor.shutdown() } }
    DisposableEffect(owner) {
        var disposed = false
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            if (disposed) return@addListener // screen already gone: don't turn the camera on behind another screen
            try {
                val provider = future.get()
                val ratio = AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY
                val preview = Preview.Builder()
                    .setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(ratio).build()).build()
                    .also { it.surfaceProvider = view.surfaceProvider }
                // The phone is held upright, so a cheque spans the photo's SHORT side: 2160 px there gives OCR the
                // ~2000 px wide cheque it works on. The cap keeps 50 MP sensors from exhausting memory.
                val captureSelector = ResolutionSelector.Builder()
                    .setAspectRatioStrategy(ratio)
                    .setResolutionStrategy(
                        ResolutionStrategy(android.util.Size(3840, 2160), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
                    )
                    .setResolutionFilter { sizes, _ ->
                        sizes.filter { it.width.toLong() * it.height <= MAX_CAPTURE_PIXELS }.ifEmpty { sizes }
                    }
                    .build()
                val capture = ImageCapture.Builder()
                    .setResolutionSelector(captureSelector)
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                    .build()
                // Small frames for tracking; the newest frame only, so a slow frame never queues up.
                val analysis = ImageAnalysis.Builder()
                    .setResolutionSelector(
                        ResolutionSelector.Builder()
                            .setAspectRatioStrategy(ratio)
                            .setResolutionStrategy(ResolutionStrategy(android.util.Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER))
                            .build(),
                    )
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .also { it.setAnalyzer(analysisExecutor, tracker) }
                provider.unbindAll()
                val cam = provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture, analysis)
                onReady(capture, cam)
            } catch (e: Exception) {
                Log.e("Pakka", "Camera bind failed", e)
                onFailed(t("कैमरा शुरू नहीं हुआ। डॉक्यूमेंट स्कैनर वाला बटन इस्तेमाल करें।", "Camera couldn't start. Use the document scanner button instead."))
            }
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            disposed = true
            if (future.isDone) runCatching { future.get().unbindAll() }
        }
    }
    AndroidView({ view }, Modifier.fillMaxSize())
}

/** Dims everything outside the cheque frame and draws the field boxes, highlighting the active one. */
@Composable
private fun GuideOverlay(
    view: IntSize,
    kind: app.pakka.core.cheque.DocKind,
    items: List<Pair<app.pakka.core.cheque.Field, String>>,
    active: Int,
    track: PaperTracker.Track?,
) {
    val measurer = rememberTextMeasurer()
    val pulse = rememberInfiniteTransition(label = "pulse")
    val glow by pulse.animateFloat(0.35f, 0.85f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "glow")
    if (view == IntSize.Zero) return
    val quad = track?.quad
    if (quad != null) {
        PaperOverlay(view, kind, quad, track.frameAspect, items, active, glow, measurer)
        return
    }
    Canvas(Modifier.fillMaxSize()) {
        val f = frameFor(view, kind.aspect)
        val hole = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(f, CornerRadius(FRAME_RADIUS))) }
        clipPath(hole, ClipOp.Difference) { drawRect(Color.Black.copy(alpha = 0.5f)) }
        drawCornerMarks(f)

        items.forEachIndexed { i, (field, text) ->
            val r = kind.regions.getValue(field)
            val tl = Offset(f.left + r.left * f.width, f.top + r.top * f.height)
            val sz = Size((r.right - r.left) * f.width, (r.bottom - r.top) * f.height)
            if (i == active) {
                drawRoundRect(Pk.Pen.copy(alpha = 0.22f * glow), tl, sz, CornerRadius(12f))
                drawRoundRect(Pk.Pen, tl, sz, CornerRadius(12f), style = Stroke(6f))
                drawGuideText(measurer, text, tl, sz)
            } else if (items.isNotEmpty()) {
                drawRoundRect(Color.White.copy(alpha = 0.55f), tl, sz, CornerRadius(12f), style = Stroke(2f))
            }
        }
    }
}

/** The words to copy, in pen blue on a white strip, scaled so that even two lines stay inside their box. */
private fun DrawScope.drawGuideText(measurer: TextMeasurer, text: String, topLeft: Offset, box: Size) {
    val padX = 8f
    fun lay(px: Float) = measurer.measure(
        text, TextStyle(color = Pk.Pen, fontFamily = Handwriting, fontSize = px.toSp(), lineHeight = (px * 1.15f).toSp()),
        constraints = Constraints(maxWidth = (box.width - 3 * padX).toInt().coerceAtLeast(1)),
        maxLines = 2, overflow = TextOverflow.Ellipsis,
    )
    var px = min(box.height * 0.62f, 48f)
    var layout = lay(px)
    while (px > 14f && (layout.size.height > box.height || layout.hasVisualOverflow)) { px *= 0.9f; layout = lay(px) }
    val strip = Size(layout.size.width + 2 * padX, min(layout.size.height.toFloat(), box.height))
    val at = Offset(topLeft.x + 4f, topLeft.y + (box.height - strip.height) / 2)
    drawRoundRect(Color.White.copy(alpha = 0.94f), at, strip, CornerRadius(8f))
    drawText(layout, topLeft = Offset(at.x + padX, topLeft.y + (box.height - layout.size.height) / 2))
}

/** Four corner marks: enough to line the paper up, without a box competing with the paper's own edge. */
private fun DrawScope.drawCornerMarks(f: Rect) {
    val arm = f.height * 0.16f
    val stroke = Stroke(3.dp.toPx(), cap = StrokeCap.Round)
    listOf(Triple(f.left, f.top, 1f to 1f), Triple(f.right, f.top, -1f to 1f), Triple(f.right, f.bottom, -1f to -1f), Triple(f.left, f.bottom, 1f to -1f))
        .forEach { (x, y, dir) ->
            val (dx, dy) = dir
            val mark = Path().apply {
                moveTo(x, y + dy * arm); lineTo(x, y + dy * FRAME_RADIUS)
                quadraticTo(x, y, x + dx * FRAME_RADIUS, y); lineTo(x + dx * arm, y)
            }
            drawPath(mark, Color.White, style = stroke)
        }
}

/**
 * Boxes drawn through the paper's homography: they tilt, shrink and move with the cheque.
 * The quad comes in 0..1 coordinates of the upright analysis frame; PreviewView shows the same
 * 16:9 stream with FILL_CENTER, so the same scale-and-centre maps it onto the view.
 */
@Composable
private fun PaperOverlay(
    view: IntSize,
    kind: app.pakka.core.cheque.DocKind,
    quad: List<Pt>,
    frameAspect: Float,
    items: List<Pair<app.pakka.core.cheque.Field, String>>,
    active: Int,
    glow: Float,
    measurer: TextMeasurer,
) {
    Canvas(Modifier.fillMaxSize()) {
        val vw = view.width.toDouble(); val vh = view.height.toDouble()
        val imgW = frameAspect.toDouble(); val imgH = 1.0
        val scale = max(vw / imgW, vh / imgH)
        val offX = (vw - imgW * scale) / 2; val offY = (vh - imgH * scale) / 2
        val inView = quad.map { Pt(offX + it.x * imgW * scale, offY + it.y * imgH * scale) }
        val h = Homography.unitTo(inView) ?: return@Canvas
        fun poly(r: app.pakka.core.cheque.NRect) = Path().apply {
            val a = h.map(r.left.toDouble(), r.top.toDouble()); moveTo(a.x.toFloat(), a.y.toFloat())
            listOf(r.right to r.top, r.right to r.bottom, r.left to r.bottom).forEach { (x, y) ->
                val p = h.map(x.toDouble(), y.toDouble()); lineTo(p.x.toFloat(), p.y.toFloat())
            }
            close()
        }
        val paper = poly(app.pakka.core.cheque.NRect(0f, 0f, 1f, 1f))
        clipPath(paper, ClipOp.Difference) { drawRect(Color.Black.copy(alpha = 0.45f)) }
        drawPath(paper, Pk.LeafPrint, style = Stroke(5f))
        items.forEachIndexed { i, (field, text) ->
            val r = kind.regions.getValue(field)
            val path = poly(r)
            if (i == active) {
                drawPath(path, Pk.Pen.copy(alpha = 0.22f * glow))
                drawPath(path, Pk.Pen, style = Stroke(6f))
                val tl = h.map(r.left.toDouble(), r.top.toDouble()); val bl = h.map(r.left.toDouble(), r.bottom.toDouble())
                val tr = h.map(r.right.toDouble(), r.top.toDouble())
                val boxH = tl.dist(bl).toFloat(); val boxW = tl.dist(tr).toFloat()
                drawGuideText(measurer, text, Offset(tl.x.toFloat(), ((tl.y + bl.y) / 2).toFloat() - boxH / 2), Size(boxW, boxH))
            } else if (items.isNotEmpty()) {
                drawPath(path, Color.White.copy(alpha = 0.6f), style = Stroke(2f))
            }
        }
    }
}

/** Live tracking status: what's locked, how, and what it costs (the numbers HackTracker sees). */
@Composable
private fun TrackChip(track: PaperTracker.Track?, modifier: Modifier) {
    val locked = track?.quad != null
    val status = when {
        track == null -> t("शुरू हो रहा है…", "Starting…")
        !locked -> t("काग़ज़ ढूँढ रहे हैं", "Looking for the paper")
        else -> t("काग़ज़ मिल गया", "Paper locked")
    }
    Column(
        modifier.clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 14.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(status, color = if (locked) Pk.LeafPrint else Color.White, style = MaterialTheme.typography.labelLarge)
        if (track != null) Text(
            (if (locked) (if (track.source == PaperTracker.Source.FEATURES) t("फ़ीचर से, ", "by features, ") else t("किनारों से, ", "by edges, ")) else "") +
                "%.0f fps, %d ms".format(track.fps, track.frameMs) + (track.cpuPercent?.let { ", CPU %.0f%%".format(it) } ?: ""),
            color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.bodySmall,
        )
    }
}

private val captureExecutor = Executors.newSingleThreadExecutor()
private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

/** Capture, rotate and crop on a background thread; results are posted back to the main thread. */
private fun takeFramed(
    capture: ImageCapture,
    view: IntSize,
    aspect: Float,
    quad: List<Pt>?,
    onBitmap: (Bitmap) -> Unit,
    onError: (String) -> Unit,
) {
    capture.takePicture(captureExecutor, object : ImageCapture.OnImageCapturedCallback() {
        override fun onCaptureSuccess(image: ImageProxy) {
            try {
                val rot = image.imageInfo.rotationDegrees
                val raw = try { image.toBitmap() } finally { image.close() }
                val upright = if (rot == 0) raw else
                    Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postRotate(rot.toFloat()) }, true)
                        .also { if (it !== raw) raw.recycle() }
                // Tracked paper: flatten it. Otherwise crop to the on-screen frame.
                val flat = quad?.let { runCatching { PaperTracker.warp(upright, it, aspect = aspect) }.getOrNull() }
                val cropped = flat ?: cropToFrame(upright, view, aspect)
                if (cropped !== upright) upright.recycle()
                mainHandler.post { onBitmap(cropped) }
            } catch (t: Throwable) {
                mainHandler.post { onError(if (t is OutOfMemoryError) app.pakka.ui.t("फ़ोटो मेमोरी के लिए बहुत बड़ी है। स्कैनर से कोशिश करें।", "Photo too large for memory. Try the scanner.") else t.message ?: app.pakka.ui.t("फ़ोटो नहीं ली जा सकी", "Capture failed")) }
            }
        }
        override fun onError(exception: ImageCaptureException) {
            mainHandler.post { onError(exception.message ?: t("फ़ोटो नहीं ली जा सकी", "Capture failed")) }
        }
    })
}

/** Map the on-screen frame back onto the captured photo (PreviewView uses FILL_CENTER). */
private fun cropToFrame(img: Bitmap, view: IntSize, aspect: Float): Bitmap {
    if (view.width == 0 || view.height == 0) return img
    val f = frameFor(view, aspect)
    val scale = max(view.width / img.width.toFloat(), view.height / img.height.toFloat())
    val offX = (view.width - img.width * scale) / 2
    val offY = (view.height - img.height * scale) / 2
    val l = ((f.left - offX) / scale).toInt().coerceIn(0, img.width - 1)
    val t = ((f.top - offY) / scale).toInt().coerceIn(0, img.height - 1)
    val r = ((f.right - offX) / scale).toInt().coerceIn(l + 1, img.width)
    val b = ((f.bottom - offY) / scale).toInt().coerceIn(t + 1, img.height)
    return Bitmap.createBitmap(img, l, t, r - l, b - t)
}
