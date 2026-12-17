package app.pakka.vision

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import app.pakka.agent.Tracer
import app.pakka.core.cheque.ChequeDateParser
import app.pakka.core.cheque.ChequeGeometry
import app.pakka.core.cheque.ChequeReading
import app.pakka.core.cheque.DocKind
import app.pakka.core.cheque.DocumentPresence
import app.pakka.core.cheque.Field
import app.pakka.core.cheque.LayoutDetector
import app.pakka.core.cheque.NRect
import app.pakka.core.cheque.OcrWord
import app.pakka.core.slip.AccountCheck
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max

/**
 * Reads a cheque image into structured fields, entirely on-device.
 *
 * Text is assigned to fields per *word* (ML Kit element), not per line, because handwriting on
 * the words line and the figures box often shares a baseline and OCR merges them into one line.
 */
class ChequeReader {

    data class Word(val text: String, val box: NRect, val field: Field?)

    data class Output(
        val bitmap: Bitmap,
        val reading: ChequeReading,
        val words: List<Word>,
        val geometry: ChequeGeometry,
        /** False when the picture doesn't seem to show this kind of paper: no verdict should be given. */
        val documentVisible: Boolean,
    )

    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    suspend fun read(input: Bitmap, tracer: Tracer, kind: DocKind = DocKind.CHEQUE): Output {
        // A portrait photo of a landscape cheque could be rotated either way: try both, keep the
        // reading that lands more words inside cheque fields.
        val rotations = if (input.height > input.width) listOf(90f, 270f) else listOf(0f)
        var bmp: Bitmap? = null
        var words: List<Word> = emptyList()
        var geo = ChequeGeometry.DEFAULT
        val recognised = mutableListOf<String>()
        for (deg in rotations) {
            val suffix = if (deg == 0f) "" else " (${deg.toInt()}°)"
            val b = tracer.step("Straighten & size image$suffix", "Android graphics", { "${it.width}×${it.height}px" }) {
                withContext(Dispatchers.Default) { normalise(input, deg) }
            }
            val text = tracer.step("Read printed + handwritten text$suffix", "ML Kit Text Recognition v2 · on-device", {
                "${it.textBlocks.sumOf { blk -> blk.lines.size }} lines"
            }) {
                recognizer.process(InputImage.fromBitmap(b, 0)).await()
            }
            val raw = rawWords(text, b.width, b.height)
            raw.mapTo(recognised) { it.text }
            val g = if (kind == DocKind.CHEQUE) {
                tracer.step("Find printed anchors$suffix", "Layout detector (Pay · Rupees · ₹ · DDMMYYYY · sign)", { gg ->
                    "${gg.anchored.size}/5 fields anchored" + (gg.bank?.let { " · $it" } ?: "")
                }) {
                    withContext(Dispatchers.Default) { LayoutDetector.detect(raw) }
                }
            } else {
                ChequeGeometry(kind.regions, emptySet(), null)
            }
            val layoutName = when {
                kind.isSlip -> "Pakka slip template"
                g.anchored.isEmpty() -> "CTS-2010 default layout"
                else -> "Anchored layout"
            }
            val placed = tracer.step("Locate ${kind.en.lowercase()} fields$suffix", layoutName, { ws ->
                "${ws.count { it.field != null }} words placed in ${ws.mapNotNull { it.field }.distinct().size} fields"
            }) {
                withContext(Dispatchers.Default) { place(raw, g) }
            }
            if (bmp == null || score(placed, g) > score(words, geo)) {
                bmp = b; words = placed; geo = g
            }
            if (words.count { it.field != null } >= 6) break
        }
        val image = bmp!!
        val geometry = geo
        val ink = tracer.step("Look for a signature", "Ink-density analysis", { "%.1f%% ink".format(it * 100) }) {
            withContext(Dispatchers.Default) { inkRatio(image, geometry.regions.getValue(Field.SIGNATURE)) }
        }
        val dateText = join(words, Field.DATE).let { first ->
            if (ChequeDateParser.parse(first) is ChequeDateParser.Result.Ok) first
            else rereadBoxes(image, geometry, Field.DATE, tracer) {
                ChequeDateParser.parse(it) is ChequeDateParser.Result.Ok
            } ?: first
        }
        val accountText = join(words, Field.ACCOUNT).let { first ->
            if (!kind.isSlip) first
            else rereadBoxes(image, geometry, Field.ACCOUNT, tracer) {
                AccountCheck.digits(it).length > AccountCheck.digits(first).length
            } ?: first
        }
        val reading = ChequeReading(
            dateText = dateText,
            payeeText = join(words, Field.PAYEE),
            wordsText = join(words, Field.WORDS),
            figuresText = join(words, Field.FIGURES),
            signatureInk = ink,
            nameText = join(words, Field.NAME),
            accountText = accountText,
        )
        return Output(image, reading, words, geometry, DocumentPresence.isVisible(recognised, kind))
    }

    /**
     * Second look at a field written one digit per box, which OCR tends to skip over in a full-page
     * read. Returns the new text only if it is [better]; otherwise the first reading stands.
     */
    private suspend fun rereadBoxes(
        image: Bitmap, geometry: ChequeGeometry, field: Field, tracer: Tracer, better: (String) -> Boolean,
    ): String? = tracer.step("Re-read ${field.en.lowercase()} boxes", "OpenCV digit strip → ML Kit · on-device", { it ?: "no better reading" }) {
        val strip = withContext(Dispatchers.Default) { BoxedDigits.strip(image, geometry.regions.getValue(field)) }
        strip?.let { recognizer.process(InputImage.fromBitmap(it, 0)).await().text.replace('\n', ' ').trim() }
            ?.takeIf { it.isNotEmpty() && better(it) }
    }

    fun close() = recognizer.close()

    // ---------------------------------------------------------------------------------

    private fun normalise(src: Bitmap, degrees: Float): Bitmap {
        var b = src
        if (degrees != 0f) {
            b = Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(degrees) }, true)
        }
        val maxW = 2000
        if (b.width > maxW) {
            val h = (b.height * maxW.toFloat() / b.width).toInt()
            b = Bitmap.createScaledBitmap(b, maxW, h, true)
        }
        return if (b.config == Bitmap.Config.ARGB_8888) b else b.copy(Bitmap.Config.ARGB_8888, false)
    }

    /** Placed words plus a bonus per printed anchor found: the right rotation finds the labels. */
    private fun score(ws: List<Word>, g: ChequeGeometry) = ws.count { it.field != null } + 3 * g.anchored.size

    private fun rawWords(text: Text, w: Int, h: Int): List<OcrWord> = buildList {
        for (block in text.textBlocks) for (line in block.lines) for (el in line.elements) {
            val r = el.boundingBox ?: continue
            add(OcrWord(el.text, NRect(r.left / w.toFloat(), r.top / h.toFloat(), r.right / w.toFloat(), r.bottom / h.toFloat())))
        }
    }

    private fun place(raw: List<OcrWord>, g: ChequeGeometry): List<Word> = raw.mapNotNull { ow ->
        val field = g.fieldAt(ow.box.centerX, ow.box.centerY)
        clean(field, ow.text)?.let { Word(it, ow.box, field) }
    }

    /** Drop the words a bank prints on every leaf so only handwriting reaches the rules. */
    private fun clean(field: Field?, raw: String): String? {
        val t = raw.trim()
        if (t.isEmpty()) return null
        val lower = t.lowercase().trim('.', ',', ':')
        return when (field) {
            Field.PAYEE -> t.takeUnless { lower in setOf("pay", "or", "bearer", "order", "or bearer") }
            Field.WORDS -> t.takeUnless { lower in setOf("rupees", "rupee", "rs", "रुपये", "रुपए", "(in", "words)") }
            Field.FIGURES -> t.replace("₹", "").takeUnless { it.isBlank() || lower in setOf("rs", "rs.", "₹") }
            Field.DATE -> t.filter { it.isDigit() || it in "/-." }.takeUnless { it.isEmpty() }
            Field.SIGNATURE -> null   // a signature is judged by ink, never by OCR
            Field.NAME -> t.takeUnless { lower in setOf("name", "of", "account", "holder", "a/c", "depositor", "(in", "capitals)", "capitals") }
            Field.ACCOUNT -> t.takeUnless { lower in setOf("a/c", "a/c.", "no", "no.", "account", "number") }
            null -> t
        }
    }

    /**
     * Reading order for a field: cluster words into lines (a word joins a line when its centre
     * sits within half a word-height of the line), then read lines top-down, words left-right.
     * Robust to the up/down drift of handwriting, unlike fixed horizontal bands.
     */
    private fun join(words: List<Word>, field: Field): String? {
        val mine = words.filter { it.field == field }.sortedBy { it.box.top }
        if (mine.isEmpty()) return null
        val lines = mutableListOf<MutableList<Word>>()
        for (w in mine) {
            val h = w.box.bottom - w.box.top
            val line = lines.firstOrNull { l ->
                val ref = l.first()
                kotlin.math.abs(ref.box.centerY - w.box.centerY) < max(h, ref.box.bottom - ref.box.top) * 0.5f
            }
            if (line != null) line += w else lines += mutableListOf(w)
        }
        return lines
            .sortedBy { l -> l.minOf { it.box.top } }
            .joinToString(" ") { l -> l.sortedBy { it.box.left }.joinToString(" ") { it.text } }
            .takeIf { it.isNotBlank() }
    }

    /**
     * Share of pixels in [region] that are much darker than the paper around them.
     * Adaptive to lighting: the threshold follows the region's own median brightness.
     */
    private fun inkRatio(bmp: Bitmap, region: NRect): Float {
        val x0 = (region.left * bmp.width).toInt().coerceIn(0, bmp.width - 1)
        val y0 = (region.top * bmp.height).toInt().coerceIn(0, bmp.height - 1)
        val x1 = (region.right * bmp.width).toInt().coerceIn(x0 + 1, bmp.width)
        val y1 = (region.bottom * bmp.height).toInt().coerceIn(y0 + 1, bmp.height)
        val w = x1 - x0
        val h = y1 - y0
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, x0, y0, w, h)
        val lum = IntArray(px.size) { i ->
            val c = px[i]
            (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000
        }
        val hist = IntArray(256)
        lum.forEach { hist[it]++ }
        var acc = 0
        var median = 255
        for (i in 0..255) { acc += hist[i]; if (acc >= lum.size / 2) { median = i; break } }
        val threshold = max(30, (median * 0.55f).toInt())
        val dark = lum.count { it < threshold }
        return dark.toFloat() / lum.size
    }
}

/** Minimal Task -> coroutine bridge (avoids pulling in an extra library for one function). */
suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { cont.resume(it) }
    addOnFailureListener { cont.resumeWithException(it) }
    addOnCanceledListener { cont.cancel() }
}
