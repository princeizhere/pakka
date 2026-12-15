package app.pakka.core.slip

/**
 * Compares the account number read off a slip with the one the user saved.
 * A wrong digit sends money to someone else's account, so this is the slip's most important check;
 * but OCR can misread a handwritten digit, so a near-miss is "please re-check", not a verdict.
 */
object AccountCheck {

    enum class Outcome { MATCH, NEAR_MISS, MISMATCH, UNREADABLE }

    data class Result(val outcome: Outcome, val read: String, val differingPositions: List<Int>)

    /** Handwritten digits as OCR returns them: O→0, I/l/|→1, S→5, B→8; spaces and dashes dropped. */
    fun digits(raw: String?): String = raw.orEmpty()
        .map { c -> when (c) { 'O', 'o', 'D' -> '0'; 'I', 'l', '|', 'i' -> '1'; 'S', 's' -> '5'; 'B' -> '8'; 'Z', 'z' -> '2'; else -> c } }
        .filter { it.isDigit() }.joinToString("")

    fun compare(readRaw: String?, saved: String): Result {
        val read = digits(readRaw)
        val want = digits(saved)
        if (read.length < 6) return Result(Outcome.UNREADABLE, read, emptyList())
        if (read == want) return Result(Outcome.MATCH, read, emptyList())
        if (read.length == want.length) {
            val diff = read.indices.filter { read[it] != want[it] }
            val swapped = diff.size == 2 && diff[1] == diff[0] + 1 &&
                read[diff[0]] == want[diff[1]] && read[diff[1]] == want[diff[0]]
            return Result(if (diff.size == 1 || swapped) Outcome.NEAR_MISS else Outcome.MISMATCH, read, diff)
        }
        // One digit dropped or added: OCR merges or splits box borders, so re-check rather than fail.
        val oneOff = kotlin.math.abs(read.length - want.length) == 1 &&
            app.pakka.core.amount.Fuzzy.levenshtein(read, want) == 1
        return Result(if (oneOff) Outcome.NEAR_MISS else Outcome.MISMATCH, read, emptyList())
    }

    /** "XXXXXXX8901": never show a full account number on screen or in speech. */
    fun mask(d: String) = if (d.length <= 4) d else "•".repeat(d.length - 4) + d.takeLast(4)
}
