package app.pakka.core

import app.pakka.core.cheque.DocKind
import app.pakka.core.cheque.Field
import app.pakka.core.cheque.Finding
import app.pakka.core.cheque.Severity
import app.pakka.core.cheque.Verdict
import app.pakka.core.share.ShareSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareSummaryTest {

    private fun verdict(vararg f: Finding) = Verdict(f.toList(), null, null, null)

    @Test fun masksAccountNumbersButKeepsAmountsAndDates() {
        val s = ShareSummary.mask("खाता 3012 4567 8901, ₹47,850/-, date 05 12 2026, call 98765-43210")
        assertTrue(s, s.contains("XXXX 8901"))
        assertTrue(s, s.contains("XXXX 3210"))
        assertFalse(s, s.contains("3012"))
        assertTrue(s, s.contains("₹47,850/-"))
        assertTrue(s, s.contains("05 12 2026"))
    }

    @Test fun listsProblemsInOneLanguageAndCountsWhatPassed() {
        val v = verdict(
            Finding("WORDS_FIGURES_MISMATCH", Field.WORDS, Severity.ERROR, "Words say ₹47,850 but figures say ₹47,580.", "शब्दों में ₹47,850 और अंकों में ₹47,580 लिखा है।"),
            Finding("DATE_OK", Field.DATE, Severity.PASS, "Date is fine.", "तारीख ठीक है।"),
            Finding("SIGNATURE_PRESENT", Field.SIGNATURE, Severity.PASS, "Signed.", "हस्ताक्षर है।"),
        )
        val hi = ShareSummary.text(DocKind.CHEQUE, v)
        assertTrue(hi, hi.startsWith("Pakka: चेक\n1 गड़बड़ी मिली\nअभी बैंक में न दें।"))
        assertTrue(hi, hi.contains("✗ रकम शब्दों में: शब्दों में ₹47,850"))
        assertTrue(hi, hi.contains("✓ 2 बातें ठीक हैं"))
        assertFalse("Hindi text carries no English", hi.contains("Words say"))
        assertFalse("passed checks are counted, not listed", hi.contains("तारीख ठीक है"))

        val en = ShareSummary.text(DocKind.CHEQUE, v, english = true)
        assertTrue(en, en.startsWith("Pakka: Cheque\n1 problem found\nDon't hand it over yet."))
        assertTrue(en, en.contains("✗ Rupees (in words): Words say ₹47,850 but figures say ₹47,580."))
        assertTrue(en, en.contains("✓ 2 checks passed"))
        assertFalse("English text carries no Hindi", en.any { it in '\u0900'..'\u097F' })
    }

    @Test fun readyPaperSaysSoAndNeverLeaksTheSavedAccount() {
        val v = verdict(Finding("ACCOUNT_MATCH", Field.ACCOUNT, Severity.PASS, "Account 301245678901 matches.", "खाता 301245678901 मेल खाता है।"))
        assertEquals("नकद जमा पर्ची पक्का है" to "बैंक में देने के लिए तैयार है।", ShareSummary.headline(v, DocKind.DEPOSIT_SLIP))
        assertEquals("Ready for the bank", ShareSummary.headline(v, DocKind.DEPOSIT_SLIP, english = true).first)
        assertFalse(ShareSummary.text(DocKind.DEPOSIT_SLIP, v).contains("301245678901"))
        assertFalse(ShareSummary.text(DocKind.DEPOSIT_SLIP, v, english = true).contains("301245678901"))
    }
}
