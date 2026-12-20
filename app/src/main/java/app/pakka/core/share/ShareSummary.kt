package app.pakka.core.share

import app.pakka.core.cheque.DocKind
import app.pakka.core.cheque.Severity
import app.pakka.core.cheque.Verdict
import app.pakka.core.voice.HindiSpeech

/**
 * The result as plain text, for a person to send to a family member through the share sheet.
 * Pakka itself never sends it anywhere: the app has no internet permission, and the person picks
 * the app that sends it. Long digit runs (account and phone numbers) are masked to the last four.
 */
object ShareSummary {

    /** The verdict as a title and one line under it, in one language. Shared by the result screen and the text. */
    fun headline(v: Verdict, kind: DocKind, english: Boolean = false): Pair<String, String> {
        val n = v.errors.size
        return if (english) when {
            n > 0 -> "$n problem${if (n > 1) "s" else ""} found" to "Don't hand it over yet."
            v.warnings.isNotEmpty() -> "Please check once more" to "Look at this before you hand it over."
            else -> "Ready for the bank" to "This ${kind.en.lowercase()} is pakka."
        } else when {
            n > 0 -> "$n गड़बड़ी मिली" to "अभी बैंक में न दें।"
            v.warnings.isNotEmpty() -> "एक बार जाँच लें" to "बैंक में देने से पहले यह देख लें।"
            else -> "${kind.hi} ${if (kind.isSlip) "पक्की" else "पक्का"} है" to "बैंक में देने के लिए तैयार है।"
        }
    }

    fun text(kind: DocKind, v: Verdict, english: Boolean = false): String {
        val (title, line) = headline(v, kind, english)
        val lines = mutableListOf("Pakka: ${if (english) kind.en else kind.hi}", title, line)
        val toFix = v.findings.filter { it.severity == Severity.ERROR || it.severity == Severity.WARNING }
        if (toFix.isNotEmpty()) lines += ""
        toFix.forEach { f ->
            val mark = if (f.severity == Severity.ERROR) "✗" else "!"
            lines += if (english) "$mark ${f.field.en}: ${f.en}" else "$mark ${f.field.hi}: ${HindiSpeech.hindiDates(f.hi)}"
        }
        val fine = v.findings.count { it.severity == Severity.PASS }
        if (fine > 0) lines += if (english) "✓ $fine checks passed" else "✓ $fine बातें ठीक हैं"
        lines += ""
        lines += if (english) "Checked on the phone by Pakka. Nothing was sent online." else "पक्का ने फ़ोन पर ही जाँचा। कुछ भी ऑनलाइन नहीं भेजा गया।"
        return mask(lines.joinToString("\n"))
    }

    /** Nine or more digits in a row, allowing single spaces or dashes between them. */
    private val LONG_NUMBER = Regex("""\d(?:[ -]?\d){8,}""")

    fun mask(s: String): String = LONG_NUMBER.replace(s) { m ->
        "XXXX " + m.value.filter(Char::isDigit).takeLast(4)
    }
}
