package app.pakka.core.amount

/**
 * Handwritten digits that OCR returns as letters: "S" for 5, "O" for 0, "l" for 1 and so on.
 * Use only on fields that can hold nothing but digits.
 */
object LookalikeDigits {

    fun fix(raw: String): String = buildString(raw.length) {
        for (c in raw) append(
            when (c) {
                'O', 'o', 'D' -> '0'
                'I', 'l', 'i', '|' -> '1'
                'Z', 'z' -> '2'
                'S', 's' -> '5'
                'B' -> '8'
                else -> c
            },
        )
    }

    /** True if reading [raw] as a number needs at least one such guess. */
    fun needsGuess(raw: String): Boolean = fix(raw) != raw
}
