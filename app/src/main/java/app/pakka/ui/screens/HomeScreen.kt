package app.pakka.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import app.pakka.ui.PkIcons
import app.pakka.ui.theme.Pk

data class Sample(val asset: String, val label: String, val hint: String)

val SAMPLES = listOf(
    Sample("samples/cheque_ok.jpg", "Correct cheque", "everything in order"),
    Sample("samples/cheque_mismatch.jpg", "Words ≠ figures", "47,850 vs 47,580"),
    Sample("samples/cheque_stale_unsigned.jpg", "Stale & unsigned", "4 months old, no signature"),
)

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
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
        Modifier.fillMaxSize()
            .background(Pk.Mist)
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        // Long-press the logo for the developer evaluation screen.
        Row(Modifier.combinedClickable(onClick = {}, onLongClick = onEval), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Pk.Ink), contentAlignment = Alignment.Center) {
                Icon(PkIcons.Check, null, tint = Pk.Green, modifier = Modifier.size(26.dp))
            }
            Spacer(Modifier.width(10.dp))
            Text("Pakka", style = MaterialTheme.typography.headlineLarge, color = Pk.Ink)
        }
        Gap(18.dp)
        Text("Paper pe galti,\nbank se pehle pakdo.", style = MaterialTheme.typography.displayLarge, color = Pk.Ink)
        Gap(8.dp)
        Text(
            "Fill cheques right the first time, and catch the mistakes banks reject before you hand them over.",
            style = MaterialTheme.typography.bodyLarge, color = Pk.InkSoft,
        )
        Gap(14.dp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("Runs on this phone", PkIcons.Shield, fg = Pk.Green)
            Pill("Works offline")
            Pill("हिंदी + English")
        }
        Gap(22.dp)

        ActionCard(
            dark = true,
            icon = PkIcons.Mic,
            title = "चेक भरें · Fill a cheque",
            body = "Say the amount in Hindi. Pakka shows exactly what to write in each box on the real paper.",
            onClick = onGuide,
        )
        Gap(12.dp)
        ActionCard(
            dark = false,
            icon = PkIcons.Scan,
            title = "चेक जाँचें · Check a cheque",
            body = "Scan a filled cheque. Pakka reads the handwriting and applies the bank's own rejection rules.",
            onClick = onScan,
            secondaryLabel = "Use in-app camera instead",
            onSecondary = onCamera,
        )
        Gap(12.dp)
        ActionCard(
            dark = false,
            icon = PkIcons.Edit,
            title = "पर्ची · Deposit & withdrawal slips",
            body = "Fill bank slips by voice, and check the account number against your details, kept encrypted on this phone.",
            onClick = onSlips,
        )

        Gap(24.dp)
        Text("Try a sample cheque", style = MaterialTheme.typography.titleMedium, color = Pk.Ink)
        Text("Printed specimens bundled with the app, run through the same pipeline.", style = MaterialTheme.typography.bodyMedium, color = Pk.InkSoft)
        Gap(10.dp)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SAMPLES.forEach { s ->
                Row(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Pk.Card)
                        .border(1.dp, Pk.Line, RoundedCornerShape(14.dp))
                        .clickable { onSample(s) }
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
        }

        Gap(24.dp)
        Text("What Pakka checks", style = MaterialTheme.typography.titleMedium, color = Pk.Ink)
        Gap(8.dp)
        listOf(
            "Amount in words matches figures (RBI return reason)",
            "Date present and not older than 3 months",
            "Payee filled in, so no one else can write a name",
            "Signature present (presence only, never authenticity)",
            "In Fill mode: the paper matches what you said",
            "Slips: every account digit, the amount, today's date, PAN above ₹50,000 cash",
        ).forEach {
            Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
                Icon(PkIcons.Check, null, tint = Pk.Green, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(it, style = MaterialTheme.typography.bodyMedium, color = Pk.Ink)
            }
        }
        Gap(20.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Pill("Assisted mode · BC agents", PkIcons.Shield, modifier = Modifier.clickable(onClick = onAssisted))
            Pill("On-device AI lab", modifier = Modifier.clickable(onClick = onEval))
        }
        Gap(16.dp)
        Text(
            "Corrections aren't accepted on CTS cheques except the date, so a mistake costs a fresh leaf. Pakka exists to catch it first.",
            style = MaterialTheme.typography.bodyMedium, color = Pk.InkSoft,
        )
        Gap(16.dp)
    }
}

@Composable
private fun ActionCard(
    dark: Boolean,
    icon: ImageVector,
    title: String,
    body: String,
    onClick: () -> Unit,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
) {
    val bg = if (dark) Pk.Ink else Pk.Card
    val fg = if (dark) Color.White else Pk.Ink
    val sub = if (dark) Color(0xFFB9C2D6) else Pk.InkSoft
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(bg)
            .border(1.dp, if (dark) bg else Pk.Line, RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .padding(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(if (dark) Pk.Green else Pk.Ink),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(26.dp)) }
            Spacer(Modifier.width(14.dp))
            Text(title, style = MaterialTheme.typography.titleLarge, color = fg, modifier = Modifier.weight(1f))
            Icon(PkIcons.Next, null, tint = fg)
        }
        Gap(10.dp)
        Text(body, style = MaterialTheme.typography.bodyLarge, color = sub)
        if (secondaryLabel != null && onSecondary != null) {
            Gap(10.dp)
            Text(
                secondaryLabel,
                style = MaterialTheme.typography.labelLarge,
                color = Pk.Blue,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onSecondary).padding(vertical = 6.dp),
            )
        }
    }
}
