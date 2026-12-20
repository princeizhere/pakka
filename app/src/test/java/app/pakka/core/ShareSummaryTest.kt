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

    @Test fun listsProblemsInBothLanguagesAndCountsWhatPassed() {
        val v = verdict(
            Finding("WORDS_FIGURES_MISMATCH", Field.WORDS, Severity.ERROR, "Words say ₹47,850 but figures say ₹47,580.", "शब्दों में ₹47,850 और अंकों में ₹47,580 लिखा है।"),
            Finding("DATE_OK", Field.DATE, Severity.PASS, "Date is fine.", "तारीख ठीक है।"),
            Finding("SIGNATURE_PRESENT", Field.SIGNATURE, Severity.PASS, "Signed.", "हस्ताक्षर है।"),
        )
        val s = ShareSummary.text(DocKind.CHEQUE, v)
        assertTrue(s, s.startsWith("Pakka: चेक / Cheque\n1 गड़बड़ी मिली\n1 problem found."))
        assertTrue(s, s.contains("✗ रकम शब्दों में (Rupees (in words)): शब्दों में ₹47,850"))
        assertTrue(s, s.contains("Words say ₹47,850 but figures say ₹47,580."))
        assertTrue(s, s.contains("✓ 2 बातें ठीक हैं (2 checks passed)"))
        assertFalse("passed checks are counted, not listed", s.contains("Date is fine"))
    }

    @Test fun readyPaperSaysSoAndNeverLeaksTheSavedAccount() {
        val v = verdict(Finding("ACCOUNT_MATCH", Field.ACCOUNT, Severity.PASS, "Account 301245678901 matches.", "खाता 301245678901 मेल खाता है।"))
        val s = ShareSummary.text(DocKind.DEPOSIT_SLIP, v)
        val (hi, en) = ShareSummary.headline(v, DocKind.DEPOSIT_SLIP)
        assertEquals("नकद जमा पर्ची पक्का है", hi)
        assertEquals("Ready for the bank.", en)
        assertFalse(s, s.contains("301245678901"))
    }
}
