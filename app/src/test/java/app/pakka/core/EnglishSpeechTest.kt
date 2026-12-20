package app.pakka.core

import app.pakka.core.voice.EnglishSpeech
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class EnglishSpeechTest {

    @Test fun amountsBecomeWords() = assertEquals(
        "Rupees forty seven thousand eight hundred fifty. Is that right?",
        EnglishSpeech.speakable("Rupees 47,850. Is that right?"),
    )

    @Test fun rupeeSignAndSlashDashAreSpoken() = assertEquals(
        "In the rupee box, write: forty seven thousand eight hundred fifty slash dash",
        EnglishSpeech.speakable("In the rupee box, write: 47,850/-"),
    )

    @Test fun datesAndAccountsAreReadDigitByDigit() {
        assertEquals("Top right, write today's date: zero five, one two, two zero two six",
            EnglishSpeech.speakable("Top right, write today's date: 05 12 2026"))
        val s = EnglishSpeech.speakable("Account 301245678901 matches.")
        assertEquals("Account three zero one two four five six seven eight nine zero one matches.", s)
    }

    @Test fun noDigitsOrSymbolsAreLeft() {
        val s = EnglishSpeech.speakable("Words say ₹47,850 but figures say ₹47,580 (•8901).")
        assertFalse(s, s.any { it.isDigit() || it == '₹' || it == '•' })
    }
}
