package app.pakka.ui.screens

import android.app.Activity
import android.net.Uri
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pakka.agent.CheckAgent
import app.pakka.agent.TraceStep
import app.pakka.core.cheque.Severity
import app.pakka.ui.PkIcons
import app.pakka.ui.t
import app.pakka.ui.theme.Pk
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult

private val ControlShape = RoundedCornerShape(12.dp)
private val GroupShape = RoundedCornerShape(16.dp)

// -------------------------------------------------------------------------------- page structure

/** Every non-camera screen: a fixed bar, one scrolling column, and the main action within thumb reach. */
@Composable
fun PkPage(
    title: String,
    onBack: () -> Unit,
    subtitle: String? = null,
    trailing: @Composable () -> Unit = {},
    bottom: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        Modifier.fillMaxSize().background(Pk.Ground).statusBarsPadding().navigationBarsPadding().imePadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TopBar(title, subtitle, onBack, trailing)
        Column(
            Modifier.weight(1f).widthIn(max = 600.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Gap(8.dp)
            content()
            Gap(28.dp)
        }
        if (bottom != null) {
            HorizontalDivider(color = Pk.Line)
            Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), content = bottom)
        }
    }
}

@Composable
private fun TopBar(title: String, subtitle: String?, onBack: () -> Unit, trailing: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) { Icon(PkIcons.Back, t("पीछे", "Back"), tint = Pk.Ink) }
        Column(Modifier.weight(1f).padding(start = 4.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = Pk.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Pk.InkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing()
    }
}

@Composable
fun Gap(h: Dp = 12.dp) = Spacer(Modifier.height(h))

@Composable
fun SectionTitle(text: String, note: String? = null) {
    Gap(32.dp)
    Text(text, style = MaterialTheme.typography.titleLarge, color = Pk.Ink)
    if (note != null) Text(note, style = MaterialTheme.typography.bodyMedium, color = Pk.InkSoft)
    Gap(12.dp)
}

/** One white sheet. Rows inside are separated by [GroupDivider], never by more boxes. */
@Composable
fun Group(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(GroupShape).background(Pk.Card), content = content)
}

@Composable
fun GroupDivider(inset: Dp = 16.dp) = HorizontalDivider(Modifier.padding(start = inset), color = Pk.Line)

@Composable
fun GroupRow(
    title: String,
    supporting: String? = null,
    onClick: (() -> Unit)? = null,
    leading: ImageVector? = null,
    trailing: @Composable () -> Unit = { if (onClick != null) Icon(PkIcons.Chevron, null, tint = Pk.InkSoft, modifier = Modifier.size(20.dp)) },
) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            Icon(leading, null, tint = Pk.Brand, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Pk.Ink)
            if (supporting != null) Text(supporting, style = MaterialTheme.typography.bodyMedium, color = Pk.InkSoft)
        }
        Spacer(Modifier.width(8.dp))
        trailing()
    }
}

/** A field's name, in the chosen language only. */
@Composable
fun FieldLabel(hi: String, en: String, color: Color, style: TextStyle = MaterialTheme.typography.labelMedium) =
    Text(t(hi, en), style = style, color = color)

// -------------------------------------------------------------------------------- controls

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true) {
    Button(
        onClick, modifier.heightIn(min = 54.dp), enabled, ControlShape,
        ButtonDefaults.buttonColors(containerColor = Pk.Brand, disabledContainerColor = Pk.Line, disabledContentColor = Pk.InkSoft),
        contentPadding = PaddingValues(horizontal = 16.dp),
    ) { ButtonLabel(text, icon) }
}

@Composable
fun SecondaryButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null,
    enabled: Boolean = true, color: Color = Pk.Ink,
) {
    OutlinedButton(
        onClick, modifier.heightIn(min = 54.dp), enabled, ControlShape,
        ButtonDefaults.outlinedButtonColors(contentColor = color),
        border = BorderStroke(1.dp, if (color == Pk.Ink) Color(0xFFBECBC5) else color.copy(alpha = 0.45f)),
        contentPadding = PaddingValues(horizontal = 14.dp),
    ) { ButtonLabel(text, icon) }
}

@Composable
private fun ButtonLabel(text: String, icon: ImageVector?) {
    if (icon != null) {
        Icon(icon, null, modifier = Modifier.size(20.dp))
        if (text.isNotEmpty()) Spacer(Modifier.width(8.dp))
    }
    if (text.isNotEmpty()) Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

@Composable
fun QuietButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Pk.Brand, icon: ImageVector? = null) {
    TextButton(onClick, modifier.heightIn(min = 48.dp), shape = ControlShape, colors = ButtonDefaults.textButtonColors(contentColor = color)) {
        ButtonLabel(text, icon)
    }
}

@Composable
fun PkField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    prefix: String? = null,
    supporting: String? = null,
    keyboard: KeyboardOptions = KeyboardOptions.Default,
    visual: VisualTransformation = VisualTransformation.None,
    trailing: (@Composable () -> Unit)? = null,
) {
    OutlinedTextField(
        value, onValueChange, modifier.fillMaxWidth(),
        textStyle = MaterialTheme.typography.titleMedium,
        label = { Text(label) },
        prefix = prefix?.let { { Text(it, style = MaterialTheme.typography.titleMedium) } },
        supportingText = supporting?.let { { Text(it, style = MaterialTheme.typography.bodySmall) } },
        trailingIcon = trailing,
        singleLine = true, keyboardOptions = keyboard, visualTransformation = visual, shape = ControlShape,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
            unfocusedBorderColor = Color(0xFFBECBC5), focusedBorderColor = Pk.Brand,
        ),
    )
}

// -------------------------------------------------------------------------------- check results

fun severityIcon(s: Severity) = when (s) {
    Severity.ERROR -> PkIcons.Close
    Severity.WARNING -> PkIcons.Warning
    Severity.TIP -> PkIcons.Info
    Severity.PASS -> PkIcons.Check
}

/** The photographed paper with each field outlined in the colour of its verdict; passed fields stay quiet. */
@Composable
fun AnnotatedPaper(result: CheckAgent.Result, modifier: Modifier = Modifier) {
    val img = remember(result.bitmap) { result.bitmap.asImageBitmap() }
    Box(modifier.clip(RoundedCornerShape(10.dp)).background(Pk.Leaf)) {
        Image(
            img, t(if (result.kind.isSlip) "स्कैन की गई पर्ची" else "स्कैन किया गया चेक", "Scanned ${result.kind.en.lowercase()}"),
            Modifier.fillMaxWidth().aspectRatio(result.bitmap.width.toFloat() / result.bitmap.height),
            contentScale = ContentScale.FillBounds,
        )
        Canvas(Modifier.matchParentSize()) {
            result.geometry.regions.forEach { (field, r) ->
                val sev = result.verdict.worstFor(field) ?: return@forEach
                val c = Pk.color(sev)
                val loud = sev == Severity.ERROR || sev == Severity.WARNING
                val tl = Offset(r.left * size.width, r.top * size.height)
                val sz = Size((r.right - r.left) * size.width, (r.bottom - r.top) * size.height)
                val corner = CornerRadius(4.dp.toPx())
                if (loud) drawRoundRect(c.copy(alpha = 0.14f), tl, sz, corner)
                drawRoundRect(if (loud) c else c.copy(alpha = 0.55f), tl, sz, corner, style = Stroke(if (loud) 2.dp.toPx() else 1.dp.toPx()))
            }
        }
    }
}

/** Every step the agent took, with the engine that ran it and its real time. */
@Composable
fun TraceList(steps: List<TraceStep>, running: String? = null) {
    Column {
        steps.forEach { s ->
            Row(Modifier.padding(vertical = 7.dp), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(stepName(s.name), style = MaterialTheme.typography.bodyLarge, color = if (s.ok) Pk.Ink else Pk.Red)
                    Text(
                        // Anek sets the middle dot tight against the next word; a comma reads better.
                        listOf(s.tool, s.detail).filter { it.isNotBlank() }.joinToString("\n").replace(" · ", ", "),
                        style = MaterialTheme.typography.bodySmall, color = Pk.InkSoft,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Text("${s.millis} ms", style = MaterialTheme.typography.labelMedium, color = Pk.InkSoft, modifier = Modifier.padding(top = 3.dp))
            }
        }
        if (running != null) Text("${stepName(running)}…", Modifier.padding(vertical = 7.dp), style = MaterialTheme.typography.bodyLarge, color = Pk.Brand)
    }
}

/** A step's name for the screen. The engine and detail lines below it stay as the engines report them. */
private fun stepName(name: String): String {
    val turned = Regex(""" \((\d+)°\)$""").find(name)
    val base = turned?.let { name.removeSuffix(it.value) } ?: name
    val hi = when {
        base.startsWith("Capture") -> "फ़ोटो ली"
        base.startsWith("Straighten") -> "फ़ोटो सीधी की"
        base.startsWith("Find printed anchors") -> "छपे हुए निशान ढूँढे"
        base.startsWith("Locate") -> "खाने पहचाने"
        base.startsWith("Read printed") -> "छपा और हाथ से लिखा पढ़ा"
        base.startsWith("Re-read") -> "अंकों के बॉक्स दोबारा पढ़े"
        base.startsWith("Parse amount") -> "शब्दों में लिखी रकम समझी"
        base.startsWith("Second read") -> "AI से दोबारा पढ़ा"
        base.startsWith("Look for a signature") -> "हस्ताक्षर देखा"
        base.startsWith("Explain") -> "नतीजा समझाया"
        base.startsWith("Load on-device model") -> "फ़ोन पर AI मॉडल खोला"
        base == "Listen" -> "आवाज़ सुनी"
        base == "Understand amount" -> "रकम समझी"
        else -> base
    }
    return t(hi + (turned?.let { ", ${it.groupValues[1]}° घुमाकर" } ?: ""), name)
}

/** File paths and reports: the one place a fixed-width face belongs. */
@Composable
fun PathText(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 16.sp, color = Pk.InkSoft)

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
                onError(t("स्कैनर उपलब्ध नहीं है", "Scanner unavailable"))
            } else {
                scanner.getStartScanIntent(activity)
                    .addOnSuccessListener { scanLauncher.launch(IntentSenderRequest.Builder(it).build()) }
                    .addOnFailureListener {
                        // Pakka maps fields assuming the image is just the cheque, so ask for a cropped photo.
                        onError(t("स्कैनर उपलब्ध नहीं है। सिर्फ़ चेक वाली फ़ोटो चुनें।", "Scanner unavailable. Pick a photo cropped to just the cheque."))
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
            }
        }
    }
}
