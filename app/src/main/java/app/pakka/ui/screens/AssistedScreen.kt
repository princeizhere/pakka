package app.pakka.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.pakka.core.cheque.DocKind
import app.pakka.ui.AppViewModel
import app.pakka.ui.theme.Pk
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Assisted mode for BC agents (banking correspondents) and CSC operators who fill and check
 * paper for many customers a day: a queue, and an audit log the customer can read on screen.
 */
@Composable
fun AssistedScreen(vm: AppViewModel, onScan: () -> Unit) {
    var newName by rememberSaveable { mutableStateOf("") }
    var customerView by rememberSaveable { mutableStateOf(false) }
    val active = vm.activeCustomer
    if (customerView && active != null) {
        CustomerView(vm, active) { customerView = false }
        return
    }
    PkPage("Assisted mode", onBack = { vm.back() }, subtitle = "For bank agents. Every check is logged.") {
        PkField(vm.agentName, { vm.agentName = it }, "Agent name or ID")

        SectionTitle("Queue")
        Row(verticalAlignment = Alignment.CenterVertically) {
            PkField(newName, { newName = it }, "First name or token no.", Modifier.weight(1f))
            Spacer(Modifier.width(10.dp))
            PrimaryButton("Add", { vm.addCustomer(newName); newName = "" }, Modifier.padding(top = 6.dp))
        }
        Gap(6.dp)
        Text("Don't enter phone or account numbers.", style = MaterialTheme.typography.bodyMedium, color = Pk.InkSoft)
        if (vm.queue.isNotEmpty()) {
            Gap(14.dp)
            Group {
                vm.queue.forEachIndexed { i, c ->
                    if (i > 0) GroupDivider()
                    val serving = c == active
                    GroupRow(c, if (serving) "Being served" else null, trailing = {
                        if (serving) QuietButton("Done", { vm.finishCustomer() }) else QuietButton("Serve", { vm.serve(c) })
                    })
                    if (serving) ServingActions(vm, onScan) { customerView = true }
                }
            }
        }

        SectionTitle("Audit log")
        AuditLogView(vm)
    }
}

@Composable
private fun ServingActions(vm: AppViewModel, onScan: () -> Unit, onShowCustomer: () -> Unit) {
    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryButton("Cheque", { vm.openCameraCheck(DocKind.CHEQUE) }, Modifier.weight(1f))
            SecondaryButton("Deposit", { vm.openCameraCheck(DocKind.DEPOSIT_SLIP) }, Modifier.weight(1f))
        }
        Gap(8.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton("Withdrawal", { vm.openCameraCheck(DocKind.WITHDRAWAL_SLIP) }, Modifier.weight(1f))
            SecondaryButton("Scan cheque", { vm.setKind(DocKind.CHEQUE); onScan() }, Modifier.weight(1f))
        }
        QuietButton("Show customer", onShowCustomer)
    }
}

/** Big, plain view to turn towards the customer: what was checked for them, and the result. */
@Composable
private fun CustomerView(vm: AppViewModel, customer: String, onClose: () -> Unit) {
    val mine = vm.audit.filter { it.customer == customer }
    PkPage("For $customer", onBack = onClose, bottom = { PrimaryButton("Back to agent view", onClose, Modifier.fillMaxWidth()) }) {
        Text("$customer जी, आपके कागज़ों की जाँच", style = MaterialTheme.typography.headlineLarge, color = Pk.Ink)
        Text("Checked for you today, on this phone", style = MaterialTheme.typography.bodyLarge, color = Pk.InkSoft)
        Gap(20.dp)
        if (mine.isEmpty()) Text("Nothing checked yet.", style = MaterialTheme.typography.titleLarge, color = Pk.InkSoft)
        else Group {
            mine.forEachIndexed { i, e ->
                if (i > 0) GroupDivider()
                Column(Modifier.padding(16.dp)) {
                    Text("${e.document}, ${e.amount}", style = MaterialTheme.typography.headlineMedium, color = Pk.Ink)
                    Text(
                        when (e.outcome) { "Ready" -> "पक्का, ready for the bank"; "Re-check" -> "दोबारा जाँचें, please re-check"; else -> "गड़बड़ी: ${e.outcome}" },
                        style = MaterialTheme.typography.titleLarge,
                        color = when (e.outcome) { "Ready" -> Pk.Pass; "Re-check" -> Pk.Amber; else -> Pk.Red },
                    )
                    Text("No. ${e.seq}, ${time(e.timeMillis)}, checked by ${e.agent}", style = MaterialTheme.typography.bodyMedium, color = Pk.InkSoft)
                }
            }
        }
    }
}

@Composable
private fun AuditLogView(vm: AppViewModel) {
    val broken = vm.auditBrokenAt()
    Group {
        GroupRow(
            if (broken == null) "${vm.audit.size} entries, none altered" else "Log altered at entry ${broken + 1}",
            "Each entry is chained to the one before by SHA-256. No images or account numbers are stored.",
        )
        vm.audit.takeLast(8).reversed().forEach { e ->
            GroupDivider()
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text("${e.document}, ${e.amount}: ${e.outcome}", style = MaterialTheme.typography.titleMedium, color = Pk.Ink)
                Text("No. ${e.seq}, ${e.customer}, ${time(e.timeMillis)}", style = MaterialTheme.typography.bodyMedium, color = Pk.InkSoft)
                Text(e.findings, style = MaterialTheme.typography.bodySmall, color = Pk.InkSoft)
            }
        }
    }
}

private fun time(ms: Long) = SimpleDateFormat("d MMM HH:mm", Locale.ENGLISH).format(Date(ms))
