package app.pakka.core

import app.pakka.core.cheque.ChequeGeometry
import app.pakka.core.cheque.DocKind
import app.pakka.core.cheque.Field
import app.pakka.core.cheque.LayoutDetector
import app.pakka.core.cheque.NRect
import app.pakka.core.cheque.OcrWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Synthetic OCR output for cheque leaves whose fields sit away from the CTS default.
 * Every word is (text, left, top, width, height) in normalised cheque coordinates.
 */
class LayoutDetectorTest {

    private fun w(t: String, l: Float, top: Float, wd: Float = 0.05f, h: Float = 0.04f) = OcrWord(t, NRect(l, top, l + wd, top + h))

    /** A leaf printed ~7% lower than the default, like several PSU banks' leaves. */
    private val shiftedLeaf = listOf(
        w("STATE", 0.03f, 0.03f), w("BANK", 0.09f, 0.03f), w("OF", 0.15f, 0.03f), w("INDIA", 0.19f, 0.03f),
        // date legend + handwritten date
        w("D", 0.74f, 0.10f, 0.02f), w("D", 0.77f, 0.10f, 0.02f), w("M", 0.80f, 0.10f, 0.02f),
        w("M", 0.83f, 0.10f, 0.02f), w("Y", 0.86f, 0.10f, 0.02f), w("Y", 0.89f, 0.10f, 0.02f),
        w("15122026", 0.75f, 0.15f, 0.2f),
        // Pay line at y≈0.30 (default PAYEE band ends at 0.32: handwriting at 0.28–0.33 straddles it)
        w("Pay", 0.03f, 0.29f, 0.04f), w("Ramesh", 0.15f, 0.275f, 0.1f, 0.05f), w("Traders", 0.27f, 0.28f, 0.1f, 0.05f),
        w("or", 0.86f, 0.29f, 0.02f), w("Bearer", 0.89f, 0.29f, 0.07f),
        // Rupees line at y≈0.42 and second words line
        w("Rupees", 0.03f, 0.40f, 0.07f), w("Forty", 0.13f, 0.385f, 0.08f, 0.05f), w("seven", 0.23f, 0.385f, 0.08f, 0.05f),
        w("thousand", 0.33f, 0.385f, 0.1f, 0.05f), w("eight", 0.05f, 0.53f, 0.07f, 0.05f), w("hundred", 0.14f, 0.53f, 0.1f, 0.05f),
        w("fifty", 0.26f, 0.53f, 0.07f, 0.05f), w("Only", 0.35f, 0.53f, 0.06f, 0.05f),
        // ₹ box at y≈0.55, left edge 0.70 (default FIGURES starts at 0.72, ends 0.54)
        w("₹", 0.70f, 0.53f, 0.02f), w("47,850/-", 0.75f, 0.525f, 0.15f, 0.05f),
        // signature
        w("Please", 0.70f, 0.86f, 0.06f, 0.03f), w("sign", 0.77f, 0.86f, 0.04f, 0.03f), w("above", 0.82f, 0.86f, 0.06f, 0.03f),
    )

    private fun text(g: ChequeGeometry, f: Field) =
        shiftedLeaf.filter { g.fieldAt(it.box.centerX, it.box.centerY) == f }.joinToString(" ") { it.text }

    @Test fun anchorsAllFiveFieldsAndNamesBank() {
        val g = LayoutDetector.detect(shiftedLeaf)
        assertEquals(DocKind.CHEQUE.fields.toSet(), g.anchored)
        assertEquals("SBI", g.bank)
    }

    @Test fun handwritingLandsInTheRightFields() {
        val g = LayoutDetector.detect(shiftedLeaf)
        assertTrue(text(g, Field.PAYEE).contains("Ramesh Traders"))
        assertTrue(text(g, Field.WORDS).contains("Forty seven thousand eight hundred fifty Only"))
        assertTrue(text(g, Field.FIGURES).contains("47,850/-"))
        assertTrue(text(g, Field.DATE).contains("15122026"))
        assertTrue("payee must not leak into words", !text(g, Field.WORDS).contains("Ramesh"))
        assertTrue("signature label is below the signing zone", !text(g, Field.SIGNATURE).contains("sign"))
    }

    @Test fun defaultLayoutMisplacesTheShiftedSecondLine() {
        // The reason the detector exists: on this leaf the fixed map drops the second words line.
        val g = ChequeGeometry.DEFAULT
        assertTrue(!text(g, Field.WORDS).contains("fifty"))
    }

    @Test fun noAnchorsFallsBackToDefault() {
        val g = LayoutDetector.detect(listOf(w("47850", 0.8f, 0.4f)))
        assertTrue(g.anchored.isEmpty())
        assertNull(g.bank)
        assertEquals(ChequeGeometry.DEFAULT.regions, g.regions)
    }

    @Test fun ignoresAnchorWordsInImplausiblePlaces() {
        // "Pay" handwritten as a payee name on the right must not move the payee line.
        val g = LayoutDetector.detect(listOf(w("Pay", 0.6f, 0.2f), w("rupees", 0.6f, 0.4f)))
        assertTrue(g.anchored.isEmpty())
    }

    @Test fun dateLegendReadAsOneToken() {
        val g = LayoutDetector.detect(listOf(w("DDMMYYYY", 0.74f, 0.17f, 0.2f, 0.03f), w("15122026", 0.74f, 0.08f, 0.2f)))
        assertEquals(setOf(Field.DATE), g.anchored)
        assertEquals(Field.DATE, g.fieldAt(0.84f, 0.10f))
    }
}
