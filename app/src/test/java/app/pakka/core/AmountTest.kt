package app.pakka.core

import app.pakka.core.amount.EnglishAmountParser
import app.pakka.core.amount.HindiNumberParser
import app.pakka.core.amount.IndianAmountWords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IndianAmountWordsTest {
    @Test fun spellsIndianSystem() {
        assertEquals("Forty Seven Thousand Eight Hundred Fifty", IndianAmountWords.spell(47_850))
        assertEquals("One Lakh Twenty Thousand", IndianAmountWords.spell(120_000))
        assertEquals("Twelve Crore Three Lakh Five", IndianAmountWords.spell(120_300_005))
        assertEquals("One Hundred", IndianAmountWords.spell(100))
        assertEquals("Zero", IndianAmountWords.spell(0))
    }

    @Test fun chequeFormat() {
        assertEquals("Rupees Five Thousand Three Hundred Only", IndianAmountWords.forCheque(5_300))
        assertEquals("Rupees Ten and Fifty Paise Only", IndianAmountWords.forCheque(10, 50))
        assertEquals("47,850/-", IndianAmountWords.forFiguresBox(47_850))
        assertEquals("1,20,00,000", IndianAmountWords.groupIndian(12_000_000))
        assertEquals("999", IndianAmountWords.groupIndian(999))
    }

    @Test fun roundTripsThroughParser() {
        for (n in listOf(1L, 19, 20, 99, 101, 999, 1_000, 10_001, 47_850, 99_999, 100_000, 2_345_678, 98_765_432)) {
            val r = EnglishAmountParser.parse(IndianAmountWords.forCheque(n))
            assertEquals("round-trip $n", n, r.value)
            assertTrue(r.isClean)
        }
    }
}

class EnglishAmountParserTest {
    @Test fun toleratesHandwritingOcrNoise() {
        val r = EnglishAmountParser.parse("Rupees Fourty Seven Thousend Eight Hundred Fifty only")
        assertEquals(47_850L, r.value)
        assertFalse(r.isClean)   // we had to correct "Thousend"
    }

    @Test fun splitsRunTogetherWords() {
        assertEquals(47_850L, EnglishAmountParser.parse("fortyseven thousand eighthundred fifty").value)
    }

    @Test fun lakhVariants() {
        assertEquals(150_000L, EnglishAmountParser.parse("One Lac Fifty Thousand Only").value)
        assertEquals(250_000L, EnglishAmountParser.parse("Two Lakhs Fifty Thousand").value)
    }

    @Test fun paise() {
        val r = EnglishAmountParser.parse("One Thousand Two Hundred and Fifty Paise Only")
        assertEquals(1_200L, r.value)
        assertEquals(50, r.paise)
    }

    @Test fun garbageIsNotANumber() {
        assertEquals(null, EnglishAmountParser.parse("Ramesh Traders").value)
        assertEquals(null, EnglishAmountParser.parse("").value)
    }
}

class HindiNumberParserTest {
    private fun p(s: String) = HindiNumberParser.parse(s).value

    @Test fun devanagari() {
        assertEquals(47_850L, p("सैंतालीस हज़ार आठ सौ पचास"))
        assertEquals(5_300L, p("पाँच हजार तीन सौ रुपये जमा करने हैं"))
        assertEquals(1_200_000L, p("बारह लाख"))
        assertEquals(20_000_000L, p("दो करोड़"))
    }

    @Test fun hinglishAndDigits() {
        assertEquals(47_850L, p("saintalis hazaar aath sau pachaas"))
        assertEquals(47_850L, p("47 हज़ार 850"))
        assertEquals(47_850L, p("₹47,850"))
        assertEquals(150_000L, p("1.5 lakh"))
        assertEquals(5_300L, p("paanch hazar teen so"))
    }

    @Test fun fractionalIdioms() {
        assertEquals(3_500L, p("साढ़े तीन हज़ार"))
        assertEquals(150_000L, p("डेढ़ लाख"))
        assertEquals(250L, p("ढाई सौ"))
        assertEquals(2_250L, p("सवा दो हज़ार"))
        assertEquals(475L, p("पौने पांच सौ"))
        assertEquals(1_500L, p("dedh hazaar"))
    }

    @Test fun codeSwitching() {
        assertEquals(25_000L, p("twenty five thousand"))
        assertEquals(25_000L, p("पच्चीस thousand"))
    }

    @Test fun noNumber() {
        assertEquals(null, p("नमस्ते"))
    }
}
