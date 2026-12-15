package app.pakka.ui.screens

import android.app.Activity
import android.net.Uri
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Canvas
import app.pakka.agent.CheckAgent
import app.pakka.agent.TraceStep
import app.pakka.core.cheque.ChequeLayout
import app.pakka.core.cheque.Severity
import app.pakka.ui.PkIcons
import app.pakka.ui.theme.Pk
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult

@Composable
fun TopBar(title: String, subtitle: String? = null, onBack: (() -> Unit)?, trailing: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) { Icon(PkIcons.Back, "Back", tint = Pk.Ink) }
        } else Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = Pk.Ink)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Pk.InkSoft)
        }
        trailing()
    }
}

@Composable
fun Pill(text: String, icon: ImageVector? = null, fg: Color = Pk.Ink, bg: Color = Pk.Card, modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .border(1.dp, Pk.Line, RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = fg, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(5.dp))
        }
        Text(text, style = MaterialTheme.typography.labelMedium, color = fg)
    }
}

fun severityIcon(s: Severity) = when (s) {
    Severity.ERROR -> PkIcons.Close
    Severity.WARNING -> PkIcons.Warning
    Severity.TIP -> PkIcons.Info
    Severity.PASS -> PkIcons.Check
}

@Composable
fun SeverityBadge(s: Severity, size: Dp = 28.dp) {
    Box(
        Modifier.size(size).clip(CircleShape).background(Pk.color(s)),
        contentAlignment = Alignment.Center,
    ) { Icon(severityIcon(s), null, tint = Color.White, modifier = Modifier.size(size * 0.6f)) }
}

/** The scanned cheque with each field outlined in the colour of its verdict. */
@Composable
fun AnnotatedCheque(result: CheckAgent.Result, modifier: Modifier = Modifier) {
    val img = remember(result.bitmap) { result.bitmap.asImageBitmap() }
    Box(modifier.clip(RoundedCornerShape(14.dp)).background(Pk.Paper)) {
        Image(
            img, "Scanned cheque",
            Modifier.fillMaxWidth().aspectRatio(result.bitmap.width.toFloat() / result.bitmap.height),
            contentScale = ContentScale.FillBounds,
        )
        Canvas(Modifier.matchParentSize()) {
            ChequeLayout.regions.forEach { (field, r) ->
                val sev = result.verdict.worstFor(field) ?: return@forEach
                val c = Pk.color(sev)
                val tl = Offset(r.left * size.width, r.top * size.height)
                val sz = Size((r.right - r.left) * size.width, (r.bottom - r.top) * size.height)
                drawRoundRect(c.copy(alpha = 0.12f), tl, sz, CornerRadius(10f))
                drawRoundRect(c, tl, sz, CornerRadius(10f), style = Stroke(width = 5f))
            }
        }
    }
}

@Composable
fun TraceList(steps: List<TraceStep>, running: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        steps.forEachIndexed { i, s ->
            Row(verticalAlignment = Alignment.Top) {
                Box(
                    Modifier.size(22.dp).clip(CircleShape).background(if (s.ok) Pk.Ink else Pk.Red),
                    contentAlignment = Alignment.Center,
                ) { Text("${i + 1}", color = Color.White, style = MaterialTheme.typography.labelMedium) }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(s.name, style = MaterialTheme.typography.titleMedium, color = Pk.Ink)
                    Text(s.tool, style = MaterialTheme.typography.bodyMedium, color = Pk.InkSoft)
                    if (s.detail.isNotBlank()) Text(s.detail, style = MaterialTheme.typography.bodyMedium, color = Pk.Ink)
                }
                Text("${s.millis} ms", style = MaterialTheme.typography.labelMedium, color = Pk.InkSoft, fontWeight = FontWeight.Bold)
            }
        }
        if (running != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(22.dp).clip(CircleShape).background(Pk.Blue))
                Spacer(Modifier.width(10.dp))
                Text("$running…", style = MaterialTheme.typography.titleMedium, color = Pk.Blue)
            }
        }
    }
}

@Composable
fun SectionCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier.fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Pk.Card)
            .border(1.dp, Pk.Line, RoundedCornerShape(18.dp))
            .padding(16.dp),
    ) { content() }
}

@Composable
fun Gap(h: Dp = 12.dp) = Spacer(Modifier.height(h))

/**
 * ML Kit Document Scanner: on-device edge detection + perspective correction, with gallery import.
 * Falls back to the system photo picker if Play services can't provide the scanner.
 */
@Composable
fun rememberChequeScanner(onImage: (Uri) -> Unit, onError: (String) -> Unit): () -> Unit {
    val activity: Activity? = LocalActivity.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onImage(uri)
    }
    val scanLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            GmsDocumentScanningResult.fromActivityResultIntent(res.data)
                ?.pages?.firstOrNull()?.imageUri?.let(onImage)
        }
    }
    val scanner = remember {
        GmsDocumentScanning.getClient(
            GmsDocumentScannerOptions.Builder()
                .setGalleryImportAllowed(true)
                .setPageLimit(1)
                .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
                .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_BASE)
                .build(),
        )
    }
    return remember(activity) {
        {
            if (activity == null) {
                onError("Scanner unavailable")
            } else {
                scanner.getStartScanIntent(activity)
                    .addOnSuccessListener { scanLauncher.launch(IntentSenderRequest.Builder(it).build()) }
                    .addOnFailureListener {
                        // Pakka maps fields assuming the image is just the cheque, so ask for a cropped photo.
                        onError("Scanner unavailable. Pick a photo cropped to just the cheque.")
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
            }
        }
    }
}
