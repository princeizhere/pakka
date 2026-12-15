package app.pakka.core.amount

/** Small string-similarity helpers used to tolerate OCR and speech-recognition noise. */
internal object Fuzzy {

    fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            val t = prev; prev = cur; cur = t
        }
        return prev[b.length]
    }

    /** Edit budget that grows with word length: short words must match almost exactly. */
    fun budget(len: Int): Int = when {
        len <= 3 -> 0
        len <= 5 -> 1
        else -> 2
    }

    /** Closest key in [vocab] within the edit budget, or null. Exact hits win immediately. */
    fun <V> closest(token: String, vocab: Map<String, V>): Pair<String, V>? {
        vocab[token]?.let { return token to it }
        val max = budget(token.length)
        if (max == 0) return null
        var best: Pair<String, V>? = null
        var bestD = Int.MAX_VALUE
        for ((k, v) in vocab) {
            if (kotlin.math.abs(k.length - token.length) > max) continue
            val d = levenshtein(token, k)
            if (d <= max && d < bestD) { best = k to v; bestD = d }
        }
        return best
    }

    /** 0..1 similarity, used to compare a spoken payee name with what was written. */
    fun similarity(a: String, b: String): Double {
        val x = a.lowercase().filter { it.isLetterOrDigit() }
        val y = b.lowercase().filter { it.isLetterOrDigit() }
        if (x.isEmpty() && y.isEmpty()) return 1.0
        val d = levenshtein(x, y)
        return 1.0 - d.toDouble() / maxOf(x.length, y.length)
    }
}
