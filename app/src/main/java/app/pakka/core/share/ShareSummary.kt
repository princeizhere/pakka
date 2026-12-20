package app.pakka.core.share

import app.pakka.core.cheque.DocKind
import app.pakka.core.cheque.Severity
import app.pakka.core.cheque.Verdict

/**
 * The result as plain text, for a person to send to a family member through the share sheet.
 * Pakka itself never sends it anywhere: the app has no internet permission, and the person picks
 * the app that sends it. Long digit runs (account and phone numbers) are masked to the last four.
 */
object ShareSummary {

    /** One line in Hindi and one in English, shared by the result screen and the shared text. */
    fun headline(v: Verdict, kind: DocKind): Pair<String, String> {
        val n = v.errors.size
        return when {
            n > 0 -> "$n गड़बड़ी मिली" to "$n problem${if (n > 1) "s" else ""} found. Don't hand it over yet."
            v.warnings.isNotEmpty() -> "एक बार जाँच लें" to "Please check this before you hand it over."
            else -> "${kind.hi} पक्का है" to "Ready for the bank."
        }
    }

    fun text(kind: DocKind, v: Verdict): String {
        val (hi, en) = headline(v, kind)
        val lines = mutableListOf("Pakka: ${kind.hi} / ${kind.en}", hi, en)
        val toFix = v.findings.filter { it.severity == Severity.ERROR || it.severity == Severity.WARNING }
        if (toFix.isNotEmpty()) lines += ""
        toFix.forEach { f ->
            val mark = if (f.severity == Severity.ERROR) "✗" else "!"
            lines += "$mark ${f.field.hi} (${f.field.en}): ${f.hi}"
            lines += "   ${f.en}"
        }
        val fine = v.findings.count { it.severity == Severity.PASS }
        if (fine > 0) lines += "✓ $fine बातें ठीक हैं ($fine checks passed)"
        lines += ""
        lines += "फ़ोन पर ही जाँचा गया। Checked on the phone by Pakka, nothing was sent online."
        return mask(lines.joinToString("\n"))
    }

    /** Nine or more digits in a row, allowing single spaces or dashes between them. */
    private val LONG_NUMBER = Regex("""\d(?:[ -]?\d){8,}""")

    fun mask(s: String): String = LONG_NUMBER.replace(s) { m ->
        "XXXX " + m.value.filter(Char::isDigit).takeLast(4)
    }
}
