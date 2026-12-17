package app.pakka.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import app.pakka.core.cheque.DocKind
import app.pakka.core.cheque.Field
import app.pakka.core.slip.AccountCheck
import app.pakka.ui.AppViewModel
import app.pakka.ui.PkIcons
import app.pakka.ui.Screen
import app.pakka.ui.theme.Pk

val SLIP_SAMPLES = listOf(
    Sample("samples/deposit_ok.jpg", "Deposit slip", "₹60,000 cash, needs PAN") to DocKind.DEPOSIT_SLIP,
    Sample("samples/withdrawal_wrong_digit.jpg", "Withdrawal slip", "Two account digits swapped") to DocKind.WITHDRAWAL_SLIP,
)

@Composable
fun SlipsScreen(vm: AppViewModel, onScan: () -> Unit, onSample: (Sample, DocKind) -> Unit) {
    PkPage("Bank slips", onBack = { vm.back() }) {
        ProfileRow(vm)
        listOf(DocKind.DEPOSIT_SLIP, DocKind.WITHDRAWAL_SLIP).forEach { kind ->
            SectionTitle(kind.hi, kind.en)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryButton("Fill", { vm.startGuide(kind) }, Modifier.weight(1f), PkIcons.Mic)
                SecondaryButton("Check", { vm.openCameraCheck(kind) }, Modifier.weight(1f), PkIcons.Camera)
            }
            QuietButton("Scan with document scanner", { vm.setKind(kind); onScan() }, icon = PkIcons.Scan)
        }
        SectionTitle("Try a sample slip", "Pakka's own test design. Real slips differ by bank.")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            SLIP_SAMPLES.forEach { (s, kind) -> SampleTile(s, kind.aspect) { onSample(s, kind) } }
        }
        Gap(8.dp)
        Text("Save account 30124567890 in My details to see the swapped digits caught.", style = MaterialTheme.typography.bodyMedium, color = Pk.InkSoft)
    }
}

@Composable
private fun ProfileRow(vm: AppViewModel) {
    val activity = LocalContext.current as FragmentActivity
    val p = vm.profile
    Group {
        GroupRow(
            title = "My details",
            supporting = when {
                p != null -> "${p.name}, account ${AccountCheck.mask(p.account)}"
                vm.hasSavedProfile -> "Locked. Tap to unlock."
                else -> "Save your account number, and every slip is checked against it"
            },
            onClick = { if (vm.hasSavedProfile && p == null) vm.unlockProfile(activity) else vm.open(Screen.PROFILE) },
            leading = PkIcons.Shield,
        )
    }
    vm.profileMessage?.let { Text(it, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium, color = Pk.InkSoft) }
}

@Composable
fun ProfileScreen(vm: AppViewModel) {
    val activity = LocalContext.current as FragmentActivity
    var name by rememberSaveable { mutableStateOf(vm.profile?.name.orEmpty()) }
    var account by rememberSaveable { mutableStateOf(vm.profile?.account.orEmpty()) }
    var show by rememberSaveable { mutableStateOf(false) }
    PkPage(
        title = "My details",
        onBack = { vm.back() },
        bottom = {
            PrimaryButton(
                "Save securely", { vm.saveProfile(activity, name, account) }, Modifier.fillMaxWidth(), PkIcons.Shield,
                enabled = vm.canSecureProfile && name.isNotBlank() && account.length >= 6,
            )
        },
    ) {
        LiveLeaf(DocKind.DEPOSIT_SLIP, mapOf(Field.NAME to name, Field.ACCOUNT to if (show) account else ""))
        Gap(22.dp)
        if (!vm.canSecureProfile) {
            Text("Set a screen lock on this phone first. Without one, Pakka can't protect your account number.",
                color = Pk.Red, style = MaterialTheme.typography.bodyLarge)
            Gap(16.dp)
        }
        PkField(name, { name = it }, "Account holder's name")
        Gap(12.dp)
        PkField(
            account, { account = it.filter(Char::isDigit).take(18) }, "Account number",
            keyboard = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            visual = if (show) VisualTransformation.None else PasswordVisualTransformation(),
            trailing = { QuietButton(if (show) "Hide" else "Show", { show = !show }) },
        )
        vm.profileMessage?.let { Gap(10.dp); Text(it, color = Pk.Ink, style = MaterialTheme.typography.bodyMedium) }
        Gap(20.dp)
        Column {
            Text("Encrypted with a key in this phone's secure hardware, and opened only with your fingerprint or screen lock. " +
                "Pakka uses these only to check slips. It has no internet permission, so they can't leave the phone.",
                style = MaterialTheme.typography.bodyMedium, color = Pk.InkSoft)
        }
        if (vm.hasSavedProfile) {
            Gap(12.dp)
            QuietButton("Delete my details from this phone", { vm.deleteProfile(); name = ""; account = "" }, color = Pk.Red)
        }
    }
}
