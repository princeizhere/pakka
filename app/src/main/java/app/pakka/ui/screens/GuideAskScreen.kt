package app.pakka.ui.screens

import android.Manifest
import android.app.DatePickerDialog
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import app.pakka.core.amount.IndianAmountWords
import app.pakka.core.cheque.DocKind
import androidx.fragment.app.FragmentActivity
import app.pakka.ui.AppViewModel
import app.pakka.ui.GuideStep
import app.pakka.ui.PkIcons
import app.pakka.ui.theme.Pk
import java.time.LocalDate
import java.time.format.DateTimeFormatter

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

    Column(
        Modifier.fillMaxSize().background(Pk.Mist).statusBarsPadding().navigationBarsPadding().imePadding(),
    ) {
        TopBar(
            title = "Fill a ${vm.docKind.en.lowercase()}",
            subtitle = "Step ${g.step.ordinal + 1} of 3",
            onBack = { vm.back() },
        )
        StepDots(g.step.ordinal)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        ) {
            Gap(18.dp)
            when (g.step) {
                GuideStep.AMOUNT -> AmountStep(vm, listen)
                GuideStep.PAYEE -> if (vm.docKind.isSlip) DetailsStep(vm) else PayeeStep(vm, listen)
                GuideStep.REVIEW -> ReviewStep(vm)
            }
            Gap(24.dp)
        }
    }
}

@Composable
private fun StepDots(active: Int) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(3) { i ->
            Box(
                Modifier.weight(1f).height(5.dp).clip(RoundedCornerShape(3.dp))
                    .background(if (i <= active) Pk.Ink else Pk.Line),
            )
        }
    }
}

@Composable
private fun Question(hi: String, en: String) {
    Text(hi, style = MaterialTheme.typography.headlineLarge, color = Pk.Ink)
    Gap(4.dp)
    Text(en, style = MaterialTheme.typography.bodyLarge, color = Pk.InkSoft)
}

@Composable
private fun AmountStep(vm: AppViewModel, listen: () -> Unit) {
    val g = vm.guide
    var typing by rememberSaveable { mutableStateOf(false) }
    var typed by rememberSaveable { mutableStateOf("") }

    when (vm.docKind) {
        DocKind.CHEQUE -> Question("कितने रुपये का चेक है?", "How much is the cheque for? Say it the way you'd say it at home.")
        DocKind.DEPOSIT_SLIP -> Question("कितने रुपये जमा करने हैं?", "How much cash are you depositing? Say it the way you'd say it at home.")
        DocKind.WITHDRAWAL_SLIP -> Question("कितने रुपये निकालने हैं?", "How much are you withdrawing? Say it the way you'd say it at home.")
    }
    Gap(26.dp)
    MicButton(listening = g.listening, level = g.level, onClick = listen)
    Gap(14.dp)
    Text(
        when {
            g.listening && g.partial.isNotBlank() -> "“${g.partial}”"
            g.listening -> "सुन रहा हूँ… e.g. “saintalis hazaar aath sau pachaas”"
            g.heard.isNotBlank() -> "Heard: “${g.heard}”"
            else -> "Tap the mic and speak"
        },
        style = MaterialTheme.typography.bodyLarge, color = Pk.InkSoft,
        modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
    )
    g.voiceError?.let {
        Gap(8.dp)
        Text(it, style = MaterialTheme.typography.bodyMedium, color = Pk.Red, modifier = Modifier.fillMaxWidth(),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
    Gap(18.dp)

    g.candidate?.let { amount ->
        SectionCard {
            Column {
                Text("₹${IndianAmountWords.groupIndian(amount)}", fontSize = 40.sp, fontWeight = FontWeight.Black, color = Pk.Ink)
                Gap(2.dp)
                Text(IndianAmountWords.forCheque(amount), style = MaterialTheme.typography.bodyLarge, color = Pk.InkSoft)
                Gap(14.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = vm::confirmAmount,
                        colors = ButtonDefaults.buttonColors(containerColor = Pk.Green),
                        modifier = Modifier.weight(1f).height(52.dp),
                    ) { Text("हाँ, सही है") }
                    OutlinedButton(onClick = listen, modifier = Modifier.weight(1f).height(52.dp)) { Text("फिर से बोलें") }
                }
            }
        }
        Gap(12.dp)
    }

    if (typing) {
        OutlinedTextField(
            value = typed,
            onValueChange = { typed = it.filter(Char::isDigit).take(11); vm.typeAmount(typed) },
            label = { Text("Amount in rupees") },
            prefix = { Text("₹ ") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
    } else {
        TextButton(onClick = { typing = true }, modifier = Modifier.fillMaxWidth()) {
            Icon(PkIcons.Edit, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Type the amount instead")
        }
    }
}

@Composable
private fun PayeeStep(vm: AppViewModel, listen: () -> Unit) {
    val g = vm.guide
    val context = LocalContext.current
    Question("चेक किसके नाम पर है?", "Who is the cheque for? Say the name or type it.")
    Gap(22.dp)
    MicButton(listening = g.listening, level = g.level, onClick = listen)
    Gap(10.dp)
    if (g.listening) {
        Text(g.partial.ifBlank { "Listening…" }, style = MaterialTheme.typography.bodyLarge, color = Pk.InkSoft,
            modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
    g.voiceError?.let {
        Text(it, style = MaterialTheme.typography.bodyMedium, color = Pk.Red, modifier = Modifier.fillMaxWidth(),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
    Gap(16.dp)
    OutlinedTextField(
        value = g.payee,
        onValueChange = vm::setPayee,
        label = { Text("Payee name (as it should appear)") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    Gap(16.dp)
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Date", style = MaterialTheme.typography.labelMedium, color = Pk.InkSoft)
                Text(g.date.format(DateTimeFormatter.ofPattern("d MMM yyyy")), style = MaterialTheme.typography.titleLarge, color = Pk.Ink)
                if (g.date == LocalDate.now()) Text("Today", style = MaterialTheme.typography.bodyMedium, color = Pk.Green)
            }
            OutlinedButton(onClick = {
                DatePickerDialog(context, { _, y, m, d -> vm.setDate(LocalDate.of(y, m + 1, d)) },
                    g.date.year, g.date.monthValue - 1, g.date.dayOfMonth).show()
            }) { Text("Change") }
        }
    }
    Gap(20.dp)
    Button(
        onClick = vm::confirmPayee,
        enabled = g.payee.isNotBlank(),
        modifier = Modifier.fillMaxWidth().height(56.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Pk.Ink),
    ) { Text("Continue") }
}

/** Slips: whose account. Pre-filled from the encrypted profile when it's unlocked. */
@Composable
private fun DetailsStep(vm: AppViewModel) {
    val g = vm.guide
    val activity = LocalContext.current as FragmentActivity
    Question("किसके खाते में?", "Whose account? Check the name and every digit of the account number.")
    Gap(18.dp)
    if (vm.hasSavedProfile && vm.profile == null) {
        OutlinedButton(
            onClick = { vm.unlockProfile(activity) { vm.useProfileInGuide() } },
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Icon(PkIcons.Shield, null); Spacer(Modifier.width(8.dp)); Text("Use my saved details (unlock)") }
        vm.profileMessage?.let { Text(it, color = Pk.Red, style = MaterialTheme.typography.bodyMedium) }
        Gap(14.dp)
    }
    OutlinedTextField(
        value = g.name, onValueChange = vm::setName,
        label = { Text("Account holder's name") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
    )
    Gap(12.dp)
    OutlinedTextField(
        value = g.account, onValueChange = vm::setAccount,
        label = { Text("Account number") }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        supportingText = { Text("${g.account.length} digits · Pakka checks each one on the slip") },
        modifier = Modifier.fillMaxWidth(),
    )
    Gap(20.dp)
    Button(
        onClick = vm::confirmDetails,
        enabled = g.name.isNotBlank() && g.account.length >= 6,
        modifier = Modifier.fillMaxWidth().height(56.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Pk.Ink),
    ) { Text("Continue") }
}

@Composable
private fun ReviewStep(vm: AppViewModel) {
    Question("अब कैमरा ${vm.docKind.hi} पर रखें", "Next, Pakka shows on the real ${vm.docKind.en.lowercase()} what to write in each box.")
    Gap(18.dp)
    SectionCard {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            vm.writeItems().forEach { item ->
                Column {
                    Text("${item.field.hi} · ${item.field.en}", style = MaterialTheme.typography.labelMedium, color = Pk.InkSoft)
                    Text(item.text, style = MaterialTheme.typography.titleLarge, color = Pk.Ink)
                }
            }
        }
    }
    Gap(14.dp)
    Text(
        "The amount in words is generated by tested code, not by an AI model, so it is always exact.",
        style = MaterialTheme.typography.bodyMedium, color = Pk.InkSoft,
    )
    Gap(18.dp)
    Button(
        onClick = vm::openWriteGuide,
        modifier = Modifier.fillMaxWidth().height(56.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Pk.Green),
    ) {
        Icon(PkIcons.Camera, null); Spacer(Modifier.width(8.dp)); Text("Open camera guide")
    }
}

@Composable
private fun MicButton(listening: Boolean, level: Float, onClick: () -> Unit) {
    val pulse = rememberInfiniteTransition(label = "pulse")
    val ring by pulse.animateFloat(1f, 1.35f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "ring")
    val lvl by animateFloatAsState(if (listening) 1f + level * 0.35f else 1f, label = "lvl")
    Box(Modifier.fillMaxWidth().height(150.dp), contentAlignment = Alignment.Center) {
        if (listening) {
            Box(Modifier.size(110.dp).scale(ring).clip(CircleShape).background(Pk.Red.copy(alpha = 0.15f)))
        }
        Box(
            Modifier.size(104.dp).scale(lvl).clip(CircleShape)
                .background(if (listening) Pk.Red else Pk.Ink)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(PkIcons.Mic, if (listening) "Stop" else "Speak", tint = Color.White, modifier = Modifier.size(46.dp))
        }
    }
}
