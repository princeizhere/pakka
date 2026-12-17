package app.pakka.core.cheque

import app.pakka.core.amount.Fuzzy

/**
 * Is there a cheque (or slip) in this picture at all?
 *
 * Every leaf carries printed labels, filled in or not. If almost none of them can be read, the
 * photo is of something else, or too dark or blurred to judge, and an "amount is missing" verdict
 * would be a claim about paper Pakka never saw.
 */
object DocumentPresence {

    /** One label can turn up on any page ("pay", "bank"); two different ones rarely do by chance. */
    private const val MIN_LABELS = 2

    /** Shorter labels must match exactly: one wrong letter in "pay" is another word. */
    private const val FUZZY_MIN_LENGTH = 5
    private const val FUZZY_SIMILARITY = 0.8

    private val SHARED = setOf("rupees", "₹", "a/c", "bank", "branch", "sign", "signature", "signatory", "date", "ddmmyyyy")
    private val CHEQUE = SHARED + setOf("pay", "bearer", "order", "cheque", "ifsc", "payable", "valid")
    private val SLIP = SHARED + setOf("name", "account", "deposit", "withdrawal", "slip", "cash", "notes", "amount")

    fun isVisible(recognised: Collection<String>, kind: DocKind): Boolean = labels(recognised, kind).size >= MIN_LABELS

    internal fun labels(recognised: Collection<String>, kind: DocKind): Set<String> {
        val tokens = recognised.mapTo(mutableSetOf()) { it.lowercase().trim('.', ',', ':', ';', '(', ')') }
        return (if (kind.isSlip) SLIP else CHEQUE).filterTo(mutableSetOf()) { label ->
            tokens.any { it == label || (label == "₹" && it.startsWith(label)) || (label.length >= FUZZY_MIN_LENGTH && Fuzzy.similarity(label, it) >= FUZZY_SIMILARITY) }
        }
    }
}

/** Thrown instead of a verdict when the picture shows no [kind]. */
class DocumentNotVisibleException(val kind: DocKind) : Exception("No ${kind.en.lowercase()} visible in the image")
