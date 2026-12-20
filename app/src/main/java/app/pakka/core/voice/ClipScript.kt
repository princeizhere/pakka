package app.pakka.core.voice

import app.pakka.core.amount.IndianAmountWords
import java.security.MessageDigest

/**
 * How a line is spoken from pre-recorded clips, the way bank phone lines do it.
 *
 * A spoken piece (see [HindiSpeech.pieces]) is played whole if it was recorded whole. Otherwise it is
 * played as recorded phrases, with every number stitched together from recorded number words, so any
 * amount, date or account digit can be said. Pure code: the app, the recorder and the build check all
 * split lines here, so they always agree on what has to be recorded.
 */
object ClipScript {

    sealed interface Seg {
        /** A recorded phrase or word. */
        data class Clip(val text: String) : Seg
        data class Pause(val ms: Int) : Seg
    }

    /** Pause after a number word that ends with a comma or full stop ("पचास,"). */
    const val PUNCTUATION_PAUSE_MS = 160

    private val TRAILING = charArrayOf(',', '।', '?', '!', ':', '.')

    /** Every word [HindiSpeech] uses for numbers, digits and dates. */
    val hindiNumberWords: Set<String> by lazy {
        buildSet {
            (0L..99L).forEach { addAll(HindiSpeech.words(it).split(' ')) }
            listOf(100L, 1_000L, 100_000L, 10_000_000L).forEach { addAll(HindiSpeech.words(it).split(' ')) }
            addAll(HindiSpeech.digits("0123456789").split(' '))
            listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec").forEach { m ->
                addAll(HindiSpeech.speakable("1 $m 2026").split(' '))
            }
        }
    }

    /** Every word of an amount written in English on the "Rupees" line ("Forty Seven Thousand ... Only"). */
    val englishNumberWords: Set<String> by lazy {
        buildSet {
            (1L..99L).forEach { addAll(IndianAmountWords.spell(it).split(' ')) }
            listOf(100L, 1_000L, 100_000L, 10_000_000L).forEach { addAll(IndianAmountWords.spell(it).split(' ')) }
            add("Only")
        }
    }

    fun isNumberWord(word: String) = word in hindiNumberWords || word in englishNumberWords

    /** The spoken pieces of an on-screen line, as recording keys. */
    fun pieces(line: String): List<String> = HindiSpeech.pieces(HindiSpeech.speakable(line)).map(::key)

    /**
     * A piece as recorded phrases and number words. A colon also ends a phrase, because what follows it
     * (a name, a value) changes from line to line.
     */
    fun split(piece: String): List<Seg> {
        val out = mutableListOf<Seg>()
        val run = mutableListOf<String>()
        fun flush() {
            if (run.isEmpty()) return
            val text = key(run.joinToString(" "))
            run.clear()
            if (text.any { it.isLetter() }) out += Seg.Clip(text)
        }
        for (token in piece.split(' ').filter { it.isNotBlank() }) {
            val word = token.trimEnd(*TRAILING)
            if (word.isNotEmpty() && isNumberWord(word)) {
                flush()
                out += Seg.Clip(word)
                if (word.length < token.length) out += Seg.Pause(PUNCTUATION_PAUSE_MS)
            } else {
                run += token
                if (token.endsWith(':')) flush()
            }
        }
        flush()
        return out
    }

    fun key(text: String): String = text.trim().replace(Regex("""\s+"""), " ")

    /** File name of the clip for [text], without extension. */
    fun fileName(text: String): String =
        MessageDigest.getInstance("SHA-1").digest(key(text).toByteArray(Charsets.UTF_8))
            .take(8).joinToString("") { "%02x".format(it) }
}
