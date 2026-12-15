package app.pakka.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import app.pakka.core.cheque.DocKind
import app.pakka.core.slip.AccountCheck
import app.pakka.ui.AppViewModel
import app.pakka.ui.PkIcons
import app.pakka.ui.Screen
import app.pakka.ui.theme.Pk

val SLIP_SAMPLES = listOf(
    Sample("samples/deposit_ok.jpg", "Deposit slip", "₹60,000 cash · PAN tip") to DocKind.DEPOSIT_SLIP,
    Sample("samples/withdrawal_wrong_digit.jpg", "Withdrawal slip", "two a/c digits swapped (save 30124567890 in My details to see it caught)") to DocKind.WITHDRAWAL_SLIP,
)

@Composable
fun SlipsScreen(vm: AppViewModel, onScan: () -> Unit, onSample: (Sample, DocKind) -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Pk.Mist).statusBarsPadding().navigationBarsPadding()
            .verticalScroll(rememberScrollState()),
    ) {
        TopBar("Bank slips", "जमा और निकासी पर्ची", onBack = { vm.back() })
        Column(Modifier.padding(horizontal = 20.dp)) {
            Gap(8.dp)
            ProfileCard(vm)
            Gap(16.dp)
            listOf(DocKind.DEPOSIT_SLIP, DocKind.WITHDRAWAL_SLIP).forEach { kind ->
                SectionCard {
                    Column {
                        Text("${kind.hi} · ${kind.en}", style = MaterialTheme.typography.titleLarge, color = Pk.Ink)
                        Gap(4.dp)
                        Text(
                            if (kind == DocKind.DEPOSIT_SLIP) "Say the amount; Pakka shows what to write, then checks the account digits, amount and PAN rule."
                            else "Say the amount; Pakka shows what to write, then checks the account digits, amount and signature.",
                            style = MaterialTheme.typography.bodyMedium, color = Pk.InkSoft,
                        )
                        Gap(12.dp)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { vm.startGuide(kind) },
                                modifier = Modifier.weight(1f).height(52.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Pk.Ink),
                            ) { Icon(PkIcons.Mic, null); Spacer(Modifier.width(6.dp)); Text("Fill") }
                            OutlinedButton(
                                onClick = { vm.openCameraCheck(kind) },
                                modifier = Modifier.weight(1f).height(52.dp),
                            ) { Icon(PkIcons.Camera, null); Spacer(Modifier.width(6.dp)); Text("Check") }
                            OutlinedButton(
                                onClick = { vm.setKind(kind); onScan() },
                                modifier = Modifier.height(52.dp),
                            ) { Icon(PkIcons.Scan, "Scan with document scanner") }
                        }
                    }
                }
                Gap(12.dp)
            }
            Gap(8.dp)
            Text("Try a sample slip", style = MaterialTheme.typography.titleMedium, color = Pk.Ink)
            Text(
                "Pakka's own generic slip design, printed and filled for testing. Real slips differ by bank.",
                style = MaterialTheme.typography.bodyMedium, color = Pk.InkSoft,
            )
            Gap(10.dp)
            SLIP_SAMPLES.forEach { (s, kind) ->
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 8.dp)
                        .clip(RoundedCornerShape(14.dp)).background(Pk.Card)
                        .border(1.dp, Pk.Line, RoundedCornerShape(14.dp))
                        .clickable { onSample(s, kind) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(PkIcons.Image, null, tint = Pk.InkSoft, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.label, style = MaterialTheme.typography.titleMedium, color = Pk.Ink)
                        Text(s.hint, style = MaterialTheme.typography.bodyMedium, color = Pk.InkSoft)
                    }
                    Icon(PkIcons.Next, null, tint = Pk.Ink, modifier = Modifier.size(18.dp))
                }
            }
            Gap(16.dp)
        }
    }
}

@Composable
private fun ProfileCard(vm: AppViewModel) {
    val activity = LocalContext.current as FragmentActivity
    val p = vm.profile
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Pk.Ink)
            .clickable { if (vm.hasSavedProfile && p == null) vm.unlockProfile(activity) else vm.open(Screen.PROFILE) }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(PkIcons.Shield, null, tint = Pk.Green, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("My details", style = MaterialTheme.typography.titleMedium, color = androidx.compose.ui.graphics.Color.White)
            Text(
                when {
                    p != null -> "${p.name} · A/c ${AccountCheck.mask(p.account)} · unlocked"
                    vm.hasSavedProfile -> "Locked · tap to unlock with fingerprint or screen lock"
                    else -> "Save your name and account number, encrypted, so every slip is checked against them"
                },
                style = MaterialTheme.typography.bodyMedium, color = androidx.compose.ui.graphics.Color(0xFFB9C2D6),
            )
        }
        Icon(PkIcons.Next, null, tint = androidx.compose.ui.graphics.Color.White)
    }
    vm.profileMessage?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Pk.InkSoft, modifier = Modifier.padding(top = 6.dp)) }
}

@Composable
fun ProfileScreen(vm: AppViewModel) {
    val activity = LocalContext.current as FragmentActivity
    var name by rememberSaveable { mutableStateOf(vm.profile?.name.orEmpty()) }
    var account by rememberSaveable { mutableStateOf(vm.profile?.account.orEmpty()) }
    var show by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().background(Pk.Mist).statusBarsPadding().navigationBarsPadding().imePadding()
            .verticalScroll(rememberScrollState()),
    ) {
        TopBar("My details", "Encrypted on this phone", onBack = { vm.back() })
        Column(Modifier.padding(horizontal = 20.dp)) {
            Text(
                "Pakka uses these only to check slips. They are encrypted with a key in this phone's secure hardware, " +
                    "open only after your fingerprint or screen lock, are never backed up, and can't leave the phone: Pakka has no internet permission.",
                style = MaterialTheme.typography.bodyMedium, color = Pk.InkSoft,
            )
            Gap(16.dp)
            if (!vm.canSecureProfile) {
                Text("Set a screen lock on this phone first. Without one, Pakka can't protect your account number.",
                    color = Pk.Red, style = MaterialTheme.typography.bodyLarge)
                Gap(12.dp)
            }
            OutlinedTextField(
                value = name, onValueChange = { name = it },
                label = { Text("Account holder's name") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            Gap(12.dp)
            OutlinedTextField(
                value = account, onValueChange = { account = it.filter(Char::isDigit).take(18) },
                label = { Text("Account number") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = { TextButton(onClick = { show = !show }) { Text(if (show) "Hide" else "Show") } },
                modifier = Modifier.fillMaxWidth(),
            )
            Gap(18.dp)
            Button(
                onClick = { vm.saveProfile(activity, name, account) },
                enabled = vm.canSecureProfile && name.isNotBlank() && account.length >= 6,
                modifier = Modifier.fillMaxWidth().height(56.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Pk.Green),
            ) { Icon(PkIcons.Shield, null); Spacer(Modifier.width(8.dp)); Text("Save securely") }
            vm.profileMessage?.let { Gap(8.dp); Text(it, color = Pk.Ink, style = MaterialTheme.typography.bodyMedium) }
            if (vm.hasSavedProfile) {
                Gap(8.dp)
                TextButton(onClick = { vm.deleteProfile(); name = ""; account = "" }, modifier = Modifier.fillMaxWidth()) {
                    Text("Delete my details from this phone", color = Pk.Red)
                }
            }
        }
    }
}
