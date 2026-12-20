package app.pakka.core.voice

import app.pakka.core.amount.HindiNumberParser

/**
 * Turns an on-screen Hindi line into one that can be read aloud.
 *
 * The bundled voice garbles digits, "₹" and dates, and a misheard amount is worse than silence. So every
 * number becomes Hindi words here, in plain tested code, and nothing is left for the voice to guess.
 */
object HindiSpeech {

    private val MONTHS = mapOf(
        "Jan" to "जनवरी", "Feb" to "फ़रवरी", "Mar" to "मार्च", "Apr" to "अप्रैल", "May" to "मई", "Jun" to "जून",
        "Jul" to "जुलाई", "Aug" to "अगस्त", "Sep" to "सितंबर", "Oct" to "अक्टूबर", "Nov" to "नवंबर", "Dec" to "दिसंबर",
    )
    private val DIGITS = listOf("शून्य", "एक", "दो", "तीन", "चार", "पांच", "छह", "सात", "आठ", "नौ")

    private val MASKED = Regex("""\(?•+(\d+)\)?""")
    private val WRITTEN_DATE = Regex("""(\d{1,2}) (${MONTHS.keys.joinToString("|")})[a-z]* (\d{4})""")
    private val BOXED_DATE = Regex("""\b(\d{2}) (\d{2}) (\d{4})\b""")
    private val RUPEES = Regex("""₹\s?(\d+(?:,\d+)*)""")
    private val NUMBER = Regex("""\d+(?:,\d+)*""")
    private val CAPITALS = Regex("""\b[A-Z]{3,}\b""")
    private val SENTENCE_END = Regex("""(?<=[।?!.])\s+""")
    private val CLAUSE = Regex("""(?<=[,:])\s+|\s+(?=और\s)""")

    /** "सैंतालीस हज़ार आठ सौ पचास" for 47850. */
    fun words(n: Long): String {
        require(n >= 0) { "number must be non-negative" }
        if (n == 0L) return DIGITS[0]
        return buildList {
            if (n >= CRORE) add("${words(n / CRORE)} करोड़")
            (n / LAKH % 100).takeIf { it > 0 }?.let { add("${below100(it)} लाख") }
            (n / 1_000 % 100).takeIf { it > 0 }?.let { add("${below100(it)} हज़ार") }
            (n / 100 % 10).takeIf { it > 0 }?.let { add("${below100(it)} सौ") }
            (n % 100).takeIf { it > 0 }?.let { add(below100(it)) }
        }.joinToString(" ")
    }

    /** For the screen: "15 Dec 2026" becomes "15 दिसंबर 2026", so a Hindi line carries no English month. */
    fun hindiDates(line: String): String =
        line.replace(WRITTEN_DATE) { m -> "${m.groupValues[1]} ${MONTHS.getValue(m.groupValues[2])} ${m.groupValues[3]}" }

    /** "एक दो शून्य" for "120". */
    fun digits(s: String): String = s.filter { it in '0'..'9' }.map { DIGITS[it - '0'] }.joinToString(" ")

    /** The line as it should be spoken: no digits, no symbols, no all-caps words to spell out. */
    fun speakable(line: String): String = line
        .replace(MASKED) { ", आख़िरी चार अंक ${digits(it.groupValues[1])}, " }
        .replace(WRITTEN_DATE) { m ->
            val (day, month, year) = m.destructured
            "${words(day.toLong())} ${MONTHS.getValue(month)} ${words(year.toLong())}"
        }
        .replace(BOXED_DATE) { m -> m.groupValues.drop(1).joinToString(", ") { number(it) } }
        .replace(RUPEES) { "${words(it.groupValues[1].replace(",", "").toLong())} रुपये" }
        .replace("₹", "रुपये")
        .replace("/-", "स्लैश डैश")
        .replace("DD MM YYYY", "दिन, महीना और साल")
        .replace("114B", "114 बी")
        .replace(Regex("""\bPAN\b"""), "पैन")
        .replace(Regex("""\bPakka\b"""), "पक्का")
        .replace(NUMBER) { number(it.value.replace(",", "")) }
        .replace(CAPITALS) { it.value.lowercase().replaceFirstChar(Char::uppercase) }
        .replace(Regex("""["“”•]"""), "")
        .replace(Regex("""[();]"""), ", ")
        .replace('-', ' ')
        .replace(Regex("""\s+"""), " ")
        .replace(Regex("""\s+([,।?!:])"""), "$1")
        .replace(Regex(""",(?:\s*,)+"""), ",")
        .replace(Regex("""[,:]+([।?!])"""), "$1")
        .trim(' ', ',')

    /**
     * Short pieces of a spoken line. Speech for one piece is made while the previous one plays, so the
     * first must be quick to make and none may be much longer than the one before it.
     */
    fun pieces(spoken: String): List<String> = spoken.split(SENTENCE_END).flatMap { sentence ->
        if (sentence.length <= MAX_PIECE) return@flatMap listOf(sentence)
        val out = mutableListOf<String>()
        for (clause in sentence.split(CLAUSE)) {
            val joins = out.isNotEmpty() && (out.last().length + clause.length < MAX_PIECE || clause.length < MIN_PIECE)
            if (joins) out[out.lastIndex] += " $clause" else out += clause
        }
        out
    }.filter { piece -> piece.any { it.isLetter() } }

    /** Account numbers, and anything written with a leading zero, are read digit by digit. */
    private fun number(s: String) = if (s.length > 8 || (s.length > 1 && s[0] == '0')) digits(s) else words(s.toLong())

    private fun below100(n: Long) = HindiNumberParser.DEVANAGARI_1_TO_99[n.toInt() - 1]

    private const val LAKH = 100_000L
    private const val CRORE = 10_000_000L
    private const val MAX_PIECE = 55
    /** A pause before a few words ("और आठ") splits what belongs together. */
    private const val MIN_PIECE = 20
}
