package app.pakka.core

import app.pakka.core.cheque.ChequeReading
import app.pakka.core.cheque.ChequeRules
import app.pakka.core.cheque.Field
import app.pakka.eval.EvalScoring
import app.pakka.eval.Truth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class EvalScoringTest {
    private val today = LocalDate.of(2026, 12, 15)

    @Test fun parsesTruthCsv() {
        val t = Truth.parseCsv("""
            file,date,payee,words_amount,figures_amount,signed
            # planted error
            c01.jpg,15-12-2026,Ramesh Traders,47850,47580,yes
            c02.jpg,,,1200,1200,no
        """.trimIndent())
        assertEquals(2, t.size)
        assertEquals(LocalDate.of(2026, 12, 15), t[0].date)
        assertTrue(t[0].plantedMismatch)
        assertFalse(t[1].signed)
        assertEquals(null, t[1].payee)
    }

    @Test fun scoresAReadingFieldByField() {
        val truth = Truth("c.jpg", LocalDate.of(2026, 12, 15), "Ramesh Traders", 47850, 47580, true)
        val reading = ChequeReading("15122026", "Ramesh Tradens", "Forty seven thousand eight hundred fifty only", "47,580/-", 0.02f)
        val s = EvalScoring.score(truth, reading, ChequeRules.evaluate(reading, today), 900)
        assertTrue(s.allFieldsCorrect)
        assertTrue(s.mismatchCaught)
        val report = EvalScoring.report(listOf(s), "test")
        assertTrue(report.contains("| All 5 fields correct | 1 / 1 |"))
        assertTrue(report.contains("| Planted words≠figures caught | 1 / 1 |"))
    }

    @Test fun wrongFieldIsCounted() {
        val truth = Truth("c.jpg", LocalDate.of(2026, 12, 15), "Ramesh Traders", 47850, 47850, false)
        val reading = ChequeReading("15122026", "Ramesh Traders", "Forty seven thousand eight hundred fifty", "47,850/-", 0.03f)
        val s = EvalScoring.score(truth, reading, ChequeRules.evaluate(reading, today), 900)
        assertEquals(false, s.fields[Field.SIGNATURE])
        assertFalse(s.allFieldsCorrect)
    }
}
