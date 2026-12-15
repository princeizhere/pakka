package app.pakka.core.cheque

import java.time.LocalDate

/** The handwritten fields on a cheque or bank slip that decide whether it goes through. */
enum class Field(val en: String, val hi: String) {
    DATE("Date", "तारीख"),
    PAYEE("Pay", "किसको"),
    WORDS("Rupees (in words)", "रकम शब्दों में"),
    FIGURES("₹ (in figures)", "रकम अंकों में"),
    SIGNATURE("Signature", "हस्ताक्षर"),
    NAME("Account holder", "खाताधारक का नाम"),
    ACCOUNT("Account number", "खाता संख्या"),
}

/** The paper instruments Pakka understands. Slips use Pakka's own generic layout (see SlipLayout). */
enum class DocKind(val en: String, val hi: String, val aspect: Float, val fields: List<Field>) {
    CHEQUE("Cheque", "चेक", ChequeLayout.ASPECT,
        listOf(Field.DATE, Field.PAYEE, Field.WORDS, Field.FIGURES, Field.SIGNATURE)),
    DEPOSIT_SLIP("Cash deposit slip", "नकद जमा पर्ची", SlipLayout.ASPECT,
        listOf(Field.DATE, Field.NAME, Field.ACCOUNT, Field.FIGURES, Field.WORDS, Field.SIGNATURE)),
    WITHDRAWAL_SLIP("Withdrawal slip", "निकासी पर्ची", SlipLayout.ASPECT,
        listOf(Field.DATE, Field.NAME, Field.ACCOUNT, Field.FIGURES, Field.WORDS, Field.SIGNATURE));

    val regions: Map<Field, NRect> get() = if (this == CHEQUE) ChequeLayout.regions else SlipLayout.regions
    val isSlip get() = this != CHEQUE
}

/**
 * Pakka's generic bank-slip layout (deposit and withdrawal share it). Real slips differ by bank;
 * this template is what the bundled specimens and the Fill guide use. Per-bank templates are
 * calibration work for real slips, not something to guess.
 */
object SlipLayout {
    const val ASPECT = 2.0f

    val regions: Map<Field, NRect> = linkedMapOf(
        Field.DATE to NRect(0.64f, 0.04f, 0.98f, 0.18f),
        Field.NAME to NRect(0.02f, 0.20f, 0.98f, 0.33f),
        Field.ACCOUNT to NRect(0.02f, 0.35f, 0.68f, 0.48f),
        Field.FIGURES to NRect(0.70f, 0.35f, 0.98f, 0.48f),
        Field.WORDS to NRect(0.02f, 0.50f, 0.98f, 0.64f),
        Field.SIGNATURE to NRect(0.58f, 0.66f, 0.98f, 0.86f),   // ends above the printed "Please sign above"
    )
}

/** Normalised rectangle (0..1 of the cheque width/height). */
data class NRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    fun contains(x: Float, y: Float) = x in left..right && y in top..bottom
    val centerX get() = (left + right) / 2
    val centerY get() = (top + bottom) / 2
}

/**
 * Field positions on a CTS-2010 cheque leaf (203 x 92 mm, aspect ~2.2).
 * CTS-2010 standardises size and zones, but banks differ by a few millimetres, so the
 * reader first looks for the printed labels ([LayoutDetector]) and uses these default zones
 * only for fields whose label it can't find.
 */
object ChequeLayout {
    const val ASPECT = 2.2f

    val regions: Map<Field, NRect> = linkedMapOf(
        Field.DATE to NRect(0.70f, 0.04f, 0.98f, 0.18f),
        Field.PAYEE to NRect(0.02f, 0.18f, 0.82f, 0.32f),
        Field.WORDS to NRect(0.02f, 0.32f, 0.72f, 0.54f),
        Field.FIGURES to NRect(0.72f, 0.34f, 0.98f, 0.54f),
        Field.SIGNATURE to NRect(0.60f, 0.56f, 0.98f, 0.82f),
    )

    /** Pick the field for a piece of text by where its centre lies (null = outside, e.g. MICR band). */
    fun fieldAt(x: Float, y: Float): Field? =
        regions.entries.firstOrNull { it.value.contains(x, y) }?.key
}

/** What Pakka read off the paper. Null means the field had no handwriting we could read. */
data class ChequeReading(
    val dateText: String?,
    val payeeText: String?,
    val wordsText: String?,
    val figuresText: String?,
    /** Fraction of dark "ink" pixels in the signature zone; null if not measured. */
    val signatureInk: Float?,
    /** Second, independent transcription of the words line by the on-device VLM; null if not run. */
    val wordsSecondText: String? = null,
    /** Slips only. */
    val nameText: String? = null,
    val accountText: String? = null,
)

/** What the user asked for in Guide mode, used to check the paper matches their intent. */
data class Expected(val amount: Long?, val payee: String?, val date: LocalDate?)

enum class Severity { ERROR, WARNING, TIP, PASS }

data class Finding(
    val code: String,
    val field: Field,
    val severity: Severity,
    val en: String,
    val hi: String,
)

data class Verdict(
    val findings: List<Finding>,
    val figuresValue: Long?,
    val wordsValue: Long?,
    val date: LocalDate?,
) {
    val errors get() = findings.filter { it.severity == Severity.ERROR }
    val warnings get() = findings.filter { it.severity == Severity.WARNING }
    val isReady get() = errors.isEmpty() && warnings.isEmpty()

    fun worstFor(field: Field): Severity? =
        findings.filter { it.field == field }.minByOrNull { it.severity.ordinal }?.severity
}
