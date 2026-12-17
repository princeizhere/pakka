package app.pakka

import app.pakka.core.cheque.DocKind
import app.pakka.core.cheque.DocumentPresence
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentPresenceTest {

    private fun visible(text: String, kind: DocKind = DocKind.CHEQUE) = DocumentPresence.isVisible(text.split(' '), kind)

    @Test fun `a dark or empty frame is not a cheque`() {
        assertFalse(DocumentPresence.isVisible(emptyList(), DocKind.CHEQUE))
        assertFalse(visible("l . |"))
    }

    @Test fun `a blank leaf still counts, so its missing fields are reported`() =
        assertTrue(visible("Pay or Bearer Rupees ₹ A/c No. Please sign above"))

    @Test fun `misread labels still count`() = assertTrue(visible("Rupces Bearar 47,850"))

    @Test fun `other printed text is not a cheque`() {
        assertFalse(visible("Breaking news today the city council will meet again on Monday"))
        assertFalse(visible("Please pay here"))
    }

    @Test fun `a slip is recognised by slip labels`() =
        assertTrue(visible("CASH DEPOSIT SLIP Name A/c No.", DocKind.DEPOSIT_SLIP))
}
