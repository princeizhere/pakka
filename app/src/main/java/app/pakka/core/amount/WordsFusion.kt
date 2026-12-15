package app.pakka.core.amount

/**
 * Combines two independent readings of the amount-in-words line: ML Kit OCR (always) and an
 * on-device vision-language model (when installed). Both transcriptions go through the same
 * deterministic [EnglishAmountParser]; the model never supplies a number directly.
 *
 * - Both agree on a value: high confidence, even if one needed fuzzy correction.
 * - Only one produced a value: use it, with that reading's own confidence.
 * - They disagree: keep the cleaner reading but mark it uncertain, so any words/figures
 *   mismatch becomes "please re-check" rather than a confident error.
 */
object WordsFusion {

    enum class Agreement { SINGLE_READER, AGREE, ONLY_PRIMARY, ONLY_SECOND, DISAGREE, NEITHER }

    data class Fused(
        val value: Long?,
        val confident: Boolean,
        val agreement: Agreement,
        val usedText: String?,
        val primaryValue: Long? = null,
        val secondValue: Long? = null,
    )

    fun fuse(primaryText: String?, secondText: String?): Fused {
        val p = EnglishAmountParser.parse(primaryText)
        if (secondText == null) return Fused(p.value, p.isClean, Agreement.SINGLE_READER, primaryText)
        val s = EnglishAmountParser.parse(secondText)
        val f = when {
            p.value == null && s.value == null -> Fused(null, false, Agreement.NEITHER, primaryText)
            p.value == s.value -> Fused(p.value, true, Agreement.AGREE, if (s.isClean) secondText else primaryText)
            s.value == null -> Fused(p.value, p.isClean, Agreement.ONLY_PRIMARY, primaryText)
            p.value == null -> Fused(s.value, s.isClean, Agreement.ONLY_SECOND, secondText)
            // Disagreement: prefer the reading that needed no guessing; the model on a tie.
            p.isClean && !s.isClean -> Fused(p.value, false, Agreement.DISAGREE, primaryText)
            else -> Fused(s.value, false, Agreement.DISAGREE, secondText)
        }
        return f.copy(primaryValue = p.value, secondValue = s.value)
    }
}
