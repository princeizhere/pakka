package app.pakka.core

import app.pakka.core.cheque.ChequeDateParser
import app.pakka.core.cheque.ChequeReading
import app.pakka.core.cheque.ChequeRules
import app.pakka.core.cheque.Expected
import app.pakka.core.cheque.Severity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ChequeRulesTest {
    private val today = LocalDate.of(2026, 12, 15)

    private fun good() = ChequeReading(
        dateText = "15122026",
        payeeText = "Ramesh Traders",
        wordsText = "Forty Seven Thousand Eight Hundred Fifty Only",
        figuresText = "47,850/-",
        signatureInk = 0.03f,
    )

    private fun codes(r: ChequeReading, e: Expected? = null) =
        ChequeRules.evaluate(r, today, e).findings.filter { it.severity != Severity.PASS }.map { it.code }

    @Test fun cleanChequeIsReady() {
        val v = ChequeRules.evaluate(good(), today)
        assertTrue(v.findings.joinToString { it.code }, v.isReady)
        assertEquals(47_850L, v.figuresValue)
    }

    @Test fun wordsFiguresMismatchIsAnError() {
        val c = codes(good().copy(figuresText = "47,580/-"))
        assertEquals(listOf("WORDS_FIGURES_MISMATCH"), c)
    }

    @Test fun noisyWordsDowngradeToWarning() {
        // "Thousend" needed a correction, so a mismatch is only a warning.
        val c = codes(good().copy(wordsText = "Forty Seven Thousend Eight Hundred Fifty", figuresText = "47,580/-"))
        assertEquals(listOf("WORDS_FIGURES_MAYBE_MISMATCH"), c)
    }

    /** "S" read as 5 is a guess: it may raise a re-check, never a confident "banks will return this". */
    @Test fun guessedDigitsDowngradeToWarning() {
        val c = codes(good().copy(figuresText = "47,S80/-"))
        assertTrue("WORDS_FIGURES_MAYBE_MISMATCH" in c)
        assertFalse("WORDS_FIGURES_MISMATCH" in c)
    }

    @Test fun guessedDigitsDoNotContradictTheUserConfidently() {
        val v = ChequeRules.evaluate(good().copy(figuresText = "47,S80/-"), today, Expected(47_850, null, today))
        assertEquals(Severity.WARNING, v.findings.first { it.code == "EXPECTED_AMOUNT_MISMATCH" }.severity)
    }

    @Test fun staleAndPostDated() {
        assertTrue("DATE_STALE" in codes(good().copy(dateText = "10082026")))
        assertFalse("DATE_STALE" in codes(good().copy(dateText = "16092026")))   // within 3 months
        assertTrue("DATE_POST_DATED" in codes(good().copy(dateText = "05012027")))
    }

    @Test fun missingFields() {
        val c = codes(good().copy(payeeText = "", dateText = null, signatureInk = 0.0f))
        assertTrue("PAYEE_EMPTY" in c)
        assertTrue("DATE_MISSING" in c)
        assertTrue("SIGNATURE_MISSING" in c)
    }

    @Test fun terminatorTip() {
        val v = ChequeRules.evaluate(good().copy(figuresText = "47850"), today)
        assertTrue(v.findings.any { it.code == "FIGURES_NO_TERMINATOR" && it.severity == Severity.TIP })
        assertTrue(v.isReady)   // a tip never blocks
    }

    @Test fun guideModeIntentCheck() {
        val c = codes(good(), Expected(amount = 48_750, payee = "Ramesh Traders", date = today))
        assertEquals(listOf("EXPECTED_AMOUNT_MISMATCH"), c)
        val p = codes(good(), Expected(amount = 47_850, payee = "Suresh Kumar", date = today))
        assertEquals(listOf("EXPECTED_PAYEE_MISMATCH"), p)
    }

    @Test fun figuresParsing() {
        assertEquals(47_850L, ChequeRules.parseFigures("Rs. 47,850.00"))
        assertEquals(47_850L, ChequeRules.parseFigures("₹ 47850/-"))
        assertEquals(1_000L, ChequeRules.parseFigures("1,OOO/-"))
        assertEquals(null, ChequeRules.parseFigures("   "))
    }

    @Test fun dateReadsLookalikeLettersAsDigits() {
        assertEquals(ChequeDateParser.Result.Ok(today), ChequeDateParser.parse("1S122026"))
        assertEquals(ChequeDateParser.Result.Ok(today), ChequeDateParser.parse("1|5|1|2|2|0|2|6"))
    }

    @Test fun dateFormats() {
        assertEquals(ChequeDateParser.Result.Ok(LocalDate.of(2026, 12, 15)), ChequeDateParser.parse("1 5 1 2 2 0 2 6"))
        assertEquals(ChequeDateParser.Result.Ok(LocalDate.of(2026, 12, 15)), ChequeDateParser.parse("15/12/26"))
        assertEquals(ChequeDateParser.Result.Ok(LocalDate.of(2026, 1, 5)), ChequeDateParser.parse("5-1-2026"))
        assertTrue(ChequeDateParser.parse("31022026") is ChequeDateParser.Result.Unreadable)
        assertEquals(ChequeDateParser.Result.Empty, ChequeDateParser.parse(""))
    }
}
