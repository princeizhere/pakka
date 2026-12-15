package app.pakka.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    Column(
        Modifier.fillMaxSize().background(Pk.Mist).statusBarsPadding().navigationBarsPadding().imePadding()
            .verticalScroll(rememberScrollState()),
    ) {
        TopBar("Assisted mode", "For BC agents · every check is logged", onBack = { vm.back() })
        Column(Modifier.padding(horizontal = 20.dp)) {
            if (customerView && active != null) {
                CustomerView(vm, active) { customerView = false }
                return@Column
            }
            OutlinedTextField(
                value = vm.agentName, onValueChange = { vm.agentName = it },
                label = { Text("Agent name or ID") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            Gap(16.dp)
            Text("Queue", style = MaterialTheme.typography.titleMedium, color = Pk.Ink)
            Gap(6.dp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newName, onValueChange = { newName = it },
                    label = { Text("Customer first name or token no.") }, singleLine = true, modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Button(onClick = { vm.addCustomer(newName); newName = "" }, modifier = Modifier.height(56.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Pk.Ink)) { Text("Add") }
            }
            Text("Use a first name or token only. Don't enter phone or account numbers.",
                style = MaterialTheme.typography.bodyMedium, color = Pk.InkSoft)
            Gap(10.dp)
            if (vm.queue.isEmpty()) Text("No one waiting.", style = MaterialTheme.typography.bodyLarge, color = Pk.InkSoft)
            vm.queue.forEach { c ->
                val isActive = c == active
                Column(
                    Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(14.dp))
                        .background(if (isActive) Pk.Ink else Pk.Card)
                        .border(1.dp, Pk.Line, RoundedCornerShape(14.dp)).padding(14.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(c, style = MaterialTheme.typography.titleLarge, color = if (isActive) androidx.compose.ui.graphics.Color.White else Pk.Ink,
                            modifier = Modifier.weight(1f))
                        if (!isActive) TextButton(onClick = { vm.serve(c) }) { Text("Serve") }
                        else TextButton(onClick = { vm.finishCustomer() }) { Text("Done", color = Pk.Green) }
                    }
                    if (isActive) {
                        Gap(8.dp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(DocKind.CHEQUE to "Cheque", DocKind.DEPOSIT_SLIP to "Deposit", DocKind.WITHDRAWAL_SLIP to "Withdrawal").forEach { (k, l) ->
                                Button(onClick = { vm.openCameraCheck(k) }, modifier = Modifier.weight(1f).height(48.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = Pk.Green)) { Text(l, fontSize = 13.sp) }
                            }
                        }
                        Gap(6.dp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { vm.setKind(DocKind.CHEQUE); onScan() }, modifier = Modifier.weight(1f)) {
                                Text("Scan cheque", color = androidx.compose.ui.graphics.Color.White)
                            }
                            OutlinedButton(onClick = { customerView = true }, modifier = Modifier.weight(1f)) {
                                Text("Show customer", color = androidx.compose.ui.graphics.Color.White)
                            }
                        }
                    }
                }
            }
            Gap(18.dp)
            AuditCard(vm, null)
            Gap(16.dp)
        }
    }
}

/** Big, plain view to turn towards the customer: what was checked for them, and the result. */
@Composable
private fun CustomerView(vm: AppViewModel, customer: String, onClose: () -> Unit) {
    Text("$customer जी, आपके कागज़ों की जाँच", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Pk.Ink)
    Text("Checks done for you today, on this phone", style = MaterialTheme.typography.bodyLarge, color = Pk.InkSoft)
    Gap(14.dp)
    val mine = vm.audit.filter { it.customer == customer }
    if (mine.isEmpty()) Text("Nothing checked yet.", fontSize = 20.sp, color = Pk.InkSoft)
    mine.forEach { e ->
        SectionCard {
            Column {
                Text("${e.document} · ${e.amount}", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Pk.Ink)
                Text(
                    when (e.outcome) { "Ready" -> "पक्का ✓ Ready for the bank"; "Re-check" -> "दोबारा जाँचें · Please re-check"; else -> "गड़बड़ी · ${e.outcome}" },
                    fontSize = 20.sp, color = when (e.outcome) { "Ready" -> Pk.Green; "Re-check" -> Pk.Amber; else -> Pk.Red },
                )
                Text("#${e.seq} · ${time(e.timeMillis)} · checked by ${e.agent}", style = MaterialTheme.typography.bodyMedium, color = Pk.InkSoft)
            }
        }
        Gap(8.dp)
    }
    Gap(10.dp)
    Button(onClick = onClose, modifier = Modifier.fillMaxWidth().height(52.dp), colors = ButtonDefaults.buttonColors(containerColor = Pk.Ink)) {
        Text("Back to agent view")
    }
}

@Composable
private fun AuditCard(vm: AppViewModel, customer: String?) {
    val broken = vm.auditBrokenAt()
    SectionCard {
        Column {
            Text("Audit log", style = MaterialTheme.typography.titleMedium, color = Pk.Ink)
            Text(
                if (broken == null) "${vm.audit.size} entries · hash chain intact ✓"
                else "Chain broken at entry #${broken + 1}: the log was altered",
                color = if (broken == null) Pk.Green else Pk.Red, style = MaterialTheme.typography.bodyMedium,
            )
            Text("No images or account numbers are stored, only what was checked, the outcome and an image fingerprint (SHA-256).",
                style = MaterialTheme.typography.bodyMedium, color = Pk.InkSoft)
            vm.audit.filter { customer == null || it.customer == customer }.takeLast(8).reversed().forEach { e ->
                Gap(8.dp)
                Text("#${e.seq} ${time(e.timeMillis)} · ${e.customer} · ${e.document} · ${e.amount} · ${e.outcome}",
                    style = MaterialTheme.typography.bodyMedium, color = Pk.Ink)
                Text(e.findings, style = MaterialTheme.typography.labelMedium, color = Pk.InkSoft)
            }
        }
    }
}

private fun time(ms: Long) = SimpleDateFormat("d MMM HH:mm", Locale.ENGLISH).format(Date(ms))
