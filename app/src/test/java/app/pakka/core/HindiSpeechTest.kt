package app.pakka.core

import app.pakka.core.amount.HindiNumberParser
import app.pakka.core.cheque.ChequeReading
import app.pakka.core.cheque.ChequeRules
import app.pakka.core.cheque.DocKind
import app.pakka.core.cheque.Expected
import app.pakka.core.slip.Profile
import app.pakka.core.slip.SlipRules
import app.pakka.core.voice.HindiSpeech
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class HindiSpeechTest {

    @Test fun amountsAreSpokenInWords() {
        assertEquals("सैंतालीस हज़ार आठ सौ पचास रुपये, ठीक है?", HindiSpeech.speakable("₹47,850, ठीक है?"))
        assertEquals("एक लाख तेईस हज़ार चार सौ छप्पन", HindiSpeech.words(123_456))
        assertEquals("बारह करोड़ तीन लाख पांच", HindiSpeech.words(120_300_005))
        assertEquals("शून्य", HindiSpeech.words(0))
    }

    /** What Pakka says must be what Pakka would understand if it heard it. */
    @Test fun wordsRoundTripThroughTheParser() {
        val samples = (1L..9_999) + (10_000L..10_000_000 step 7_919) + listOf(99_999_999L, 98_765_432_10L)
        for (n in samples) assertEquals(HindiSpeech.words(n), n, HindiNumberParser.parse(HindiSpeech.words(n)).value)
    }

    @Test fun datesAreSpokenInWords() {
        assertEquals("तारीख पंद्रह दिसंबर दो हज़ार छब्बीस सही है।", HindiSpeech.speakable("तारीख 15 Dec 2026 सही है।"))
        assertEquals("तारीख 15 दिसंबर 2026 सही है।", HindiSpeech.hindiDates("तारीख 15 Dec 2026 सही है।"))
        assertEquals("ठीक 15 दिसंबर 2026 से पहले", HindiSpeech.hindiDates("ठीक 15 दिसंबर 2026 से पहले"))
        assertEquals("लिखें: शून्य पांच, बारह, दो हज़ार छब्बीस", HindiSpeech.speakable("लिखें: 05 12 2026"))
    }

    @Test fun accountsAreSpokenDigitByDigit() {
        assertEquals("खाता संख्या, आख़िरी चार अंक सात आठ नौ शून्य, पढ़ी गई।", HindiSpeech.speakable("खाता संख्या •••••••7890 पढ़ी गई।"))
        assertEquals("तीन शून्य एक दो चार पांच छह सात आठ नौ शून्य", HindiSpeech.speakable("30124567890"))
    }

    @Test fun symbolsAndCapitalsAreReadable() {
        assertEquals("रुपये वाले बॉक्स में लिखें पांच सौ, और आख़िर में स्लैश डैश।", HindiSpeech.speakable("₹ वाले बॉक्स में लिखें 500, और आख़िर में स्लैश डैश।"))
        assertEquals("नाम: Ramesh Kumar।", HindiSpeech.speakable("नाम: RAMESH KUMAR।"))
    }

    @Test fun piecesKeepEveryWordAndStayShort() {
        val line = HindiSpeech.speakable("1 गड़बड़ी मिली। शब्दों में ₹47,850 और अंकों में ₹47,580 लिखा है। बैंक ऐसा चेक लौटा देता है, और काट-छाँट मान्य नहीं है। नया चेक लें।")
        val pieces = HindiSpeech.pieces(line)
        assertEquals(line, pieces.joinToString(" "))
        assertEquals("एक गड़बड़ी मिली।", pieces.first())
        assertTrue(pieces.toString(), pieces.all { it.length <= 70 })
        assertTrue(HindiSpeech.pieces(HindiSpeech.speakable("खाता संख्या आपके सेव किए खाते से अलग लग रही है (अंक 7 और 8)।")).last().contains("सात और आठ"))
    }

    /** Every Hindi line the rules can produce here must be free of digits and symbols once prepared. */
    @Test fun nothingUnreadableReachesTheVoice() {
        val today = LocalDate.of(2026, 12, 18)
        val amounts = listOf("47,850/-" to "Forty Seven Thousand Eight Hundred Fifty Only", "47,580" to "Forty Seven Thousand Eight Hundred Fifty Only", "75,000" to null, null to "Five Hundred Only", null to null)
        val dates = listOf("18122026", "01012026", "20122026", "18129", null)
        val accounts = listOf("30124567890", "30124576890", "99999999999", null)
        var lines = 0
        for ((figures, words) in amounts) for (date in dates) for (account in accounts) {
            val reading = ChequeReading(dateText = date, payeeText = "RAMESH KUMAR", wordsText = words, figuresText = figures,
                signatureInk = 0f, accountText = account, nameText = "RAMESH KUMAR")
            val expected = Expected(47_850, "Sita Devi", today)
            val verdicts = listOf(ChequeRules.evaluate(reading, today, expected)) +
                listOf(DocKind.DEPOSIT_SLIP, DocKind.WITHDRAWAL_SLIP).flatMap { k ->
                    listOf(null, Profile("Ramesh Kumar", "30124567890")).map { SlipRules.evaluate(reading, k, today, it, expected) }
                }
            for (f in verdicts.flatMap { it.findings }) {
                val spoken = HindiSpeech.speakable(f.hi)
                assertTrue("${f.hi} -> $spoken", spoken.none { it.isDigit() || it in "₹•\"()/" })
                lines++
            }
        }
        assertTrue(lines > 500)
    }
}
