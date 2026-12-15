package app.pakka.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pakka.ui.AppViewModel
import app.pakka.ui.theme.Pk

/** Developer screen: run the real pipeline over the labelled test set and show the report. */
@Composable
fun EvalScreen(vm: AppViewModel) {
    val p = vm.evalProgress
    Column(
        Modifier.fillMaxSize().background(Pk.Mist).statusBarsPadding().navigationBarsPadding()
            .verticalScroll(rememberScrollState()),
    ) {
        TopBar("Evaluation", "Bundled samples + eval/truth.csv", onBack = { vm.back() })
        Column(Modifier.padding(20.dp)) {
            Text(
                "Folder: ${vm.evalDir ?: "unavailable"}",
                style = MaterialTheme.typography.bodyMedium, color = Pk.InkSoft,
            )
            Gap()
            if (p == null || p.report != null) {
                Button(
                    onClick = vm::runEval,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Pk.Ink),
                ) { Text(if (p == null) "Run evaluation" else "Run again") }
            }
            if (p != null && p.report == null) {
                Text("Checking ${p.done + 1} of ${p.total}: ${p.current}", color = Pk.Ink)
                Gap(8.dp)
                LinearProgressIndicator(
                    progress = { if (p.total == 0) 0f else p.done / p.total.toFloat() },
                    modifier = Modifier.fillMaxWidth(), color = Pk.Green, trackColor = Pk.Line,
                )
            }
            p?.report?.let { report ->
                Gap()
                SectionCard {
                    Text(
                        report,
                        Modifier.padding(14.dp).horizontalScroll(rememberScrollState()),
                        fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Pk.Ink,
                    )
                }
                Gap(8.dp)
                Text("Saved as report.md in the folder above (adb pull it).", style = MaterialTheme.typography.bodyMedium, color = Pk.InkSoft)
            }
        }
    }
}
