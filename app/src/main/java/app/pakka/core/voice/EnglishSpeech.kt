package app.pakka.core.voice

import app.pakka.core.amount.IndianAmountWords

/**
 * The English counterpart of [HindiSpeech.speakable]: every number becomes words in plain tested code,
 * so the voice never has to guess how to read "₹47,850" or a date.
 */
object EnglishSpeech {

    private val ONES = listOf("zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine")
    private val MASKED = Regex("""\(?•+(\d+)\)?""")
    private val BOXED_DATE = Regex("""\b(\d{2}) (\d{2}) (\d{4})\b""")
    private val RUPEES = Regex("""₹\s?(\d+(?:,\d+)*)(/-)?""")
    private val NUMBER = Regex("""\d+(?:,\d+)*""")

    fun speakable(line: String): String = line
        .replace(MASKED) { ", ending ${digits(it.groupValues[1])}, " }
        .replace(BOXED_DATE) { m -> m.groupValues.drop(1).joinToString(", ") { digits(it) } }
        .replace(RUPEES) { "${words(it.groupValues[1].replace(",", "").toLong())} rupees" }
        .replace("₹", "rupees ")
        .replace("/-", " slash dash")
        .replace("DD MM YYYY", "day, month and year")
        .replace(Regex("""\bPAN\b"""), "pan")
        .replace(NUMBER) { number(it.value.replace(",", "")) }
        .replace(Regex("""["“”•]"""), "")
        .replace(Regex("""[();]"""), ", ")
        .replace(Regex("""\s+"""), " ")
        .replace(Regex("""\s+([,?!.:])"""), "$1")
        .replace(Regex(""",(?:\s*,)+"""), ",")
        .replace(Regex("""[,:]+([?!.])"""), "$1")
        .trim(' ', ',')

    /** "one two zero" for "120". */
    fun digits(s: String): String = s.filter { it in '0'..'9' }.map { ONES[it - '0'] }.joinToString(" ")

    private fun words(n: Long) = if (n == 0L) "zero" else IndianAmountWords.spell(n).lowercase()

    private fun number(s: String) = if (s.length > 8 || (s.length > 1 && s[0] == '0')) digits(s) else words(s.toLong())
}
