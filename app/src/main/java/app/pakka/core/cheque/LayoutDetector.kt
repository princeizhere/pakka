package app.pakka.core.cheque

/** One OCR word on the normalised cheque (0..1 coordinates). */
data class OcrWord(val text: String, val box: NRect)

/**
 * Where each handwritten field is on *this* cheque.
 * [anchored] lists fields placed from printed labels; the rest use the CTS-2010 default.
 */
data class ChequeGeometry(
    val regions: Map<Field, NRect>,
    val anchored: Set<Field>,
    val bank: String?,
) {
    fun fieldAt(x: Float, y: Float): Field? =
        // Smallest containing region wins, so a tight anchored box beats a loose default.
        regions.entries.filter { it.value.contains(x, y) }
            .minByOrNull { (it.value.right - it.value.left) * (it.value.bottom - it.value.top) }?.key

    companion object {
        val DEFAULT = ChequeGeometry(ChequeLayout.regions, emptySet(), null)
    }
}

/**
 * Finds the cheque's own layout from the labels every CTS-2010 leaf prints: "Pay", "or Bearer",
 * "Rupees", the ₹ box, the DD MM YYYY date-box legend and "Please sign above".
 *
 * Bank leaves differ by a few millimetres. Instead of hard-coding per-bank coordinates (which
 * would need measured leaves for every bank), each field is placed relative to its printed label,
 * so the reader follows whatever layout is in front of the camera. Fields whose label isn't
 * found keep the default CTS position.
 */
object LayoutDetector {

    private val BANKS = listOf(
        "state bank of india" to "SBI", "hdfc bank" to "HDFC Bank", "icici bank" to "ICICI Bank",
        "punjab national bank" to "PNB", "bank of baroda" to "Bank of Baroda", "canara bank" to "Canara Bank",
        "axis bank" to "Axis Bank", "kotak" to "Kotak Mahindra Bank", "union bank" to "Union Bank of India",
        "bank of india" to "Bank of India", "indian bank" to "Indian Bank", "central bank" to "Central Bank of India",
        "idfc first" to "IDFC FIRST Bank", "yes bank" to "Yes Bank", "indusind" to "IndusInd Bank",
        "india post" to "India Post Payments Bank", "sample bank" to "Specimen",
    )

    private val DATE_LEGEND = Regex("^(d|dd|m|mm|y|yy|yyyy|ddmmyyyy|ddmmyy)$")

    fun detect(words: List<OcrWord>): ChequeGeometry {
        val norm = words.map { it to it.text.lowercase().trim('.', ',', ':', ';', '(', ')') }
        fun find(pred: (String, NRect) -> Boolean) = norm.filter { (w, t) -> pred(t, w.box) }.map { it.first }

        val regions = ChequeLayout.regions.toMutableMap()
        val anchored = mutableSetOf<Field>()

        // "or Bearer" / "or Order" bounds the payee line on the right.
        val bearer = find { t, b -> (t == "bearer" || t == "order") && b.centerX > 0.6f && b.centerY < 0.5f }
            .minByOrNull { it.box.left }

        // PAYEE: right of the printed "Pay".
        find { t, b -> t == "pay" && b.centerX < 0.25f && b.centerY in 0.08f..0.5f }.minByOrNull { it.box.top }?.let { pay ->
            val cy = pay.box.centerY
            val right = (bearer?.box?.left ?: 0.86f) - 0.005f
            regions[Field.PAYEE] = NRect(pay.box.right + 0.005f, cy - 0.085f, right.coerceAtLeast(pay.box.right + 0.2f), cy + 0.055f)
            anchored += Field.PAYEE
        }

        // FIGURES: the ₹ / Rs. box on the right.
        val rupeeSign = find { t, b -> (t == "₹" || t == "rs" || t == "rs." || t.startsWith("₹")) && b.centerX > 0.55f && b.centerY in 0.2f..0.7f }
            .minByOrNull { it.box.left }
        rupeeSign?.let { r ->
            val cy = r.box.centerY
            regions[Field.FIGURES] = NRect(r.box.left - 0.01f, cy - 0.085f, 0.99f, cy + 0.085f)
            anchored += Field.FIGURES
        }

        // WORDS: from "Rupees", two handwriting lines tall, stopping before the figures box.
        find { t, b -> (t == "rupees" || t == "rupee") && b.centerX < 0.3f && b.centerY in 0.15f..0.7f }.minByOrNull { it.box.top }?.let { rs ->
            val cy = rs.box.centerY
            val right = (regions.getValue(Field.FIGURES).left - 0.005f).coerceIn(0.5f, 0.8f)
            val top = maxOf(cy - 0.075f, regions.getValue(Field.PAYEE).bottom)
            regions[Field.WORDS] = NRect(0.01f, top, right, cy + 0.17f)
            anchored += Field.WORDS
        }

        // DATE: the DD MM YYYY legend printed next to the date boxes (top right).
        val legend = find { t, b -> DATE_LEGEND.matches(t) && b.centerX > 0.55f && b.centerY < 0.35f }
        // OCR returns the legend either letter by letter or as one "DDMMYYYY" token.
        if (legend.size >= 3 || legend.any { it.text.length >= 6 }) {
            val l = legend.minOf { it.box.left }
            val t = legend.minOf { it.box.top }
            val b = legend.maxOf { it.box.bottom }
            // The legend sits just above or just below the boxes: cover both sides of it.
            // A faint legend is often read only in part, so it may move the left edge out, never in.
            val left = minOf(l - 0.02f, ChequeLayout.regions.getValue(Field.DATE).left)
            regions[Field.DATE] = NRect(left, (t - 0.12f).coerceAtLeast(0f), 0.995f,
                (b + 0.12f).coerceAtMost(regions.getValue(Field.PAYEE).top + 0.02f).coerceAtLeast(b + 0.02f))
            anchored += Field.DATE
        }

        // SIGNATURE: the zone above "Please sign above" / "Authorised signatory".
        find { t, b -> (t == "sign" || t.startsWith("signator") || t == "signature") && b.centerX > 0.45f && b.centerY > 0.5f }
            .maxByOrNull { it.box.top }?.let { s ->
                val line = norm.map { it.first }.filter { kotlin.math.abs(it.box.centerY - s.box.centerY) < 0.02f && it.box.centerX > 0.45f }
                val left = line.minOf { it.box.left }
                val top = line.minOf { it.box.top }
                regions[Field.SIGNATURE] = NRect((left - 0.12f).coerceAtLeast(0.45f), (top - 0.24f).coerceAtLeast(0.4f), 0.995f, top - 0.005f)
                anchored += Field.SIGNATURE
            }

        val allText = norm.joinToString(" ") { it.second }
        val bank = BANKS.firstOrNull { allText.contains(it.first) }?.second

        return ChequeGeometry(regions, anchored, bank)
    }
}
