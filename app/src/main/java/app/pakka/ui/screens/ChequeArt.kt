package app.pakka.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pakka.core.cheque.DocKind
import app.pakka.core.cheque.Field
import app.pakka.core.cheque.Severity
import app.pakka.ui.theme.Anek
import app.pakka.ui.theme.Handwriting
import app.pakka.ui.theme.Pk
import kotlin.math.PI
import kotlin.math.sin

private val LeafShape = RoundedCornerShape(10.dp)

/**
 * A drawn cheque or slip that shows [written] in pen, field by field, as the user answers.
 * It uses the same field layout the camera guide and the reader use, so what is seen here is
 * where it goes on the real paper.
 *
 * @param scan 0..1 position of the reading line while a check is running; null when idle.
 */
@Composable
fun LiveLeaf(
    kind: DocKind,
    written: Map<Field, String>,
    modifier: Modifier = Modifier,
    active: Field? = null,
    signed: Boolean = false,
    staggerMillis: Int = 0,
    scan: (() -> Float)? = null,
) {
    val measurer = rememberTextMeasurer()
    val reveal = kind.fields.associateWith { f ->
        rememberPenStroke(visible = if (f == Field.SIGNATURE) signed else !written[f].isNullOrBlank(), delay = staggerMillis * kind.fields.indexOf(f))
    }
    Canvas(
        modifier.fillMaxWidth().aspectRatio(kind.aspect).clip(LeafShape).border(1.dp, Pk.LeafPrint.copy(alpha = 0.6f), LeafShape)
            .clearAndSetSemantics { contentDescription = "Preview of the ${kind.en.lowercase()}" },
    ) {
        drawRect(Pk.Leaf)
        drawSecurityPrint()
        kind.fields.forEach { f ->
            val r = kind.regions.getValue(f)
            val box = Rect(r.left * size.width, r.top * size.height, r.right * size.width, r.bottom * size.height)
            if (f == active) drawRoundRect(Color.White, box.topLeft, box.size, CornerRadius(size.width * 0.012f))
            drawFieldForm(measurer, f, box, outlined = f != active)
            val shown = reveal.getValue(f).value
            if (shown > 0f) clipRect(right = box.left + box.width * shown) {
                if (f == Field.SIGNATURE) drawSignature(box) else drawWriting(measurer, f, box, written[f].orEmpty())
            }
            if (f == active) drawRoundRect(Pk.Pen, box.topLeft, box.size, CornerRadius(size.width * 0.012f), style = Stroke(1.5.dp.toPx()))
        }
        scan?.let {
            val x = it() * size.width
            drawRect(Pk.Brand.copy(alpha = 0.10f), size = Size(x, size.height))
            drawLine(Pk.Brand, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
        }
    }
}

/** 0 until there is something to write, then sweeps to 1 once. Later edits appear at once. */
@Composable
private fun rememberPenStroke(visible: Boolean, delay: Int): Animatable<Float, *> {
    val a = remember { Animatable(0f) }
    LaunchedEffect(visible) {
        if (visible) a.animateTo(1f, tween(520, delay, FastOutSlowInEasing)) else a.snapTo(0f)
    }
    return a
}

/** Interlaced sine bands, the fine-line pattern banks print so that erasures show. */
private fun DrawScope.drawSecurityPrint() {
    val lines = 15
    val steps = 64
    repeat(lines) { i ->
        val path = Path()
        for (s in 0..steps) {
            val t = s / steps.toFloat()
            val phase = i * 0.42
            val y = size.height * (0.5f + 0.34f * (sin(t * 2.2 * PI + phase) * sin(t * PI * 0.9 + i * 0.11)).toFloat() + (i - lines / 2) * 0.022f)
            if (s == 0) path.moveTo(0f, y) else path.lineTo(t * size.width, y)
        }
        drawPath(path, Pk.LeafPrint.copy(alpha = 0.34f), style = Stroke(0.7.dp.toPx()))
    }
}

/** The printed part: rules, digit boxes and the small labels. */
private fun DrawScope.drawFieldForm(measurer: TextMeasurer, f: Field, box: Rect, outlined: Boolean) {
    val rule = Pk.Brand.copy(alpha = 0.45f)
    val hair = 0.8.dp.toPx()
    when (f) {
        Field.DATE, Field.ACCOUNT -> {
            val n = digitBoxes(f)
            val b = digitStrip(box, n)
            val cell = b.width / n
            drawRect(Color.White.copy(alpha = 0.75f), b.topLeft, b.size)
            drawRect(rule, b.topLeft, b.size, style = Stroke(hair))
            for (i in 1 until n) drawLine(rule, Offset(b.left + i * cell, b.top), Offset(b.left + i * cell, b.bottom), hair)
        }
        Field.FIGURES -> if (outlined) {
            val b = figuresBox(box)
            drawRect(Color.White.copy(alpha = 0.75f), b.topLeft, b.size)
            drawRect(rule, b.topLeft, b.size, style = Stroke(hair))
        }
        Field.WORDS -> wordsRules(box).forEach { y ->
            drawLine(rule, Offset(box.left, box.top + box.height * y), Offset(box.right, box.top + box.height * y), hair)
        }
        Field.SIGNATURE -> drawLine(rule, Offset(box.left + box.width * 0.2f, box.bottom), Offset(box.right, box.bottom), hair)
        else -> drawLine(rule, Offset(box.left, box.bottom - box.height * 0.08f), Offset(box.right, box.bottom - box.height * 0.08f), hair)
    }
    val label = when (f) {
        Field.PAYEE -> "Pay"
        Field.WORDS -> "Rupees"
        Field.FIGURES -> "₹"
        Field.NAME -> "Name"
        Field.ACCOUNT -> "A/c"
        else -> return
    }
    val m = measurer.measure(label, TextStyle(fontFamily = Anek, fontWeight = FontWeight.Medium, fontSize = (size.width * 0.028f).toSp(), color = Pk.Brand))
    val onRule = size.width * 0.007f   // how far a label's baseline sits above its rule
    val baseline = when (f) {
        Field.WORDS -> box.top + box.height * wordsRules(box).first() - onRule
        Field.PAYEE, Field.NAME -> box.bottom - box.height * 0.08f - onRule
        else -> box.center.y + size.width * 0.028f * 0.32f   // half of Anek's cap height: centred in the box
    }
    drawText(m, topLeft = Offset(box.left + size.width * 0.008f, baseline - m.firstBaseline))
}

/** A cheque gives the words two short lines, a slip one long one. Offsets are shares of the field's height. */
private fun DrawScope.wordsRules(box: Rect) = if (box.width < size.width * 0.8f) listOf(0.48f, 0.98f) else listOf(0.90f)

private fun digitBoxes(f: Field) = if (f == Field.DATE) 8 else 14
private fun digitStrip(box: Rect, n: Int): Rect {
    val left = if (n == 8) box.left else box.left + box.width * 0.12f
    val h = minOf(box.height * 0.8f, (box.right - left) / n * 1.35f)
    return Rect(left, box.center.y - h / 2, box.right, box.center.y + h / 2)
}
private fun figuresBox(box: Rect) = Rect(box.left, box.center.y - box.height * 0.36f, box.right, box.center.y + box.height * 0.36f)

private fun DrawScope.drawWriting(measurer: TextMeasurer, f: Field, box: Rect, text: String) {
    fun style(size: Float) = TextStyle(fontFamily = Handwriting, color = Pk.Pen, fontSize = size.toSp())
    val em = size.width * 0.042f
    when (f) {
        Field.DATE, Field.ACCOUNT -> {
            val n = digitBoxes(f)
            val b = digitStrip(box, n)
            val cell = b.width / n
            text.filter(Char::isDigit).take(n).forEachIndexed { i, c ->
                val m = measurer.measure(c.toString(), style(minOf(em, cell * 0.95f)))
                drawText(m, topLeft = Offset(b.left + cell * (i + 0.5f) - m.size.width / 2, b.center.y - m.size.height * 0.48f))
            }
        }
        Field.WORDS -> {
            // Start after "Rupees"; on a cheque, carry on at the left margin of the second rule.
            val rules = wordsRules(box)
            val indent = size.width * 0.12f
            val first = fitWords(measurer, text, style(em * 0.92f), (box.width - indent).toInt())
            val rest = text.drop(first.length).trim()
            listOf(Triple(first, box.left + indent, rules.first()), Triple(rest, box.left + box.width * 0.02f, rules.last())).forEach { (t, x, y) ->
                if (t.isNotEmpty()) {
                    val m = measurer.measure(t, style(em * 0.92f), maxLines = 1, softWrap = false)
                    drawText(m, topLeft = Offset(x, box.top + box.height * y - m.size.height * 0.80f))
                }
            }
        }
        else -> {
            val x = box.left + if (f == Field.FIGURES) box.width * 0.16f else box.width * 0.11f
            val m = measurer.measure(text, style(em), maxLines = 1, overflow = TextOverflow.Ellipsis,
                constraints = Constraints(maxWidth = (box.right - x).toInt().coerceAtLeast(1)))
            val y = if (f == Field.FIGURES) box.center.y - m.size.height * 0.48f else box.bottom - box.height * 0.08f - m.size.height * 0.80f
            drawText(m, topLeft = Offset(x, y))
        }
    }
}

/** The longest run of whole words that fits in [width]. */
private fun fitWords(measurer: TextMeasurer, text: String, style: TextStyle, width: Int): String {
    var fit = ""
    for (w in text.split(' ')) {
        val next = if (fit.isEmpty()) w else "$fit $w"
        if (measurer.measure(next, style, maxLines = 1, softWrap = false).size.width > width) break
        fit = next
    }
    return fit
}

private fun DrawScope.drawSignature(box: Rect) {
    fun p(x: Float, y: Float) = Offset(box.left + box.width * x, box.top + box.height * y)
    val path = Path().apply {
        p(0.34f, 0.78f).let { moveTo(it.x, it.y) }
        listOf(
            Triple(p(0.40f, 0.10f), p(0.50f, 0.06f), p(0.45f, 0.62f)),
            Triple(p(0.43f, 0.96f), p(0.54f, 0.50f), p(0.57f, 0.52f)),
            Triple(p(0.60f, 0.56f), p(0.57f, 0.84f), p(0.63f, 0.66f)),
            Triple(p(0.68f, 0.44f), p(0.67f, 0.88f), p(0.74f, 0.64f)),
            Triple(p(0.79f, 0.44f), p(0.78f, 0.80f), p(0.94f, 0.50f)),
        ).forEach { (a, b, c) -> cubicTo(a.x, a.y, b.x, b.y, c.x, c.y) }
    }
    drawPath(path, Pk.Pen, style = Stroke(size.width * 0.005f, cap = StrokeCap.Round))
}

/** The verdict, as the rubber stamp a clerk would bring down on the paper. */
@Composable
fun VerdictStamp(worst: Severity, modifier: Modifier = Modifier) {
    val (hi, en) = when (worst) {
        Severity.ERROR -> "रुकिए" to "FIX FIRST"
        Severity.WARNING -> "जाँचें" to "RE-CHECK"
        else -> "पक्का" to "READY"
    }
    val color = Pk.color(if (worst == Severity.TIP) Severity.PASS else worst)
    val drop = remember { Animatable(0f) }
    val haptics by rememberUpdatedState(LocalHapticFeedback.current)
    LaunchedEffect(Unit) {
        drop.animateTo(1f, tween(240, delayMillis = 260, easing = FastOutSlowInEasing))
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }
    val shape = RoundedCornerShape(6.dp)
    Column(
        modifier
            .graphicsLayer {
                val s = 1.5f - 0.5f * drop.value
                scaleX = s; scaleY = s; rotationZ = -7f; alpha = drop.value
            }
            .clip(shape).border(2.5.dp, color, shape).padding(3.5.dp)
            .border(1.dp, color, RoundedCornerShape(3.dp))
            .padding(horizontal = 14.dp, vertical = 3.dp)
            .clearAndSetSemantics { },   // the headline next to it says the same thing
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(hi, color = color, style = MaterialTheme.typography.headlineMedium, fontSize = 27.sp, lineHeight = 36.sp)
        Text(en, color = color, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, lineHeight = 15.sp)
    }
}
