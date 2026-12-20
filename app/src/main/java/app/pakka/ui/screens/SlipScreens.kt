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
import app.pakka.ui.label
import app.pakka.ui.t
import app.pakka.ui.theme.Pk

val SLIP_SAMPLES = listOf(
    Sample("samples/deposit_ok.jpg", "जमा पर्ची", "Deposit slip", "₹60,000 नकद, PAN ज़रूरी", "₹60,000 cash, needs PAN") to DocKind.DEPOSIT_SLIP,
    Sample("samples/withdrawal_wrong_digit.jpg", "निकासी पर्ची", "Withdrawal slip", "खाते के दो अंक आपस में बदले", "Two account digits swapped") to DocKind.WITHDRAWAL_SLIP,
)

@Composable
fun SlipsScreen(vm: AppViewModel, onScan: () -> Unit, onSample: (Sample, DocKind) -> Unit) {
    PkPage(t("बैंक पर्ची", "Bank slips"), onBack = { vm.back() }) {
        ProfileRow(vm)
        listOf(DocKind.DEPOSIT_SLIP, DocKind.WITHDRAWAL_SLIP).forEach { kind ->
            SectionTitle(kind.label)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryButton(t("भरें", "Fill"), { vm.startGuide(kind) }, Modifier.weight(1f), PkIcons.Mic)
                SecondaryButton(t("जाँचें", "Check"), { vm.openCameraCheck(kind) }, Modifier.weight(1f), PkIcons.Camera)
            }
            QuietButton(t("डॉक्यूमेंट स्कैनर से स्कैन करें", "Scan with document scanner"), { vm.setKind(kind); onScan() }, icon = PkIcons.Scan)
        }
        SectionTitle(t("नमूना पर्ची आज़माएँ", "Try a sample slip"), t("यह पक्का का अपना नमूना है। असली पर्ची हर बैंक की अलग होती है।", "Pakka's own test design. Real slips differ by bank."))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            SLIP_SAMPLES.forEach { (s, kind) -> SampleTile(s, kind.aspect) { onSample(s, kind) } }
        }
        Gap(8.dp)
        Text(t("\"मेरी जानकारी\" में खाता 30124567890 सेव करें, फिर देखें कि बदले हुए अंक कैसे पकड़े जाते हैं।", "Save account 30124567890 in My details to see the swapped digits caught."), style = MaterialTheme.typography.bodyMedium, color = Pk.InkSoft)
    }
}

@Composable
private fun ProfileRow(vm: AppViewModel) {
    val activity = LocalContext.current as FragmentActivity
    val p = vm.profile
    Group {
        GroupRow(
            title = t("मेरी जानकारी", "My details"),
            supporting = when {
                p != null -> t("${p.name}, खाता ${AccountCheck.mask(p.account)}", "${p.name}, account ${AccountCheck.mask(p.account)}")
                vm.hasSavedProfile -> t("ताले में है। खोलने के लिए छुएँ।", "Locked. Tap to unlock.")
                else -> t("अपना खाता नंबर सेव करें, फिर हर पर्ची उससे मिलाकर जाँची जाएगी", "Save your account number, and every slip is checked against it")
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
        title = t("मेरी जानकारी", "My details"),
        onBack = { vm.back() },
        bottom = {
            PrimaryButton(
                t("सुरक्षित सेव करें", "Save securely"), { vm.saveProfile(activity, name, account) }, Modifier.fillMaxWidth(), PkIcons.Shield,
                enabled = vm.canSecureProfile && name.isNotBlank() && account.length >= 6,
            )
        },
    ) {
        LiveLeaf(DocKind.DEPOSIT_SLIP, mapOf(Field.NAME to name, Field.ACCOUNT to if (show) account else ""))
        Gap(22.dp)
        if (!vm.canSecureProfile) {
            Text(t("पहले इस फ़ोन पर स्क्रीन लॉक लगाएँ। उसके बिना पक्का आपका खाता नंबर सुरक्षित नहीं रख सकता।", "Set a screen lock on this phone first. Without one, Pakka can't protect your account number."),
                color = Pk.Red, style = MaterialTheme.typography.bodyLarge)
            Gap(16.dp)
        }
        PkField(name, { name = it }, t("खाताधारक का नाम", "Account holder's name"))
        Gap(12.dp)
        PkField(
            account, { account = it.filter(Char::isDigit).take(18) }, t("खाता संख्या", "Account number"),
            keyboard = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            visual = if (show) VisualTransformation.None else PasswordVisualTransformation(),
            trailing = { QuietButton(if (show) t("छिपाएँ", "Hide") else t("दिखाएँ", "Show"), { show = !show }) },
        )
        vm.profileMessage?.let { Gap(10.dp); Text(it, color = Pk.Ink, style = MaterialTheme.typography.bodyMedium) }
        Gap(20.dp)
        Column {
            Text(t("यह जानकारी फ़ोन के सुरक्षित हार्डवेयर की चाबी से ताले में रहती है, और सिर्फ़ आपके फ़िंगरप्रिंट या स्क्रीन लॉक से खुलती है। " +
                "पक्का इसे सिर्फ़ पर्ची जाँचने में इस्तेमाल करता है। इसके पास इंटरनेट की अनुमति ही नहीं है, इसलिए यह फ़ोन से बाहर नहीं जा सकती।",
                "Encrypted with a key in this phone's secure hardware, and opened only with your fingerprint or screen lock. " +
                "Pakka uses these only to check slips. It has no internet permission, so they can't leave the phone."),
                style = MaterialTheme.typography.bodyMedium, color = Pk.InkSoft)
        }
        if (vm.hasSavedProfile) {
            Gap(12.dp)
            QuietButton(t("मेरी जानकारी इस फ़ोन से हटाएँ", "Delete my details from this phone"), { vm.deleteProfile(); name = ""; account = "" }, color = Pk.Red)
        }
    }
}
