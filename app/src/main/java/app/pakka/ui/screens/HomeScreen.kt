package app.pakka.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.pakka.core.amount.IndianAmountWords
import app.pakka.core.cheque.DocKind
import app.pakka.core.cheque.Field
import app.pakka.ui.AppLang
import app.pakka.ui.Lang
import app.pakka.ui.PkIcons
import app.pakka.ui.t
import app.pakka.ui.theme.Pk
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class Sample(val asset: String, private val labelHi: String, private val labelEn: String, private val hintHi: String, private val hintEn: String) {
    val label get() = t(labelHi, labelEn)
    val hint get() = t(hintHi, hintEn)
}

val SAMPLES = listOf(
    Sample("samples/cheque_ok.jpg", "सही चेक", "Correct cheque", "सब ठीक है", "Everything in order"),
    Sample("samples/cheque_mismatch.jpg", "शब्द ≠ अंक", "Words ≠ figures", "47,850 और 47,580", "47,850 vs 47,580"),
    Sample("samples/cheque_stale_unsigned.jpg", "पुराना, बिना साइन", "Stale & unsigned", "पुरानी तारीख, हस्ताक्षर नहीं", "Old date, no signature"),
)

private const val HERO_AMOUNT = 47_850L

/** What each field is checked for, in the order it appears on the paper. */
private fun checks() = listOf(
    t("तारीख", "Date") to t("भरी हो, और 3 महीने से पुरानी न हो", "Filled in, and not over 3 months old"),
    t("नाम", "Pay") to t("ख़ाली न छोड़ा हो", "Not left blank"),
    t("रकम", "Amount") to t("शब्द और अंक एक ही रकम बताएँ", "Words and figures say the same"),
    t("हस्ताक्षर", "Signature") to t("किया गया हो। असली है या नहीं, यह पक्का नहीं बता सकता", "Present. Pakka can't tell if it's genuine"),
    t("पर्ची", "Slips") to t("खाते के अंक, आज की तारीख, ₹50,000 से ज़्यादा नक़द पर PAN", "Account digits, today's date, PAN above ₹50,000 cash"),
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    onGuide: () -> Unit,
    onScan: () -> Unit,
    onCamera: () -> Unit,
    onSample: (Sample) -> Unit,
    onEval: () -> Unit = {},
    onSlips: () -> Unit = {},
    onAssisted: () -> Unit = {},
) {
    Column(
        Modifier.fillMaxSize().background(Pk.Ground).statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(horizontal = 20.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
                // Long-press the name for the developer evaluation screen.
                Text("Pakka", Modifier.combinedClickable(onClick = {}, onLongClick = onEval).weight(1f),
                    style = MaterialTheme.typography.headlineMedium, color = Pk.Brand)
                LangSwitch()
            }
            Gap(12.dp)
            HeroLeaf()
            Gap(22.dp)
            Text(t("काग़ज़ पर ग़लती,\nबैंक से पहले पकड़ें।", "Catch the mistake\nbefore the bank does."),
                style = MaterialTheme.typography.displayLarge, color = Pk.Ink)
            Gap(8.dp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(PkIcons.Shield, null, tint = Pk.InkSoft, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(t("इंटरनेट के बिना, इसी फ़ोन पर चलता है", "Works offline, on this phone"),
                    style = MaterialTheme.typography.bodyMedium, color = Pk.InkSoft)
            }
            Gap(20.dp)
            ActionRow(t("चेक जाँचें", "Check a cheque"), t("अपना, या किसी से मिला चेक", "Yours, or one you received"), PkIcons.Scan, primary = true, onClick = onScan)
            QuietButton(t("ऐप के कैमरे से जाँचें", "Use in-app camera instead"), onCamera, icon = PkIcons.Camera)
            Gap(6.dp)
            ActionRow(t("चेक भरें", "Fill a cheque"), t("बोलकर, एक-एक क़दम", "Step by step, by voice"), PkIcons.Mic, primary = false, onClick = onGuide)
            Gap(10.dp)
            ActionRow(t("बैंक पर्ची", "Bank slips"), t("जमा और निकासी की पर्ची", "Deposit & withdrawal slips"), PkIcons.Edit, primary = false, onClick = onSlips)

            SectionTitle(t("नमूना चेक आज़माएँ", "Try a sample cheque"))
        }
        Row(
            Modifier.widthIn(max = 600.dp).fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) { SAMPLES.forEach { s -> SampleTile(s, DocKind.CHEQUE.aspect) { onSample(s) } } }

        Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(horizontal = 20.dp)) {
            SectionTitle(t("क्या-क्या जाँचा जाता है", "What gets checked"))
            Group {
                checks().forEachIndexed { i, (field, rule) ->
                    if (i > 0) GroupDivider()
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 13.dp)) {
                        Text(field, Modifier.width(92.dp), style = MaterialTheme.typography.labelLarge, color = Pk.Brand)
                        Text(rule, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = Pk.Ink)
                    }
                }
            }
            Gap(12.dp)
            Text(
                t("बैंक चेक पर काट-छाँट नहीं मानते, सिर्फ़ तारीख़ को छोड़कर। एक ग़लती, और नया पन्ना लगता है।",
                    "Banks don't accept corrections on a cheque, except to the date. One mistake costs a fresh leaf."),
                style = MaterialTheme.typography.bodyMedium, color = Pk.InkSoft,
            )
            Gap(16.dp)
            SafetyNote()

            SectionTitle(t("और", "More"))
            Group {
                GroupRow(t("सहायक मोड", "Assisted mode"), t("बैंक मित्र और एजेंट के लिए, जो कई लोगों की मदद करते हैं", "For bank agents who serve many customers"), onAssisted)
                GroupDivider()
                GroupRow(t("AI लैब (तकनीकी)", "On-device AI lab"), t("रफ़्तार और सटीकता के टेस्ट, अंग्रेज़ी में", "Engines, speed and accuracy tests"), onEval)
            }
            Gap(12.dp)
            Text(t("पक्का की आवाज़ कंप्यूटर से बनी है।", "Pakka's voice is computer-generated."), style = MaterialTheme.typography.bodyMedium, color = Pk.InkSoft)
            Gap(28.dp)
        }
    }
}

/** The trick behind most "helper" fraud at the bank: a signature on paper that is still blank. */
@Composable
private fun SafetyNote() {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Pk.Card).padding(16.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(PkIcons.Shield, null, tint = Pk.Brand, modifier = Modifier.padding(top = 2.dp).size(22.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(t("कभी भी खाली चेक या पर्ची पर साइन न करें, चाहे कोई भी कहे।", "Never sign a blank cheque or slip, whoever asks."),
                style = MaterialTheme.typography.titleMedium, color = Pk.Ink)
            Text(t("पक्का आपको ख़ुद भरने में मदद करता है।", "Pakka helps you fill it yourself."),
                style = MaterialTheme.typography.bodyMedium, color = Pk.InkSoft)
        }
    }
}

/** हिंदी | English. The only place both languages sit side by side, so either reader can find it. */
@Composable
private fun LangSwitch() {
    val context = LocalContext.current
    Row(Modifier.clip(RoundedCornerShape(50)).border(1.dp, Pk.Line, RoundedCornerShape(50)).background(Pk.Card)) {
        listOf(Lang.HI to "हिंदी", Lang.EN to "English").forEach { (lang, name) ->
            val on = AppLang.current == lang
            Text(
                name,
                Modifier.clip(RoundedCornerShape(50)).background(if (on) Pk.Brand else Color.Transparent)
                    .clickable { AppLang.set(context, lang) }.heightIn(min = 40.dp).padding(horizontal = 16.dp, vertical = 9.dp),
                style = MaterialTheme.typography.labelLarge, color = if (on) Color.White else Pk.Ink,
            )
        }
    }
}

/** A cheque that fills itself in, in the order Pakka will ask. */
@Composable
private fun HeroLeaf() {
    val written = remember {
        mapOf(
            Field.DATE to LocalDate.now().format(DateTimeFormatter.ofPattern("ddMMyyyy")),
            Field.PAYEE to "Ramesh Traders",
            Field.WORDS to IndianAmountWords.forCheque(HERO_AMOUNT).removePrefix("Rupees "),
            Field.FIGURES to "${IndianAmountWords.groupIndian(HERO_AMOUNT)}/-",
        )
    }
    LiveLeaf(DocKind.CHEQUE, written, signed = true, staggerMillis = 260)
}

@Composable
private fun ActionRow(hi: String, en: String, icon: ImageVector, primary: Boolean, onClick: () -> Unit) {
    val fg = if (primary) Color.White else Pk.Ink
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (primary) Pk.Brand else Pk.Card)
            .clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = if (primary) 16.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (primary) Color.White else Pk.Brand, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(hi, style = if (primary) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge, color = fg)
            Text(en, style = MaterialTheme.typography.bodyMedium, color = if (primary) Pk.OnBrandSoft else Pk.InkSoft)
        }
        Icon(PkIcons.Chevron, null, tint = if (primary) Pk.OnBrandSoft else Pk.InkSoft)
    }
}

/** The specimen itself, small, so people can see what they are about to check. */
@Composable
fun SampleTile(s: Sample, aspect: Float, onClick: () -> Unit) {
    val context = LocalContext.current
    val thumb by produceState<ImageBitmap?>(null, s.asset) {
        value = withContext(Dispatchers.IO) {
            val half = BitmapFactory.Options().apply { inSampleSize = 4 }
            runCatching { context.assets.open(s.asset).use { BitmapFactory.decodeStream(it, null, half) } }.getOrNull()?.asImageBitmap()
        }
    }
    val shape = RoundedCornerShape(10.dp)
    Column(Modifier.width(216.dp).clip(shape).clickable(onClick = onClick)) {
        Row(Modifier.fillMaxWidth().aspectRatio(aspect).clip(shape).background(Pk.Leaf).border(1.dp, Pk.Line, shape)) {
            thumb?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        }
        Gap(8.dp)
        Text(s.label, style = MaterialTheme.typography.titleMedium, color = Pk.Ink)
        Text(s.hint, style = MaterialTheme.typography.bodyMedium, color = Pk.InkSoft)
        Gap(4.dp)
    }
}
