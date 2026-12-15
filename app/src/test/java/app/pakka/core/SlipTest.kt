package app.pakka.core

import app.pakka.core.cheque.ChequeReading
import app.pakka.core.cheque.DocKind
import app.pakka.core.slip.AccountCheck
import app.pakka.core.slip.AccountCheck.Outcome
import app.pakka.core.slip.Profile
import app.pakka.core.slip.SlipRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SlipTest {
    private val today = LocalDate.of(2026, 12, 15)
    private val me = Profile("Ramesh Kumar", "30124567890")

    private fun slip(account: String?, amountWords: String = "Twelve thousand only", figures: String = "12,000/-", date: String? = "15122026", name: String? = "Ramesh Kumar") =
        ChequeReading(date, null, amountWords, figures, 0.02f, nameText = name, accountText = account)

    private fun codes(r: ChequeReading, kind: DocKind = DocKind.DEPOSIT_SLIP, p: Profile? = me) =
        SlipRules.evaluate(r, kind, today, p).findings.map { it.code }

    @Test fun accountDigitsCleanOcrNoise() {
        assertEquals("30124567890", AccountCheck.digits("3O12 4567 89O"))
        assertEquals("•••••••7890", AccountCheck.mask("30124567890"))
    }

    @Test fun accountOutcomes() {
        assertEquals(Outcome.MATCH, AccountCheck.compare("3012 4567 890", "30124567890").outcome)
        assertEquals(Outcome.NEAR_MISS, AccountCheck.compare("30124567899", "30124567890").outcome)
        assertEquals(Outcome.NEAR_MISS, AccountCheck.compare("30124657890", "30124567890").outcome)   // swapped pair
        assertEquals(Outcome.NEAR_MISS, AccountCheck.compare("3012456789", "30124567890").outcome)    // digit dropped
        assertEquals(Outcome.MISMATCH, AccountCheck.compare("99887766554", "30124567890").outcome)
        assertEquals(Outcome.UNREADABLE, AccountCheck.compare("12", "30124567890").outcome)
    }

    @Test fun cleanSlipPasses() {
        val v = SlipRules.evaluate(slip("30124567890"), DocKind.DEPOSIT_SLIP, today, me)
        assertTrue(v.findings.toString(), v.isReady)
        assertTrue("ACCOUNT_MATCH" in v.findings.map { it.code })
    }

    @Test fun wrongDigitIsFlagged() {
        assertTrue("ACCOUNT_NEAR_MISS" in codes(slip("30124567899")))
        assertTrue("ACCOUNT_MISMATCH" in codes(slip("99887766554")))
    }

    @Test fun withoutProfileTheAccountIsOnlyReported() {
        val c = codes(slip("30124567890"), p = null)
        assertTrue("ACCOUNT_UNCHECKED" in c)
    }

    @Test fun panTipOnlyForLargeCashDeposits() {
        val big = slip("30124567890", "Sixty thousand only", "60,000/-")
        assertTrue("PAN_REQUIRED" in codes(big))
        assertTrue("PAN_REQUIRED" !in codes(big, DocKind.WITHDRAWAL_SLIP))
        assertTrue("PAN_REQUIRED" !in codes(slip("30124567890")))
    }

    @Test fun slipSharesTheAmountRule() {
        assertTrue("WORDS_FIGURES_MISMATCH" in codes(slip("30124567890", "Twelve thousand only", "21,000/-")))
    }

    @Test fun slipDateShouldBeToday() {
        assertTrue("SLIP_DATE_NOT_TODAY" in codes(slip("30124567890", date = "10122026")))
        assertTrue("SLIP_DATE_MISSING" in codes(slip("30124567890", date = null)))
    }
}
