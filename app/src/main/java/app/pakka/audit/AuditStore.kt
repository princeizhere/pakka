package app.pakka.audit

import android.content.Context
import app.pakka.core.audit.AuditChain
import app.pakka.core.audit.AuditEntry
import java.io.File

/** The BC-agent audit log on disk: app-private, append-only, one hash-chained line per check. */
class AuditStore(context: Context) {
    private val file = File(context.filesDir, "audit.log")

    fun load(): List<AuditEntry> = if (!file.exists()) emptyList()
    else file.readLines().filter { it.isNotBlank() }.mapNotNull(AuditChain::fromLine)

    fun append(e: AuditEntry) = file.appendText(AuditChain.toLine(e) + "\n")
}
