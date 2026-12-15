package app.pakka.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.core.app.ActivityCompat
import java.util.concurrent.Executors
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.pakka.core.cheque.ChequeLayout
import app.pakka.ui.AppViewModel
import app.pakka.ui.PkIcons
import app.pakka.ui.theme.Pk
import app.pakka.vision.ImageSource
import kotlin.math.max
import kotlin.math.min

/** The cheque-shaped frame inside the preview, in view pixels. */
private fun frameFor(view: IntSize): Rect {
    val w = view.width.toFloat()
    val h = view.height.toFloat()
    val fw = min(w * 0.92f, h * 0.8f * ChequeLayout.ASPECT)
    val fh = fw / ChequeLayout.ASPECT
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

    val items = if (guideMode) vm.writeItems() else emptyList()
    val active = vm.guide.activeField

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
                    onReady = { c, cam -> capture = c; camera = cam; error = null },
                    onFailed = { error = it },
                )
                GuideOverlay(viewSize, items.map { it.field to it.text }, if (guideMode) active else -1)
            } else {
                Column(
                    Modifier.align(Alignment.Center).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        "कैमरा की अनुमति चाहिए · Camera permission is needed to guide you on the paper.",
                        color = Color.White, style = MaterialTheme.typography.bodyLarge,
                    )
                    Gap(14.dp)
                    Button(onClick = {
                        if (blocked) {
                            context.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        } else ask.launch(Manifest.permission.CAMERA)
                    }) { Text(if (blocked) "Open settings" else "Allow camera") }
                    Gap(8.dp)
                    OutlinedButton(onClick = onScanner, colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)) {
                        Text("Use document scanner instead")
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { vm.back() }) { Icon(PkIcons.Back, "Back", tint = Color.White) }
                Text(
                    if (guideMode) "Fit the cheque in the frame" else "Fit the filled cheque in the frame",
                    color = Color.White, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f),
                )
                OutlinedButton(
                    onClick = { torch = !torch; camera?.cameraControl?.enableTorch(torch) },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                ) { Text(if (torch) "Torch on" else "Torch") }
            }
        }

        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                .background(Pk.Card)
                .navigationBarsPadding()
                .padding(18.dp),
        ) {
            if (guideMode) {
                val item = items[active]
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${active + 1}/${items.size} · ${item.field.hi} · ${item.field.en}",
                        style = MaterialTheme.typography.labelMedium, color = Pk.Blue, modifier = Modifier.weight(1f))
                    IconButton(onClick = vm::speakActive) { Icon(PkIcons.Speaker, "Read aloud", tint = Pk.Ink) }
                }
                Text(item.text, style = MaterialTheme.typography.headlineMedium, color = Pk.Ink)
                Text(item.hi, style = MaterialTheme.typography.bodyMedium, color = Pk.InkSoft)
                Gap(12.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = { vm.moveField(-1) }, enabled = active > 0, modifier = Modifier.weight(1f).height(50.dp)) { Text("Back") }
                    if (active < items.lastIndex) {
                        Button(onClick = { vm.moveField(1) }, modifier = Modifier.weight(1f).height(50.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Pk.Ink)) { Text("Written · Next") }
                    }
                }
                if (active == items.lastIndex) Gap(10.dp)
            }
            if (!guideMode || active == items.lastIndex || !granted) {
                if (!guideMode) {
                    Text("Hold steady, fill the frame, avoid glare.", style = MaterialTheme.typography.bodyMedium, color = Pk.InkSoft)
                    Gap(10.dp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            val c = capture ?: return@Button
                            busy = true
                            takeFramed(c, viewSize,
                                onBitmap = { bmp -> busy = false; vm.check(ImageSource.FromBitmap(bmp), fromGuide = guideMode) },
                                onError = { busy = false; error = it })
                        },
                        enabled = capture != null && !busy,
                        modifier = Modifier.weight(1f).height(54.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Pk.Green),
                    ) { Icon(PkIcons.Camera, null); Spacer(Modifier.width(8.dp)); Text(if (busy) "Capturing…" else "Check my cheque") }
                    OutlinedButton(onClick = onScanner, modifier = Modifier.height(54.dp)) { Icon(PkIcons.Scan, "Use document scanner") }
                }
            }
            error?.let { Text(it, color = Pk.Red, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

@Composable
private fun CameraPreview(onReady: (ImageCapture, Camera) -> Unit, onFailed: (String) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val view = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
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
                // ~3.7 MP is plenty for OCR of a cheque that fills the frame, and keeps 50 MP sensors from exhausting memory.
                val captureSelector = ResolutionSelector.Builder()
                    .setAspectRatioStrategy(ratio)
                    .setResolutionStrategy(
                        ResolutionStrategy(android.util.Size(2560, 1440), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)
                    ).build()
                val capture = ImageCapture.Builder()
                    .setResolutionSelector(captureSelector)
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                    .build()
                provider.unbindAll()
                val cam = provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture)
                onReady(capture, cam)
            } catch (e: Exception) {
                Log.e("Pakka", "Camera bind failed", e)
                onFailed("Camera couldn't start. Use the document scanner button instead.")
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
private fun GuideOverlay(view: IntSize, items: List<Pair<app.pakka.core.cheque.Field, String>>, active: Int) {
    val measurer = rememberTextMeasurer()
    val pulse = rememberInfiniteTransition(label = "pulse")
    val glow by pulse.animateFloat(0.35f, 0.85f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "glow")
    if (view == IntSize.Zero) return
    Canvas(Modifier.fillMaxSize()) {
        val f = frameFor(view)
        val hole = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(f, CornerRadius(24f))) }
        clipPath(hole, ClipOp.Difference) { drawRect(Color.Black.copy(alpha = 0.55f)) }
        drawRoundRect(Color.White, Offset(f.left, f.top), f.size, CornerRadius(24f), style = Stroke(4f))

        items.forEachIndexed { i, (field, text) ->
            val r = ChequeLayout.regions.getValue(field)
            val tl = Offset(f.left + r.left * f.width, f.top + r.top * f.height)
            val sz = Size((r.right - r.left) * f.width, (r.bottom - r.top) * f.height)
            if (i == active) {
                drawRoundRect(Pk.Blue.copy(alpha = 0.22f * glow), tl, sz, CornerRadius(12f))
                drawRoundRect(Pk.Blue, tl, sz, CornerRadius(12f), style = Stroke(6f))
                val fontPx = max(14f, min(sz.height * 0.42f, 40f))
                val layout = measurer.measure(
                    text, TextStyle(color = Pk.Blue, fontSize = (fontPx / density).sp, fontWeight = FontWeight.Bold),
                    constraints = Constraints(maxWidth = sz.width.toInt().coerceAtLeast(1)),
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                val bg = Size(layout.size.width + 16f, layout.size.height + 8f)
                val at = Offset(tl.x + 4f, tl.y + (sz.height - bg.height) / 2)
                drawRoundRect(Color.White.copy(alpha = 0.9f), at, bg, CornerRadius(8f))
                drawText(layout, topLeft = Offset(at.x + 8f, at.y + 4f))
            } else if (items.isNotEmpty()) {
                drawRoundRect(Color.White.copy(alpha = 0.55f), tl, sz, CornerRadius(12f), style = Stroke(2f))
            }
        }
    }
}

private val captureExecutor = Executors.newSingleThreadExecutor()
private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

/** Capture, rotate and crop on a background thread; results are posted back to the main thread. */
private fun takeFramed(
    capture: ImageCapture,
    view: IntSize,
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
                val cropped = cropToFrame(upright, view)
                if (cropped !== upright) upright.recycle()
                mainHandler.post { onBitmap(cropped) }
            } catch (t: Throwable) {
                mainHandler.post { onError(if (t is OutOfMemoryError) "Photo too large for memory. Try the scanner." else t.message ?: "Capture failed") }
            }
        }
        override fun onError(exception: ImageCaptureException) {
            mainHandler.post { onError(exception.message ?: "Capture failed") }
        }
    })
}

/** Map the on-screen frame back onto the captured photo (PreviewView uses FILL_CENTER). */
private fun cropToFrame(img: Bitmap, view: IntSize): Bitmap {
    if (view.width == 0 || view.height == 0) return img
    val f = frameFor(view)
    val scale = max(view.width / img.width.toFloat(), view.height / img.height.toFloat())
    val offX = (view.width - img.width * scale) / 2
    val offY = (view.height - img.height * scale) / 2
    val l = ((f.left - offX) / scale).toInt().coerceIn(0, img.width - 1)
    val t = ((f.top - offY) / scale).toInt().coerceIn(0, img.height - 1)
    val r = ((f.right - offX) / scale).toInt().coerceIn(l + 1, img.width)
    val b = ((f.bottom - offY) / scale).toInt().coerceIn(t + 1, img.height)
    return Bitmap.createBitmap(img, l, t, r - l, b - t)
}
