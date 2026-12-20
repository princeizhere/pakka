package app.pakka.ui.screens

import android.Manifest
import android.app.DatePickerDialog
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import app.pakka.core.amount.IndianAmountWords
import app.pakka.core.cheque.DocKind
import app.pakka.core.cheque.Field
import app.pakka.ui.AppViewModel
import app.pakka.ui.GuideStep
import app.pakka.ui.PkIcons
import app.pakka.ui.AppLang
import app.pakka.ui.t
import app.pakka.core.voice.HindiSpeech
import java.util.Locale
import app.pakka.ui.theme.Pk
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.sin

/** Three questions, with the paper filling in above them as they are answered. */
@Composable
fun GuideAskScreen(vm: AppViewModel) {
    val g = vm.guide
    val context = LocalContext.current
    var pendingListen by remember { mutableStateOf(false) }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted && pendingListen) vm.listen()
        else if (!granted) vm.micDenied()
        pendingListen = false
    }
    val listen = {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) vm.listen()
        else { pendingListen = true; micPermission.launch(Manifest.permission.RECORD_AUDIO) }
    }

    PkPage(
        title = t("${vm.docKind.hi} भरें", "Fill a ${vm.docKind.en.lowercase()}"),
        subtitle = t("क़दम ${g.step.ordinal + 1} / 3", "Step ${g.step.ordinal + 1} of 3"),
        onBack = { vm.back() },
        bottom = { StepAction(vm, listen) },
    ) {
        LiveLeaf(vm.docKind, written(vm), active = askedField(vm))
        Gap(26.dp)
        when (g.step) {
            GuideStep.AMOUNT -> AmountStep(vm, listen)
            GuideStep.PAYEE -> if (vm.docKind.isSlip) DetailsStep(vm) else PayeeStep(vm, listen)
            GuideStep.REVIEW -> ReviewStep(vm)
        }
    }
}

/** What is known so far, where it will go on the paper. */
private fun written(vm: AppViewModel): Map<Field, String> {
    val g = vm.guide
    val amount = g.candidate ?: g.amount
    return buildMap {
        put(Field.DATE, g.date.format(DateTimeFormatter.ofPattern("ddMMyyyy")))
        put(Field.PAYEE, g.payee)
        put(Field.NAME, g.name)
        put(Field.ACCOUNT, g.account)
        if (amount != null) {
            put(Field.WORDS, "${IndianAmountWords.spell(amount)} Only")
            put(Field.FIGURES, IndianAmountWords.forFiguresBox(amount))
        }
    }
}

private fun askedField(vm: AppViewModel): Field? = when (vm.guide.step) {
    GuideStep.AMOUNT -> Field.FIGURES
    GuideStep.PAYEE -> if (vm.docKind.isSlip) Field.ACCOUNT else Field.PAYEE
    GuideStep.REVIEW -> null
}

@Composable
private fun ColumnScope.StepAction(vm: AppViewModel, listen: () -> Unit) {
    val g = vm.guide
    when (g.step) {
        GuideStep.AMOUNT -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (g.candidate != null) SecondaryButton(t("फिर से बोलें", "Say again"), listen, Modifier.weight(1f))
            PrimaryButton(t("हाँ, सही है", "Yes, that's right"), vm::confirmAmount, Modifier.weight(1f), enabled = g.candidate != null)
        }
        GuideStep.PAYEE ->
            if (vm.docKind.isSlip) PrimaryButton(t("आगे बढ़ें", "Continue"), vm::confirmDetails, Modifier.fillMaxWidth(), enabled = g.name.isNotBlank() && g.account.length >= 6)
            else PrimaryButton(t("आगे बढ़ें", "Continue"), vm::confirmPayee, Modifier.fillMaxWidth(), enabled = g.payee.isNotBlank())
        GuideStep.REVIEW -> PrimaryButton(t("कैमरा खोलें", "Open camera guide"), vm::openWriteGuide, Modifier.fillMaxWidth(), PkIcons.Camera)
    }
}

/** The question, in the chosen language, with an optional quieter line under it. */
@Composable
private fun Question(text: String, note: String? = null) {
    Text(text, style = MaterialTheme.typography.headlineLarge, color = Pk.Ink)
    if (note != null) Text(note, style = MaterialTheme.typography.bodyLarge, color = Pk.InkSoft)
}

private val LISTENING get() = t("सुन रही हूँ…", "Listening…")

@Composable
private fun AmountStep(vm: AppViewModel, listen: () -> Unit) {
    val g = vm.guide
    var typing by rememberSaveable { mutableStateOf(false) }
    var typed by rememberSaveable { mutableStateOf("") }

    when (vm.docKind) {
        DocKind.CHEQUE -> Question(t("कितने रुपये का चेक है?", "How much is the cheque for?"))
        DocKind.DEPOSIT_SLIP -> Question(t("कितने रुपये जमा करने हैं?", "How much cash are you depositing?"))
        DocKind.WITHDRAWAL_SLIP -> Question(t("कितने रुपये निकालने हैं?", "How much are you withdrawing?"))
    }
    g.candidate?.let { amount ->
        Gap(16.dp)
        Text("₹${IndianAmountWords.groupIndian(amount)}", style = MaterialTheme.typography.displayLarge, color = Pk.Pen)
        // Read back in the chosen language, so a misheard amount is easy to catch.
        Text(t("${HindiSpeech.words(amount)} रुपये", IndianAmountWords.forCheque(amount)), style = MaterialTheme.typography.bodyLarge, color = Pk.Ink)
    }
    Gap(20.dp)
    MicBar(g.listening, g.level, listen, when {
        g.listening && g.partial.isNotBlank() -> "“${g.partial}”"
        g.listening -> LISTENING
        g.heard.isNotBlank() -> t("सुना: “${g.heard}”", "Heard: “${g.heard}”")
        else -> t("छूकर बोलें, जैसे “सैंतालीस हज़ार आठ सौ पचास”", "Tap and say it, like “forty seven thousand eight hundred fifty”")
    })
    VoiceError(g.voiceError)
    Gap(8.dp)
    if (typing) {
        Gap(8.dp)
        PkField(
            typed, { typed = it.filter(Char::isDigit).take(11); vm.typeAmount(typed) }, t("रकम, रुपये में", "Amount in rupees"),
            prefix = "₹ ", keyboard = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
    } else QuietButton(t("रकम लिखकर भरें", "Type the amount instead"), { typing = true }, icon = PkIcons.Edit)
}

@Composable
private fun PayeeStep(vm: AppViewModel, listen: () -> Unit) {
    val g = vm.guide
    val context = LocalContext.current
    Question(t("चेक किसके नाम पर है?", "Who is the cheque for?"))
    Gap(20.dp)
    MicBar(g.listening, g.level, listen, if (g.listening) g.partial.ifBlank { LISTENING } else t("छूकर नाम बोलें, या नीचे लिखें", "Tap and say the name, or type it below"))
    VoiceError(g.voiceError)
    Gap(16.dp)
    PkField(g.payee, vm::setPayee, t("पाने वाले का नाम (जैसा चेक पर लिखना है)", "Payee name (as it should appear)"))
    Gap(16.dp)
    Group {
        GroupRow(
            title = (if (g.date == LocalDate.now()) t("आज, ", "Today, ") else "") +
                g.date.format(DateTimeFormatter.ofPattern("d MMMM yyyy", if (AppLang.english) Locale.ENGLISH else Locale.forLanguageTag("hi-IN"))),
            supporting = t("चेक पर तारीख", "Date on the cheque"),
            trailing = {
                QuietButton(t("बदलें", "Change"), {
                    DatePickerDialog(context, { _, y, m, d -> vm.setDate(LocalDate.of(y, m + 1, d)) },
                        g.date.year, g.date.monthValue - 1, g.date.dayOfMonth).show()
                })
            },
        )
    }
}

/** Slips: whose account. Pre-filled from the encrypted profile when it's unlocked. */
@Composable
private fun DetailsStep(vm: AppViewModel) {
    val g = vm.guide
    val activity = LocalContext.current as FragmentActivity
    Question(t("किसके खाते में?", "Whose account is it?"))
    Gap(18.dp)
    if (vm.hasSavedProfile && vm.profile == null) {
        SecondaryButton(t("मेरी सेव की हुई जानकारी लें", "Use my saved details"), { vm.unlockProfile(activity) { vm.useProfileInGuide() } }, Modifier.fillMaxWidth(), PkIcons.Shield)
        VoiceError(vm.profileMessage)
        Gap(14.dp)
    }
    PkField(g.name, vm::setName, t("खाताधारक का नाम", "Account holder's name"))
    Gap(12.dp)
    PkField(
        g.account, vm::setAccount, t("खाता संख्या", "Account number"),
        supporting = t("${g.account.length} अंक। पक्का पर्ची पर हर अंक मिलाकर जाँचेगा।", "${g.account.length} digits. Pakka checks each one on the slip."),
        keyboard = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
}

@Composable
private fun ReviewStep(vm: AppViewModel) {
    Question(
        t("अब कैमरा ${vm.docKind.hi} पर रखें", "Now point the camera at the ${vm.docKind.en.lowercase()}"),
        t("पक्का असली ${vm.docKind.hi} पर दिखाएगा कि इनमें से हर चीज़ कहाँ लिखनी है।", "Pakka will show where to write each of these on the real ${vm.docKind.en.lowercase()}."),
    )
    Gap(20.dp)
    Group {
        vm.writeItems().filter { it.field != Field.SIGNATURE }.forEachIndexed { i, item ->
            if (i > 0) GroupDivider()
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                FieldLabel(item.field.hi, item.field.en, Pk.InkSoft)
                Text(item.text, style = MaterialTheme.typography.titleMedium, color = Pk.Pen)
            }
        }
    }
    Gap(12.dp)
    Text(
        t("शब्दों में रकम तय नियमों से बनती है, AI मॉडल से नहीं, इसलिए वह हमेशा अंकों से मेल खाती है।",
            "The words are worked out by fixed rules, not by an AI model, so they always match the figures."),
        style = MaterialTheme.typography.bodyMedium, color = Pk.InkSoft,
    )
}

@Composable
private fun VoiceError(message: String?) {
    if (message == null) return
    Gap(10.dp)
    Text(message, style = MaterialTheme.typography.bodyMedium, color = Pk.Red)
}

/** The mic, with a level meter that moves only with the speaker's voice. */
@Composable
private fun MicBar(listening: Boolean, level: Float, onClick: () -> Unit, prompt: String) {
    val heard by animateFloatAsState(if (listening) level.coerceIn(0f, 1f) else 0f, label = "level")
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Pk.Card).clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(60.dp).clip(CircleShape).background(if (listening) Pk.Red else Pk.Brand),
            contentAlignment = Alignment.Center,
        ) { Icon(if (listening) PkIcons.Stop else PkIcons.Mic, if (listening) t("रोकें", "Stop") else t("बोलें", "Speak"), tint = Color.White, modifier = Modifier.size(28.dp)) }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(prompt, style = MaterialTheme.typography.bodyLarge, color = Pk.Ink)
            if (listening) {
                Gap(8.dp)
                Canvas(Modifier.fillMaxWidth().height(18.dp)) {
                    val step = 6.dp.toPx()
                    val n = (size.width / step).toInt()
                    repeat(n) { i ->
                        val shape = 0.35f + 0.65f * abs(sin(i * 0.9f) * sin(i * 0.23f + 0.6f))
                        val h = (size.height * heard * shape).coerceAtLeast(2.dp.toPx())
                        drawLine(Pk.Red, Offset(i * step, center.y - h / 2), Offset(i * step, center.y + h / 2), 2.5.dp.toPx(), StrokeCap.Round)
                    }
                }
            }
        }
    }
}
