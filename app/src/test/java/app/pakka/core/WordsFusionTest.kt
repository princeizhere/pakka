package app.pakka.core

import app.pakka.core.amount.WordsFusion
import app.pakka.core.amount.WordsFusion.Agreement
import app.pakka.core.cheque.ChequeReading
import app.pakka.core.cheque.ChequeRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class WordsFusionTest {
    private val today = LocalDate.of(2026, 12, 15)

    @Test fun noSecondReaderKeepsOcrBehaviour() {
        val f = WordsFusion.fuse("Forty seven thousand eight hundred fifty", null)
        assertEquals(47850L, f.value); assertTrue(f.confident); assertEquals(Agreement.SINGLE_READER, f.agreement)
    }

    @Test fun agreementMakesNoisyOcrConfident() {
        val f = WordsFusion.fuse("Fortv seven thousnd eight hundred fifty", "Forty seven thousand eight hundred fifty only")
        assertEquals(47850L, f.value); assertTrue(f.confident); assertEquals(Agreement.AGREE, f.agreement)
    }

    @Test fun modelFillsInWhenOcrFails() {
        val f = WordsFusion.fuse("~~ ||", "Twelve thousand only")
        assertEquals(12000L, f.value); assertEquals(Agreement.ONLY_SECOND, f.agreement)
    }

    @Test fun disagreementIsNeverConfident() {
        val f = WordsFusion.fuse("Forty seven thousand eight hundred fifty", "Forty seven thousand five hundred eighty")
        assertEquals(Agreement.DISAGREE, f.agreement); assertFalse(f.confident)
    }

    @Test fun rulesDowngradeMismatchWhenReadersDisagree() {
        val r = ChequeReading("15122026", "Ramesh", "Forty seven thousand eight hundred fifty", "47,580/-", 0.02f,
            wordsSecondText = "Forty seven thousand five hundred eighty")
        val v = ChequeRules.evaluate(r, today)
        assertTrue(v.findings.none { it.code == "WORDS_FIGURES_MISMATCH" || it.code == "AMOUNT_MATCH" })
        assertTrue(v.findings.any { it.code == "WORDS_READERS_DISAGREE" })
        assertFalse(v.isReady)
    }

    @Test fun rulesFlagMismatchWhenReadersAgree() {
        val r = ChequeReading("15122026", "Ramesh", "Forty seven thousand eight hundred fifty", "47,580/-", 0.02f,
            wordsSecondText = "Forty seven thousand eight hundred fifty only")
        val v = ChequeRules.evaluate(r, today)
        assertTrue(v.findings.any { it.code == "WORDS_FIGURES_MISMATCH" })
    }
}
