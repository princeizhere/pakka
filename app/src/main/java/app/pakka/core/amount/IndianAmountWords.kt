package app.pakka.core.amount

/**
 * Deterministic rupee formatting in the Indian numbering system.
 *
 * The amount in words printed on a cheque is never produced by a language model:
 * a single wrong word makes the instrument invalid, so this is plain, tested code.
 */
object IndianAmountWords {

    private val ONES = arrayOf(
        "", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine",
        "Ten", "Eleven", "Twelve", "Thirteen", "Fourteen", "Fifteen", "Sixteen",
        "Seventeen", "Eighteen", "Nineteen",
    )
    private val TENS = arrayOf(
        "", "", "Twenty", "Thirty", "Forty", "Fifty", "Sixty", "Seventy", "Eighty", "Ninety",
    )

    /** "Forty Seven Thousand Eight Hundred Fifty" for 47850. */
    fun spell(amount: Long): String {
        require(amount >= 0) { "amount must be non-negative" }
        if (amount == 0L) return "Zero"
        val parts = mutableListOf<String>()
        val crore = amount / 10_000_000
        val lakh = (amount / 100_000) % 100
        val thousand = (amount / 1_000) % 100
        val rest = (amount % 1_000).toInt()
        if (crore > 0) parts += "${spell(crore)} Crore"
        if (lakh > 0) parts += "${twoDigits(lakh.toInt())} Lakh"
        if (thousand > 0) parts += "${twoDigits(thousand.toInt())} Thousand"
        if (rest > 0) parts += threeDigits(rest)
        return parts.joinToString(" ")
    }

    /** "Rupees Forty Seven Thousand Eight Hundred Fifty Only". */
    fun forCheque(rupees: Long, paise: Int = 0): String {
        require(paise in 0..99) { "paise must be 0..99" }
        val sb = StringBuilder("Rupees ").append(spell(rupees))
        if (paise > 0) sb.append(" and ").append(twoDigits(paise)).append(" Paise")
        return sb.append(" Only").toString()
    }

    /** Indian digit grouping: 1,20,000 and 47,850. */
    fun groupIndian(amount: Long): String {
        val s = amount.toString()
        if (s.length <= 3) return s
        val last3 = s.takeLast(3)
        val head = s.dropLast(3)
        val groups = head.reversed().chunked(2).joinToString(",").reversed()
        return "$groups,$last3"
    }

    /** What to write in the figures box: "47,850/-". The terminator stops anyone appending digits. */
    fun forFiguresBox(rupees: Long): String = "${groupIndian(rupees)}/-"

    private fun twoDigits(n: Int): String =
        if (n < 20) ONES[n] else listOf(TENS[n / 10], ONES[n % 10]).filter { it.isNotEmpty() }.joinToString(" ")

    private fun threeDigits(n: Int): String {
        val h = n / 100
        val r = n % 100
        return buildList {
            if (h > 0) add("${ONES[h]} Hundred")
            if (r > 0) add(twoDigits(r))
        }.joinToString(" ")
    }
}
