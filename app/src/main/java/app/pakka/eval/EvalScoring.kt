package app.pakka.eval

import app.pakka.core.amount.EnglishAmountParser
import app.pakka.core.amount.Fuzzy
import app.pakka.core.amount.WordsFusion
import app.pakka.core.cheque.ChequeDateParser
import app.pakka.core.cheque.ChequeReading
import app.pakka.core.cheque.ChequeRules
import app.pakka.core.cheque.DocKind
import app.pakka.core.cheque.Field
import app.pakka.core.cheque.Verdict
import java.time.LocalDate

/** Ground truth for one test cheque, written by the person who filled it in. */
data class Truth(
    val file: String,
    val date: LocalDate?,
    val payee: String?,
    val wordsAmount: Long?,
    val figuresAmount: Long?,
    val signed: Boolean,
) {
    val plantedMismatch get() = wordsAmount != null && figuresAmount != null && wordsAmount != figuresAmount

    companion object {
        /** CSV: file,date(dd-MM-yyyy or empty),payee,words_amount,figures_amount,signed(yes/no). '#' lines are comments. */
        fun parseCsv(text: String): List<Truth> = text.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") && !it.lowercase().startsWith("file,") }
            .map { line ->
                val c = line.split(',').map { it.trim() }
                require(c.size >= 6) { "Expected 6 columns: $line" }
                Truth(
                    file = c[0],
                    date = c[1].takeIf { it.isNotEmpty() }?.let { (ChequeDateParser.parse(it) as? ChequeDateParser.Result.Ok)?.date },
                    payee = c[2].ifEmpty { null },
                    wordsAmount = c[3].toLongOrNull(),
                    figuresAmount = c[4].toLongOrNull(),
                    signed = c[5].lowercase() in setOf("yes", "y", "true", "1"),
                )
            }.toList()
    }
}

/** How one cheque scored: per-field correctness plus whether a planted words/figures error was caught. */
data class Score(
    val file: String,
    val fields: Map<Field, Boolean>,
    val plantedMismatch: Boolean,
    val mismatchCaught: Boolean,
    val millis: Long,
    /** Words correct from ML Kit alone (the baseline the VLM must beat). */
    val wordsOcrOnly: Boolean = false,
    /** Whether a second (VLM) reading was available for this cheque. */
    val hadSecondReader: Boolean = false,
) {
    val allFieldsCorrect get() = fields.values.all { it }
}

object EvalScoring {

    private val CAUGHT = setOf("WORDS_FIGURES_MISMATCH", "WORDS_FIGURES_MAYBE_MISMATCH", "WORDS_READERS_DISAGREE")

    fun score(truth: Truth, reading: ChequeReading, verdict: Verdict, millis: Long): Score {
        val ocrWords = EnglishAmountParser.parse(reading.wordsText).value
        val words = WordsFusion.fuse(reading.wordsText, reading.wordsSecondText).value
        val figures = ChequeRules.parseFigures(reading.figuresText)
        val date = (ChequeDateParser.parse(reading.dateText) as? ChequeDateParser.Result.Ok)?.date
        val payeeOk = when (val p = truth.payee) {
            null -> reading.payeeText.isNullOrBlank()
            else -> reading.payeeText != null && Fuzzy.similarity(p.lowercase(), reading.payeeText.lowercase()) >= 0.8
        }
        val inkSigned = (reading.signatureInk ?: 0f) >= ChequeRules.SIGNATURE_INK_THRESHOLD
        val fields = mapOf(
            Field.DATE to (date == truth.date),
            Field.PAYEE to payeeOk,
            Field.WORDS to (words == truth.wordsAmount),
            Field.FIGURES to (figures == truth.figuresAmount),
            Field.SIGNATURE to (inkSigned == truth.signed),
        )
        val caught = verdict.findings.any { it.code in CAUGHT }
        return Score(truth.file, fields, truth.plantedMismatch, caught, millis,
            wordsOcrOnly = ocrWords == truth.wordsAmount, hadSecondReader = reading.wordsSecondText != null)
    }

    fun report(scores: List<Score>, device: String): String = buildString {
        val n = scores.size
        appendLine("# Pakka evaluation run")
        appendLine()
        appendLine("Device: $device  ")
        appendLine("Cheques: $n")
        appendLine()
        if (n == 0) return@buildString
        appendLine("| Metric | Result |")
        appendLine("|---|---|")
        appendLine("| All 5 fields correct | ${scores.count { it.allFieldsCorrect }} / $n |")
        DocKind.CHEQUE.fields.forEach { f -> appendLine("| ${f.en} correct | ${scores.count { it.fields[f] == true }} / $n |") }
        val vlm = scores.filter { it.hadSecondReader }
        if (vlm.isNotEmpty()) {
            appendLine("| Words, ML Kit only (VLM runs) | ${vlm.count { it.wordsOcrOnly }} / ${vlm.size} |")
            appendLine("| Words, ML Kit + VLM (VLM runs) | ${vlm.count { it.fields[Field.WORDS] == true }} / ${vlm.size} |")
        } else {
            appendLine("| VLM second reader | not installed |")
        }
        val planted = scores.filter { it.plantedMismatch }
        appendLine("| Planted words≠figures caught | ${planted.count { it.mismatchCaught }} / ${planted.size} |")
        val clean = scores.filter { !it.plantedMismatch }
        appendLine("| False mismatch on matching cheques | ${clean.count { it.mismatchCaught }} / ${clean.size} |")
        val ms = scores.map { it.millis }.sorted()
        appendLine("| Median check time | ${ms[ms.size / 2]} ms |")
        appendLine("| Slowest check | ${ms.last()} ms |")
        appendLine()
        appendLine("| File | Date | Payee | Words | Figures | Sign | Mismatch | ms |")
        appendLine("|---|---|---|---|---|---|---|---|")
        fun m(b: Boolean?) = if (b == true) "✓" else "✗"
        scores.forEach { s ->
            appendLine("| ${s.file} | ${m(s.fields[Field.DATE])} | ${m(s.fields[Field.PAYEE])} | ${m(s.fields[Field.WORDS])} | " +
                "${m(s.fields[Field.FIGURES])} | ${m(s.fields[Field.SIGNATURE])} | " +
                "${if (s.plantedMismatch) (if (s.mismatchCaught) "caught" else "MISSED") else (if (s.mismatchCaught) "false alarm" else "–")} | ${s.millis} |")
        }
    }
}
