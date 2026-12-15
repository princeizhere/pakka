package app.pakka.core.audit

import java.security.MessageDigest

/**
 * One check done by a BC agent (business correspondent) for a customer. No images and no full
 * account numbers are kept: only what was checked, the outcome and which engines ran.
 */
data class AuditEntry(
    val seq: Int,
    val timeMillis: Long,
    val agent: String,
    val customer: String,
    val document: String,
    val outcome: String,
    val findings: String,
    val amount: String,
    val engines: String,
    /** SHA-256 of the checked image, so a disputed check can be matched to a photo the customer kept. */
    val imageSha256: String,
    val prevHash: String,
    val hash: String,
)

/**
 * Append-only, hash-chained log: each entry's hash covers its fields and the previous hash, so
 * editing, deleting or reordering any past entry breaks every hash after it. Pure, testable logic;
 * storage is a plain text file (one line per entry).
 */
object AuditChain {
    const val GENESIS = "0000000000000000000000000000000000000000000000000000000000000000"
    private const val SEP = '\u001f'

    fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun payload(e: AuditEntry) = listOf(
        e.seq, e.timeMillis, e.agent, e.customer, e.document, e.outcome, e.findings, e.amount, e.engines, e.imageSha256, e.prevHash,
    ).joinToString(SEP.toString())

    fun append(
        log: List<AuditEntry>, timeMillis: Long, agent: String, customer: String, document: String,
        outcome: String, findings: String, amount: String, engines: String, imageSha256: String,
    ): AuditEntry {
        val prev = log.lastOrNull()?.hash ?: GENESIS
        val draft = AuditEntry(log.size + 1, timeMillis, agent, customer, document, outcome, findings, amount, engines, imageSha256, prev, "")
        return draft.copy(hash = sha256(payload(draft).toByteArray(Charsets.UTF_8)))
    }

    /** Index of the first entry that doesn't verify, or null if the whole chain is intact. */
    fun firstBroken(log: List<AuditEntry>): Int? {
        var prev = GENESIS
        log.forEachIndexed { i, e ->
            if (e.seq != i + 1 || e.prevHash != prev) return i
            if (sha256(payload(e.copy(hash = "")).toByteArray(Charsets.UTF_8)) != e.hash) return i
            prev = e.hash
        }
        return null
    }

    // ---- line format: fields escaped and separated by tabs ------------------------------

    private fun esc(s: String) = s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n")
    private fun unesc(s: String): String {
        val b = StringBuilder(); var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                b.append(when (s[i + 1]) { 't' -> '\t'; 'n' -> '\n'; else -> s[i + 1] }); i += 2
            } else { b.append(c); i++ }
        }
        return b.toString()
    }

    fun toLine(e: AuditEntry) = listOf(
        e.seq.toString(), e.timeMillis.toString(), e.agent, e.customer, e.document, e.outcome, e.findings,
        e.amount, e.engines, e.imageSha256, e.prevHash, e.hash,
    ).joinToString("\t") { esc(it) }

    fun fromLine(line: String): AuditEntry? {
        val f = line.split('\t').map { unesc(it) }
        if (f.size != 12) return null
        return AuditEntry(f[0].toIntOrNull() ?: return null, f[1].toLongOrNull() ?: return null,
            f[2], f[3], f[4], f[5], f[6], f[7], f[8], f[9], f[10], f[11])
    }
}
