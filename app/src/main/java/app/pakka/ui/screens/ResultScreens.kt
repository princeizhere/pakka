package app.pakka.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.pakka.agent.CheckAgent
import app.pakka.core.cheque.Field
import app.pakka.core.cheque.Finding
import app.pakka.core.cheque.Severity
import app.pakka.core.share.ShareSummary
import app.pakka.core.voice.HindiSpeech
import app.pakka.ui.AppViewModel
import app.pakka.ui.AppLang
import app.pakka.ui.PkIcons
import app.pakka.ui.label
import app.pakka.ui.t
import app.pakka.ui.theme.Pk

@Composable
fun CheckingScreen(vm: AppViewModel) {
    val steps by vm.tracer.steps.collectAsState()
    val running by vm.tracer.running.collectAsState()
    val failed = vm.checkError
    PkPage(
        title = t(if (vm.docKind.isSlip) "आपकी पर्ची जाँच रहे हैं" else "आपका चेक जाँच रहे हैं", "Checking your ${vm.docKind.en.lowercase()}"),
        subtitle = t("हर क़दम इसी फ़ोन पर चलता है", "Every step runs on this phone"),
        onBack = { vm.back() },
        bottom = if (failed == null) null else ({
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton(t("होम", "Home"), vm::home, Modifier.weight(1f))
                PrimaryButton(t("फिर से कोशिश करें", "Try again"), { vm.back() }, Modifier.weight(1.4f))
            }
        }),
    ) {
        if (failed == null) {
            val sweep = rememberInfiniteTransition(label = "sweep")
            val x by sweep.animateFloat(0f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Reverse), label = "x")
            LiveLeaf(vm.docKind, emptyMap(), scan = { x })
        } else {
            Text(t("यह फ़ोटो जाँची नहीं जा सकी", "Couldn't check this picture"), style = MaterialTheme.typography.headlineLarge, color = Pk.Ink)
            Gap(8.dp)
            Text(failed, style = MaterialTheme.typography.bodyLarge, color = Pk.Ink)
        }
        Gap(20.dp)
        TraceList(steps, if (failed == null) running else null)
    }
}

@Composable
fun ResultScreen(vm: AppViewModel, onRescan: () -> Unit) {
    val r = vm.result ?: return
    val v = r.verdict
    val toFix = v.findings.filter { it.severity == Severity.ERROR || it.severity == Severity.WARNING }
    val rest = v.findings - toFix.toSet()
    PkPage(
        title = t("नतीजा", "Result"),
        subtitle = r.sourceLabel,
        onBack = { vm.back() },
        trailing = { SpeakButton { vm.speaker.say(r.summaryHi, r.summaryEn) } },
        bottom = {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton(t("होम", "Home"), vm::home, Modifier.weight(1f))
                PrimaryButton(t("दूसरा जाँचें", "Check another"), onRescan, Modifier.weight(1.4f))
            }
        },
    ) {
        Box {
            AnnotatedPaper(r, Modifier.padding(bottom = 34.dp))
            VerdictStamp(CheckAgent.worst(v), Modifier.align(Alignment.BottomStart).offset(x = 14.dp))
        }
        Gap(14.dp)
        val english = AppLang.english
        val (title, line) = ShareSummary.headline(v, r.kind, english)
        Text(title, style = MaterialTheme.typography.headlineLarge, color = Pk.Ink)
        Text(line, style = MaterialTheme.typography.bodyLarge, color = Pk.InkSoft)
        val context = LocalContext.current
        QuietButton(t("परिवार को भेजें", "Send to family"), { shareText(context, ShareSummary.text(r.kind, v, english)) }, icon = PkIcons.Share)

        if (toFix.isNotEmpty()) {
            Gap(18.dp)
            Findings(toFix, prominent = true) { vm.speaker.say(it.hi, it.en) }
        }
        if (rest.isNotEmpty()) {
            if (toFix.isNotEmpty()) SectionTitle(t("ये ठीक हैं", "These are fine")) else Gap(18.dp)
            Findings(rest, prominent = false) { vm.speaker.say(it.hi, it.en) }
        }
        SectionTitle(t("कैसे जाँचा गया", "How it was checked"))
        Evidence(r)
    }
}

/** Hands the text to whichever app the person picks (WhatsApp, SMS). Pakka itself sends nothing. */
private fun shareText(context: android.content.Context, text: String) {
    val send = android.content.Intent(android.content.Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(android.content.Intent.EXTRA_TEXT, text)
    context.startActivity(android.content.Intent.createChooser(send, t("परिवार को भेजें", "Send to family")))
}

/**
 * The closing danda is dropped on screen: right after an amount it reads as another digit
 * ("₹47,850।" looks like 47,8501). The spoken text keeps it.
 */
@Composable
private fun Findings(list: List<Finding>, prominent: Boolean, onSpeak: (Finding) -> Unit) {
    Group {
        list.forEachIndexed { i, f ->
            if (i > 0) GroupDivider(inset = 52.dp)
            Row(Modifier.padding(start = 16.dp, top = 14.dp, bottom = 14.dp, end = if (prominent) 4.dp else 16.dp), verticalAlignment = Alignment.Top) {
                Icon(severityIcon(f.severity), f.severity.name.lowercase(), tint = Pk.color(f.severity), modifier = Modifier.padding(top = 1.dp).size(22.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    if (prominent) FieldLabel(f.field.hi, f.field.en, Pk.color(f.severity))
                    Text(t(HindiSpeech.hindiDates(f.hi.removeSuffix("।")), f.en), style = if (prominent) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge, color = Pk.Ink)
                }
                if (prominent) SpeakButton { onSpeak(f) }
            }
        }
    }
}

@Composable
private fun SpeakButton(onClick: () -> Unit) =
    IconButton(onClick = onClick) { Icon(PkIcons.Speaker, t("पढ़कर सुनाएँ", "Read aloud"), tint = Pk.InkSoft, modifier = Modifier.size(22.dp)) }

/** For anyone who wants proof: what was read, every step with its real time, and what left the phone. */
@Composable
private fun Evidence(r: CheckAgent.Result) {
    Group {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Figure("${r.totalMillis} ms", t("इसी फ़ोन पर", "on this phone"), Modifier.weight(1f))
            Figure(r.networkBytes?.let { formatBytes(it) } ?: "n/a", t("भेजा या पाया", "sent or received"), Modifier.weight(1.1f))
            Figure(r.vitalsAfter.batteryTempC?.let { "%.1f°C".format(it) } ?: "n/a", t("बैटरी", "battery, ${r.vitalsAfter.thermal.lowercase()}"), Modifier.weight(1.1f))
        }
        GroupDivider()
        Fold(t("पक्का ने क्या पढ़ा", "What Pakka read")) {
            val byField = r.words.groupBy { it.field }
            r.kind.fields.filter { it != Field.SIGNATURE }.forEach { f ->
                Text(f.label, style = MaterialTheme.typography.bodySmall, color = Pk.InkSoft)
                Text(
                    byField[f]?.joinToString(" ") { it.text }?.ifBlank { null } ?: t("(कुछ नहीं पढ़ा गया)", "(nothing read)"),
                    style = MaterialTheme.typography.bodyLarge, color = Pk.Ink,
                )
                Gap(8.dp)
            }
            Text(
                t("समझा गया: अंकों में ₹${r.verdict.figuresValue ?: "-"}, शब्दों में ₹${r.verdict.wordsValue ?: "-"}, तारीख ${r.verdict.date ?: "-"}",
                    "Understood as: figures ₹${r.verdict.figuresValue ?: "-"}, words ₹${r.verdict.wordsValue ?: "-"}, date ${r.verdict.date ?: "-"}"),
                style = MaterialTheme.typography.bodyMedium, color = Pk.InkSoft,
            )
        }
        GroupDivider()
        Fold(t("जाँच के ${r.steps.size} क़दम", "Agent trace, ${r.steps.size} steps")) { TraceList(r.steps) }
    }
}

@Composable
private fun Figure(value: String, label: String, modifier: Modifier) = Column(modifier) {
    Text(value, style = MaterialTheme.typography.titleLarge, color = Pk.Ink)
    Text(label, style = MaterialTheme.typography.bodySmall, color = Pk.InkSoft)
}

@Composable
private fun Fold(title: String, content: @Composable () -> Unit) {
    var open by rememberSaveable(title) { mutableStateOf(false) }
    GroupRow(title, onClick = { open = !open }, trailing = {
        Icon(PkIcons.Expand, if (open) t("छिपाएँ", "Hide") else t("दिखाएँ", "Show"), tint = Pk.InkSoft, modifier = Modifier.size(22.dp).rotate(if (open) 180f else 0f))
    })
    if (open) Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 14.dp)) { content() }
}

private fun formatBytes(b: Long) = when {
    b < 1024 -> "$b B"
    b < 1024 * 1024 -> "%.1f KB".format(b / 1024f)
    else -> "%.1f MB".format(b / 1048576f)
}
