package app.pakka.core.cheque

import app.pakka.core.amount.LookalikeDigits
import java.time.DateTimeException
import java.time.LocalDate

/**
 * Reads the date boxes of a CTS cheque. CTS-2010 leaves print DD MM YYYY boxes, so the
 * handwriting is usually a run of digits; separators are accepted too.
 * OCR often reads the box borders as "|", so those are dropped before digits are read.
 */
object ChequeDateParser {

    sealed interface Result {
        data class Ok(val date: LocalDate) : Result
        data object Empty : Result
        data class Unreadable(val raw: String) : Result
    }

    fun parse(raw: String?): Result {
        if (raw.isNullOrBlank()) return Result.Empty
        val text = LookalikeDigits.fix(raw.replace("|", ""))

        Regex("(\\d{1,2})\\s*[/.\\-]\\s*(\\d{1,2})\\s*[/.\\-]\\s*(\\d{2,4})").find(text)?.let { m ->
            val (d, mo, y) = m.destructured
            build(d.toInt(), mo.toInt(), year(y))?.let { return Result.Ok(it) }
        }

        val digits = text.filter { it.isDigit() }
        when (digits.length) {
            0 -> return Result.Empty
            8 -> build(digits.substring(0, 2).toInt(), digits.substring(2, 4).toInt(), digits.substring(4).toInt())
            6 -> build(digits.substring(0, 2).toInt(), digits.substring(2, 4).toInt(), year(digits.substring(4)))
            else -> null
        }?.let { return Result.Ok(it) }
        return Result.Unreadable(raw)
    }

    private fun year(y: String): Int = if (y.length == 2) 2000 + y.toInt() else y.toInt()

    private fun build(d: Int, m: Int, y: Int): LocalDate? =
        try { if (y in 1990..2100) LocalDate.of(y, m, d) else null } catch (_: DateTimeException) { null }
}
