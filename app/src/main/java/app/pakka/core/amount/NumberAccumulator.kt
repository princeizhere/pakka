package app.pakka.core.amount

import kotlin.math.roundToLong

/**
 * Shared Indian-numbering accumulator used by both the English (handwriting) and the
 * Hindi (speech) parsers.
 *
 * Values below 100 add to the current group, "hundred" scales the current group,
 * and thousand / lakh / crore close the group into the running total.
 * Hindi fractional prefixes (saadhe, dedh, dhai, sawa, paune) modify the next scale word.
 */
internal class NumberAccumulator {

    enum class Modifier { NONE, SADHE, DEDH, DHAI, SAWA, PAUNE }

    private var total = 0.0
    private var current = 0.0
    private var modifier = Modifier.NONE
    var sawAnyNumber = false
        private set

    fun addValue(v: Double) {
        current += v
        sawAnyNumber = true
    }

    fun setModifier(m: Modifier) {
        modifier = m
        sawAnyNumber = true
    }

    fun scale(multiplier: Long) {
        val base = when (modifier) {
            Modifier.NONE -> if (current == 0.0) 1.0 else current
            Modifier.SADHE -> current + 0.5
            Modifier.DEDH -> 1.5
            Modifier.DHAI -> 2.5
            Modifier.SAWA -> (if (current == 0.0) 1.0 else current) + 0.25
            Modifier.PAUNE -> current - 0.25
        }
        modifier = Modifier.NONE
        sawAnyNumber = true
        if (multiplier == 100L) {
            current = base * 100
        } else {
            total += base * multiplier
            current = 0.0
        }
    }

    fun result(): Long? = if (!sawAnyNumber) null else (total + current).roundToLong()
}
