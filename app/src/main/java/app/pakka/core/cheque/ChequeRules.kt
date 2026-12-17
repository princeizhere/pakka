package app.pakka.core.cheque

import app.pakka.core.amount.WordsFusion
import app.pakka.core.amount.IndianAmountWords
import app.pakka.core.amount.Fuzzy
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The bank's rejection rules, applied before the bank applies them.
 *
 * Sources:
 *  - RBI return memo / SBI return reasons: "Cheque irregularly drawn / amount in words and figures differ".
 *  - RBI FAQ on cheque clearing: CTS cheques accept no alterations except the date; use a fresh leaf.
 *  - RBI: cheques are valid for three months from the date of the instrument.
 *
 * Every rule is deterministic. When the handwriting reading itself is shaky, the engine says
 * "please check" (WARNING) rather than claiming a mismatch it cannot prove.
 */
object ChequeRules {

    /** Fraction of dark pixels above which the signature zone counts as signed. Tuned on samples. */
    const val SIGNATURE_INK_THRESHOLD = 0.006f

    private val DATE_FMT = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

    fun evaluate(reading: ChequeReading, today: LocalDate, expected: Expected? = null): Verdict {
        val out = mutableListOf<Finding>()

        val (figures, wordsValue) = amountFindings(reading, expected, out)

        // ---- Date -----------------------------------------------------------------------
        var date: LocalDate? = null
        when (val d = ChequeDateParser.parse(reading.dateText)) {
            ChequeDateParser.Result.Empty ->
                out += Finding("DATE_MISSING", Field.DATE, Severity.ERROR,
                    "The date is empty. A cheque without a date can't be paid.",
                    "तारीख नहीं लिखी है। बिना तारीख का चेक पास नहीं होता।")
            is ChequeDateParser.Result.Unreadable ->
                out += Finding("DATE_UNREADABLE", Field.DATE, Severity.WARNING,
                    "Couldn't read the date. Write it as DD MM YYYY inside the boxes.",
                    "तारीख पढ़ी नहीं जा सकी। बॉक्स में DD MM YYYY के रूप में लिखें।")
            is ChequeDateParser.Result.Ok -> {
                date = d.date
                when {
                    d.date.plusMonths(3).isBefore(today) ->
                        out += Finding("DATE_STALE", Field.DATE, Severity.ERROR,
                            "Dated ${d.date.format(DATE_FMT)}: more than 3 months old. Banks won't pay a stale cheque.",
                            "चेक ${d.date.format(DATE_FMT)} का है, यानी 3 महीने से पुराना। बैंक पुराना चेक नहीं लेता।")
                    d.date.isAfter(today) ->
                        out += Finding("DATE_POST_DATED", Field.DATE, Severity.WARNING,
                            "Post-dated: it can only be deposited on or after ${d.date.format(DATE_FMT)}.",
                            "यह आगे की तारीख का चेक है: ${d.date.format(DATE_FMT)} से पहले जमा नहीं होगा।")
                    else ->
                        out += Finding("DATE_OK", Field.DATE, Severity.PASS,
                            "Date ${d.date.format(DATE_FMT)} is valid.",
                            "तारीख ${d.date.format(DATE_FMT)} सही है।")
                }
            }
        }

        // ---- Payee ----------------------------------------------------------------------
        val payee = reading.payeeText?.trim().orEmpty()
        if (payee.count { it.isLetter() } < 2) {
            out += Finding("PAYEE_EMPTY", Field.PAYEE, Severity.ERROR,
                "The payee name is empty. Anyone could write their own name there.",
                "किसके नाम चेक है, वह खाली है। कोई भी अपना नाम लिख सकता है।")
        } else {
            val want = expected?.payee
            if (want != null && Fuzzy.similarity(want, payee) < 0.6) {
                out += Finding("EXPECTED_PAYEE_MISMATCH", Field.PAYEE, Severity.WARNING,
                    "Payee reads \"$payee\", but you said \"$want\".",
                    "नाम \"$payee\" पढ़ा गया, जबकि आपने \"$want\" बताया था।")
            } else {
                out += Finding("PAYEE_OK", Field.PAYEE, Severity.PASS,
                    "Payee: $payee.",
                    "नाम: $payee।")
            }
        }

        signatureFindings(reading, out)

        return Verdict(out.sortedBy { it.severity.ordinal }, figures, wordsValue, date)
    }

    /** Words vs figures, and against what the user said. Shared by cheques and slips. */
    internal fun amountFindings(reading: ChequeReading, expected: Expected?, out: MutableList<Finding>, kind: DocKind = DocKind.CHEQUE): Pair<Long?, Long?> {
        val figures = parseFigures(reading.figuresText)
        val words = WordsFusion.fuse(reading.wordsText, reading.wordsSecondText)
        val wordsValue = words.value
        // Letters read as digits (O→0, S→5, l→1) are guesses, so they can't support a confident error.
        val figuresConfident = !needsDigitGuess(reading.figuresText)

        when {
            figures == null && wordsValue == null && reading.figuresText.isNullOrBlank() && reading.wordsText.isNullOrBlank() ->
                out += Finding("AMOUNT_MISSING", Field.FIGURES, Severity.ERROR,
                    "The amount is not filled in.",
                    "रकम नहीं भरी गई है।")
            figures == null ->
                out += Finding("FIGURES_UNREADABLE", Field.FIGURES, Severity.WARNING,
                    "Couldn't read the amount in figures. Write the digits clearly inside the ₹ box.",
                    "अंकों में लिखी रकम पढ़ी नहीं जा सकी। ₹ वाले बॉक्स में अंक साफ़ लिखें।")
            wordsValue == null ->
                out += Finding("WORDS_UNREADABLE", Field.WORDS, Severity.WARNING,
                    "Couldn't read the amount in words. Please check it says ${IndianAmountWords.spell(figures)}.",
                    "शब्दों में लिखी रकम पढ़ी नहीं जा सकी। जाँच लें कि उसमें ${IndianAmountWords.spell(figures)} लिखा है।")
            words.agreement == WordsFusion.Agreement.DISAGREE ->
                out += Finding("WORDS_READERS_DISAGREE", Field.WORDS, Severity.WARNING,
                    "The two on-device readers disagree on the amount in words (₹${fmt(words.primaryValue!!)} vs ₹${fmt(words.secondValue!!)}); figures say ₹${fmt(figures)}. Please re-check the words line.",
                    "शब्दों में लिखी रकम दो तरह से पढ़ी गई (₹${fmt(words.primaryValue!!)} या ₹${fmt(words.secondValue!!)}); अंकों में ₹${fmt(figures)} है। शब्दों वाली लाइन दोबारा जाँचें।")
            figures != wordsValue && words.confident && figuresConfident ->
                out += Finding("WORDS_FIGURES_MISMATCH", Field.WORDS, Severity.ERROR,
                    if (kind.isSlip) "Words say ₹${fmt(wordsValue)} but figures say ₹${fmt(figures)}. The bank will refuse this slip: fill a fresh one."
                    else "Words say ₹${fmt(wordsValue)} but figures say ₹${fmt(figures)}. Banks return such cheques, and corrections aren't allowed: use a fresh leaf.",
                    if (kind.isSlip) "शब्दों में ₹${fmt(wordsValue)} और अंकों में ₹${fmt(figures)} लिखा है। बैंक यह पर्ची नहीं लेगा: नई पर्ची भरें।"
                    else "शब्दों में ₹${fmt(wordsValue)} और अंकों में ₹${fmt(figures)} लिखा है। बैंक ऐसा चेक लौटा देता है, और काट-छाँट मान्य नहीं है। नया चेक लें।")
            figures != wordsValue ->
                out += Finding("WORDS_FIGURES_MAYBE_MISMATCH", Field.WORDS, Severity.WARNING,
                    "Words look like ₹${fmt(wordsValue)} but figures say ₹${fmt(figures)}. Please re-check both.",
                    "शब्दों में शायद ₹${fmt(wordsValue)} और अंकों में ₹${fmt(figures)} लिखा है। दोनों दोबारा जाँचें।")
            else ->
                out += Finding("AMOUNT_MATCH", Field.WORDS, Severity.PASS,
                    "Amount in words and figures match: ₹${fmt(figures)}.",
                    "शब्दों और अंकों में रकम एक जैसी है: ₹${fmt(figures)}।")
        }

        if (figures != null && reading.figuresText != null && !hasTerminator(reading.figuresText)) {
            out += Finding("FIGURES_NO_TERMINATOR", Field.FIGURES, Severity.TIP,
                "Tip: end the figures with \"/-\" so no one can add digits.",
                "सुझाव: अंकों के बाद \"/-\" लगाएँ ताकि कोई अंक न जोड़ सके।")
        }

        expected?.amount?.let { want ->
            val got = figures ?: wordsValue
            if (got != null && got != want) {
                val sure = if (figures != null) figuresConfident else words.confident
                out += Finding("EXPECTED_AMOUNT_MISMATCH", Field.FIGURES, if (sure) Severity.ERROR else Severity.WARNING,
                    "You said ₹${fmt(want)}, but the ${kind.en.lowercase()} says ₹${fmt(got)}.",
                    "आपने ₹${fmt(want)} बताया था, लेकिन ${kind.hi} पर ₹${fmt(got)} लिखा है।")
            }
        }

        return figures to wordsValue
    }

    /** Presence only; Pakka never claims to verify a signature. */
    internal fun signatureFindings(reading: ChequeReading, out: MutableList<Finding>) {
        reading.signatureInk?.let { ink ->
            out += if (ink < SIGNATURE_INK_THRESHOLD) {
                Finding("SIGNATURE_MISSING", Field.SIGNATURE, Severity.ERROR,
                    "No signature found. Sign above \"Please sign above\".",
                    "हस्ताक्षर नहीं मिले। \"Please sign above\" के ऊपर हस्ताक्षर करें।")
            } else {
                Finding("SIGNATURE_PRESENT", Field.SIGNATURE, Severity.PASS,
                    "Signature present (Pakka checks presence, not authenticity).",
                    "हस्ताक्षर मौजूद हैं (Pakka सिर्फ़ मौजूदगी जाँचता है, असली होना नहीं)।")
            }
        }

    }

    /** "47,850/-", "Rs. 47850.00", "₹ 47 850" -> 47850. Paise are ignored for comparison. */
    fun parseFigures(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw
            .replace(CURRENCY, " ")
            .replace('O', '0').replace('o', '0')
            .replace('S', '5').replace('s', '5')
            .replace('l', '1').replace('I', '1').replace('|', '1')
            .replace(Regex("/-.*$"), "")
            .replace(Regex("[.,]\\d{2}\\s*$"), "")      // drop paise ".00"
        val digits = cleaned.filter { it.isDigit() }
        return digits.takeIf { it.isNotEmpty() && it.length <= 12 }?.toLongOrNull()
    }

    private val CURRENCY = Regex("(?i)rs\\.?|inr|₹|rupees")

    /** True when [parseFigures] had to read a letter as a digit. */
    private fun needsDigitGuess(raw: String?) = raw != null && raw.replace(CURRENCY, " ").any { it in "OoSslI|" }

    private fun hasTerminator(raw: String) = raw.contains("/-") || raw.trimEnd().endsWith("/")

    private fun fmt(v: Long) = IndianAmountWords.groupIndian(v)
}
