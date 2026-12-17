package app.pakka.core.slip

import app.pakka.core.amount.Fuzzy
import app.pakka.core.amount.IndianAmountWords
import app.pakka.core.cheque.ChequeDateParser
import app.pakka.core.cheque.ChequeReading
import app.pakka.core.cheque.ChequeRules
import app.pakka.core.cheque.DocKind
import app.pakka.core.cheque.Expected
import app.pakka.core.cheque.Field
import app.pakka.core.cheque.Finding
import app.pakka.core.cheque.Severity
import app.pakka.core.cheque.Verdict
import java.time.LocalDate

/** The user's own details, decrypted only after a biometric or screen-lock check. */
data class Profile(val name: String, val account: String)

/**
 * Rules for cash deposit and withdrawal slips. Amount and signature checks are the cheque's own;
 * the slip adds the account number (against the saved profile), the name and today's date.
 */
object SlipRules {

    /** Income-tax Rule 114B: PAN must be quoted for cash deposits above ₹50,000 in a day. */
    const val PAN_CASH_LIMIT = 50_000L

    fun evaluate(reading: ChequeReading, kind: DocKind, today: LocalDate, profile: Profile?, expected: Expected? = null): Verdict {
        require(kind.isSlip)
        val out = mutableListOf<Finding>()
        val (figures, wordsValue) = ChequeRules.amountFindings(reading, expected, out, kind)

        // ---- Account number -----------------------------------------------------------
        if (profile == null) {
            val d = AccountCheck.digits(reading.accountText)
            out += if (d.length < 6) Finding("ACCOUNT_MISSING", Field.ACCOUNT, Severity.ERROR,
                "The account number is empty or unreadable. Write one digit per box.",
                "खाता संख्या खाली है या पढ़ी नहीं जा सकी। हर बॉक्स में एक अंक लिखें।")
            else Finding("ACCOUNT_UNCHECKED", Field.ACCOUNT, Severity.TIP,
                "Account read as ${AccountCheck.mask(d)}. Save your details in Pakka to check every digit automatically.",
                "खाता संख्या ${AccountCheck.mask(d)} पढ़ी गई। अपना खाता Pakka में सेव करें ताकि हर अंक अपने-आप जाँचा जाए।")
        } else {
            val r = AccountCheck.compare(reading.accountText, profile.account)
            out += when (r.outcome) {
                AccountCheck.Outcome.MATCH -> Finding("ACCOUNT_MATCH", Field.ACCOUNT, Severity.PASS,
                    "Account number matches your saved account (${AccountCheck.mask(r.read)}).",
                    "खाता संख्या आपके सेव किए खाते से मिलती है (${AccountCheck.mask(r.read)})।")
                AccountCheck.Outcome.NEAR_MISS -> Finding("ACCOUNT_NEAR_MISS", Field.ACCOUNT, Severity.WARNING,
                    "The account number differs from your saved one${position(r)}. Check every digit: one wrong digit sends the money elsewhere.",
                    "खाता संख्या आपके सेव किए खाते से अलग लग रही है${positionHi(r)}। हर अंक जाँचें: एक गलत अंक से पैसा दूसरे खाते में जा सकता है।")
                AccountCheck.Outcome.MISMATCH -> Finding("ACCOUNT_MISMATCH", Field.ACCOUNT, Severity.ERROR,
                    "This isn't your saved account number (read ${AccountCheck.mask(r.read)}). If it's someone else's account, that's fine; otherwise fill a fresh slip.",
                    "यह आपका सेव किया खाता नहीं है (${AccountCheck.mask(r.read)} पढ़ा गया)। अगर किसी और का खाता है तो ठीक है, वरना नई पर्ची भरें।")
                AccountCheck.Outcome.UNREADABLE -> Finding("ACCOUNT_MISSING", Field.ACCOUNT, Severity.ERROR,
                    "The account number is empty or unreadable. Write one digit per box.",
                    "खाता संख्या खाली है या पढ़ी नहीं जा सकी। हर बॉक्स में एक अंक लिखें।")
            }
        }

        // ---- Name -----------------------------------------------------------------------
        val name = reading.nameText?.trim().orEmpty()
        when {
            name.count { it.isLetter() } < 2 -> out += Finding("NAME_EMPTY", Field.NAME, Severity.ERROR,
                "The account holder's name is empty.", "खाताधारक का नाम खाली है।")
            profile != null && Fuzzy.similarity(profile.name.lowercase(), name.lowercase()) < 0.6 ->
                out += Finding("NAME_DIFFERS", Field.NAME, Severity.WARNING,
                    "Name reads \"$name\", which differs from your saved name.",
                    "नाम \"$name\" पढ़ा गया, जो आपके सेव किए नाम से अलग है।")
            else -> out += Finding("NAME_OK", Field.NAME, Severity.PASS, "Name: $name.", "नाम: $name।")
        }

        // ---- Date: slips are for today ----------------------------------------------------
        var date: LocalDate? = null
        when (val d = ChequeDateParser.parse(reading.dateText)) {
            ChequeDateParser.Result.Empty -> out += Finding("SLIP_DATE_MISSING", Field.DATE, Severity.WARNING,
                "Write today's date on the slip.", "पर्ची पर आज की तारीख लिखें।")
            is ChequeDateParser.Result.Unreadable -> out += Finding("DATE_UNREADABLE", Field.DATE, Severity.WARNING,
                "Couldn't read the date. Write it as DD MM YYYY.", "तारीख पढ़ी नहीं जा सकी। DD MM YYYY के रूप में लिखें।")
            is ChequeDateParser.Result.Ok -> {
                date = d.date
                out += if (d.date == today) Finding("DATE_OK", Field.DATE, Severity.PASS, "Dated today.", "आज की तारीख है।")
                else Finding("SLIP_DATE_NOT_TODAY", Field.DATE, Severity.WARNING,
                    "The slip is dated ${d.date.format(ChequeRules.DATE_FMT)}, not today. Banks expect the date you hand it in.",
                    "पर्ची पर ${d.date.format(ChequeRules.DATE_FMT)} लिखा है, आज की तारीख नहीं। बैंक जमा करने वाले दिन की तारीख चाहता है।")
            }
        }

        // ---- Cash deposit above ₹50,000 needs PAN ------------------------------------------
        val amount = figures ?: wordsValue
        if (kind == DocKind.DEPOSIT_SLIP && amount != null && amount > PAN_CASH_LIMIT) {
            out += Finding("PAN_REQUIRED", Field.FIGURES, Severity.TIP,
                "Cash deposits above ₹${IndianAmountWords.groupIndian(PAN_CASH_LIMIT)} in a day need your PAN on the slip (Income-tax Rule 114B). Carry your PAN card.",
                "एक दिन में ₹${IndianAmountWords.groupIndian(PAN_CASH_LIMIT)} से ज़्यादा नकद जमा पर पर्ची पर PAN लिखना ज़रूरी है (आयकर नियम 114B)। PAN कार्ड साथ रखें।")
        }

        ChequeRules.signatureFindings(reading, out)
        return Verdict(out.sortedBy { it.severity.ordinal }, figures, wordsValue, date)
    }

    private fun position(r: AccountCheck.Result) =
        if (r.differingPositions.isEmpty()) "" else " (digit ${r.differingPositions.joinToString(" and ") { "${it + 1}" }})"

    private fun positionHi(r: AccountCheck.Result) =
        if (r.differingPositions.isEmpty()) "" else " (अंक ${r.differingPositions.joinToString(" और ") { "${it + 1}" }})"
}
