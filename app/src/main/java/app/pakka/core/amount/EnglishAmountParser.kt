package app.pakka.core.amount

/**
 * Parses an amount written in English words, as read off a handwritten cheque by OCR.
 *
 * OCR on handwriting is noisy ("Fourty", "Thousend", "fortyseven"), so every token is
 * matched against a small vocabulary with an edit-distance budget, and run-together
 * words are split greedily. The parser reports how much it had to guess so the
 * rules engine can downgrade a confident "mismatch" into "please check".
 */
object EnglishAmountParser {

    data class Result(
        val value: Long?,
        val paise: Int,
        val unknownTokens: List<String>,
        val correctedTokens: Int,
    ) {
        /** True when the reading needed no guessing at all. */
        val isClean: Boolean get() = unknownTokens.isEmpty() && correctedTokens == 0
    }

    internal val UNITS: Map<String, Int> = mapOf(
        "zero" to 0, "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5,
        "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10, "eleven" to 11,
        "twelve" to 12, "thirteen" to 13, "fourteen" to 14, "fifteen" to 15, "sixteen" to 16,
        "seventeen" to 17, "eighteen" to 18, "nineteen" to 19, "twenty" to 20, "thirty" to 30,
        "forty" to 40, "fourty" to 40, "fifty" to 50, "sixty" to 60, "seventy" to 70,
        "eighty" to 80, "ninety" to 90,
    )
    internal val SCALES: Map<String, Long> = mapOf(
        "hundred" to 100L, "thousand" to 1_000L,
        "lakh" to 100_000L, "lakhs" to 100_000L, "lac" to 100_000L, "lacs" to 100_000L,
        "crore" to 10_000_000L, "crores" to 10_000_000L,
    )
    private val IGNORED = setOf("rupees", "rupee", "rs", "inr", "only", "and", "of", "the")
    private val PAISE = setOf("paise", "paisa")

    private val VOCAB: Map<String, Any> = UNITS + SCALES

    fun parse(text: String?): Result {
        if (text.isNullOrBlank()) return Result(null, 0, emptyList(), 0)
        val raw = text.lowercase()
            .replace(Regex("[^a-z0-9 ]"), " ")
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }

        val tokens = raw.flatMap { splitRunTogether(it) }
        val acc = NumberAccumulator()
        val unknown = mutableListOf<String>()
        var corrected = 0
        // Where the paise part would start: after "and", or after the last scale word.
        var paiseBoundary = 0L

        for (tok in tokens) {
            if (tok == "and") { paiseBoundary = acc.result() ?: 0L; continue }
            if (tok in IGNORED) continue
            if (tok.all { it.isDigit() }) { acc.addValue(tok.toDouble()); continue }
            if (Fuzzy.closest(tok, PAISE.associateWith { 0 }) != null) {
                val now = acc.result() ?: 0L
                val paise = (now - paiseBoundary).toInt()
                return if (paise in 0..99) {
                    Result(paiseBoundary.takeIf { acc.sawAnyNumber }, paise, unknown, corrected)
                } else {
                    Result(now, 0, unknown + tok, corrected)
                }
            }
            val hit = Fuzzy.closest(tok, VOCAB)
            if (hit == null) {
                if (Fuzzy.closest(tok, IGNORED.associateWith { 0 }) != null) corrected++ else unknown += tok
                continue
            }
            if (hit.first != tok) corrected++
            when (val v = hit.second) {
                is Int -> acc.addValue(v.toDouble())
                is Long -> { acc.scale(v); paiseBoundary = acc.result() ?: 0L }
            }
        }
        return Result(acc.result(), 0, unknown, corrected)
    }

    /** "fortyseven" -> ["forty", "seven"]; leaves the token alone if it can't be fully split. */
    private fun splitRunTogether(token: String): List<String> {
        if (token.length < 7 || token in VOCAB || token.all { it.isDigit() }) return listOf(token)
        val keys = (VOCAB.keys + IGNORED).sortedByDescending { it.length }
        val out = mutableListOf<String>()
        var i = 0
        while (i < token.length) {
            val k = keys.firstOrNull { token.startsWith(it, i) } ?: return listOf(token)
            out += k
            i += k.length
        }
        return out
    }
}
