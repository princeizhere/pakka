package app.pakka.core

import app.pakka.core.audit.AuditChain
import app.pakka.core.audit.AuditEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AuditChainTest {
    private fun build(n: Int): List<AuditEntry> {
        val log = mutableListOf<AuditEntry>()
        repeat(n) { i ->
            log += AuditChain.append(log, 1_000L + i, "Agent A", "Customer ${i + 1}", "Cheque",
                if (i % 2 == 0) "Ready" else "1 problem", "AMOUNT_MATCH", "₹47,850", "ML Kit · Gemma 4 E2B GPU", "ab$i")
        }
        return log
    }

    @Test fun intactChainVerifies() = assertNull(AuditChain.firstBroken(build(5)))

    @Test fun editingAnOldEntryIsDetected() {
        val log = build(5).toMutableList()
        log[1] = log[1].copy(outcome = "Ready")
        assertEquals(1, AuditChain.firstBroken(log))
    }

    @Test fun deletingAnEntryIsDetected() {
        val log = build(5).toMutableList()
        log.removeAt(2)
        assertEquals(2, AuditChain.firstBroken(log))
    }

    @Test fun rehashingOneEntryStillBreaksTheNext() {
        val log = build(4).toMutableList()
        val forged = log[1].copy(outcome = "Ready")
        log[1] = forged.copy(hash = AuditChain.sha256("forged".toByteArray()))
        assertEquals(1, AuditChain.firstBroken(log))
    }

    @Test fun lineRoundTripsEvenWithTabsAndNewlines() {
        val e = AuditChain.append(emptyList(), 5L, "A\tgent", "Cust\nomer", "Slip", "Ready", "X\\Y", "₹1", "OCR", "00")
        assertEquals(e, AuditChain.fromLine(AuditChain.toLine(e)))
    }
}
