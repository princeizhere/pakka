package app.pakka.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.pakka.agent.CheckAgent
import app.pakka.core.cheque.Field
import app.pakka.core.cheque.Finding
import app.pakka.core.cheque.Severity
import app.pakka.ui.AppViewModel
import app.pakka.ui.PkIcons
import app.pakka.ui.theme.Pk

@Composable
fun CheckingScreen(vm: AppViewModel) {
    val steps by vm.tracer.steps.collectAsState()
    val running by vm.tracer.running.collectAsState()
    Column(
        Modifier.fillMaxSize().background(Pk.Mist).statusBarsPadding().navigationBarsPadding()
            .verticalScroll(rememberScrollState()),
    ) {
        TopBar("Checking your ${vm.docKind.en.lowercase()}", "Every step runs on this phone", onBack = { vm.back() })
        Column(Modifier.padding(20.dp)) {
            if (vm.checkError == null) {
                LinearProgressIndicator(Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)), color = Pk.Green, trackColor = Pk.Line)
                Gap(20.dp)
                SectionCard { TraceList(steps, running) }
            } else {
                SectionCard {
                    Column {
                        Text("Couldn't read this image", style = MaterialTheme.typography.titleLarge, color = Pk.Red)
                        Gap(6.dp)
                        Text(vm.checkError.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = Pk.InkSoft)
                        Gap(12.dp)
                        Button(onClick = vm::back, colors = ButtonDefaults.buttonColors(containerColor = Pk.Ink)) { Text("फिर से कोशिश करें · Try again") }
                        TextButton(onClick = vm::home) { Text("Back to home") }
                    }
                }
                Gap(16.dp)
                SectionCard { TraceList(steps) }
            }
        }
    }
}

@Composable
fun ResultScreen(vm: AppViewModel, onRescan: () -> Unit) {
    val r = vm.result ?: return
    val v = r.verdict
    val worst = CheckAgent.worst(v)
    val bannerColor = when {
        v.errors.isNotEmpty() -> Pk.Red
        v.warnings.isNotEmpty() -> Pk.Amber
        else -> Pk.Green
    }
    Column(
        Modifier.fillMaxSize().background(Pk.Mist).statusBarsPadding().navigationBarsPadding()
            .verticalScroll(rememberScrollState()),
    ) {
        TopBar("Result", r.sourceLabel, onBack = { vm.back() }) {
            IconButton(onClick = { vm.speaker.say(r.summaryHi, r.summaryEn) }) { Icon(PkIcons.Speaker, "Read aloud", tint = Pk.Ink) }
        }
        Column(Modifier.padding(horizontal = 20.dp)) {
            // Verdict banner
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(bannerColor).padding(20.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SeverityBadge(if (worst == Severity.TIP) Severity.PASS else worst, 34.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        when {
                            v.errors.isNotEmpty() -> "${v.errors.size} गड़बड़ी · ${v.errors.size} problem${if (v.errors.size > 1) "s" else ""}"
                            v.warnings.isNotEmpty() -> "जाँच लें · Please check"
                            else -> "पक्का! Ready to deposit"
                        },
                        style = MaterialTheme.typography.headlineMedium, color = Color.White,
                    )
                }
                Gap(8.dp)
                Text(r.summaryHi, style = MaterialTheme.typography.bodyLarge, color = Color.White)
                Text(r.summaryEn, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.85f))
            }
            Gap(16.dp)
            AnnotatedCheque(r)
            Gap(16.dp)

            Text("Findings", style = MaterialTheme.typography.titleLarge, color = Pk.Ink)
            Gap(8.dp)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                v.findings.forEach { FindingCard(it) { vm.speaker.say(it.hi, it.en) } }
            }

            Gap(20.dp)
            ReadValues(r)
            Gap(20.dp)
            AgentTraceCard(r)
            Gap(20.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onRescan, modifier = Modifier.weight(1f).height(54.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Pk.Ink)) { Text("Check another") }
                OutlinedButton(onClick = vm::home, modifier = Modifier.weight(1f).height(54.dp)) { Text("Home") }
            }
            Gap(24.dp)
        }
    }
}

@Composable
private fun FindingCard(f: Finding, onSpeak: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Pk.tint(f.severity)).padding(14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        SeverityBadge(f.severity, 26.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(f.field.en, style = MaterialTheme.typography.labelMedium, color = Pk.color(f.severity))
            Text(f.hi, style = MaterialTheme.typography.titleMedium, color = Pk.Ink)
            Gap(2.dp)
            Text(f.en, style = MaterialTheme.typography.bodyMedium, color = Pk.InkSoft)
        }
        IconButton(onClick = onSpeak) { Icon(PkIcons.Speaker, "Read aloud", tint = Pk.Ink, modifier = Modifier.size(20.dp)) }
    }
}

@Composable
private fun ReadValues(r: CheckAgent.Result) {
    var open by rememberSaveable { mutableStateOf(false) }
    SectionCard {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("What Pakka read", style = MaterialTheme.typography.titleMedium, color = Pk.Ink, modifier = Modifier.weight(1f))
                TextButton(onClick = { open = !open }) { Text(if (open) "Hide" else "Show") }
            }
            if (open) {
                val byField = r.words.groupBy { it.field }
                r.kind.fields.filter { it != Field.SIGNATURE }.forEach { f ->
                    Gap(6.dp)
                    Text(f.en, style = MaterialTheme.typography.labelMedium, color = Pk.InkSoft)
                    Text(
                        byField[f]?.joinToString(" ") { it.text }?.ifBlank { null } ?: "(nothing read)",
                        style = MaterialTheme.typography.bodyLarge, color = Pk.Ink,
                    )
                }
                Gap(6.dp)
                Text("Parsed: figures ₹${r.verdict.figuresValue ?: "-"} · words ₹${r.verdict.wordsValue ?: "-"} · date ${r.verdict.date ?: "-"}",
                    style = MaterialTheme.typography.bodyMedium, color = Pk.InkSoft)
            }
        }
    }
}

@Composable
private fun AgentTraceCard(r: CheckAgent.Result) {
    SectionCard {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(PkIcons.Shield, null, tint = Pk.Green, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Agent trace · on-device", style = MaterialTheme.typography.titleMedium, color = Pk.Ink, modifier = Modifier.weight(1f))
                Text("${r.totalMillis} ms", style = MaterialTheme.typography.titleMedium, color = Pk.Ink, fontWeight = FontWeight.Black)
            }
            Gap(12.dp)
            TraceList(r.steps)
            Gap(14.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Vital("Network", r.networkBytes?.let { formatBytes(it) } ?: "n/a", Modifier.weight(1f))
                Vital("Battery temp", r.vitalsAfter.batteryTempC?.let { "%.1f°C".format(it) } ?: "n/a", Modifier.weight(1f))
                Vital("Thermal", r.vitalsAfter.thermal, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Vital(label: String, value: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(Pk.Mist).padding(10.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Pk.InkSoft)
        Text(value, style = MaterialTheme.typography.titleMedium, color = Pk.Ink)
    }
}

private fun formatBytes(b: Long) = when {
    b < 1024 -> "$b B"
    b < 1024 * 1024 -> "%.1f KB".format(b / 1024f)
    else -> "%.1f MB".format(b / 1048576f)
}
