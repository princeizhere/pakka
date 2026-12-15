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
        TopBar("On-device AI lab", "Benchmark · evaluation · engines", onBack = { vm.back() })
        Column(Modifier.padding(20.dp)) {
            EnginesCard(vm)
            Gap(16.dp)
            BenchmarkCard(vm)
            Gap(16.dp)
            Text("Accuracy evaluation", style = MaterialTheme.typography.titleMedium, color = Pk.Ink)
            Gap(4.dp)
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

@Composable
private fun EnginesCard(vm: AppViewModel) {
    SectionCard {
        Column {
            Text("Engines on this phone", style = MaterialTheme.typography.titleMedium, color = Pk.Ink)
            Gap(6.dp)
            Text("OCR: ML Kit Text Recognition v2 · always on", color = Pk.Ink)
            Text("Words, 2nd reader (GPU/CPU): " + (if (vm.vlm.isInstalled()) "Gemma 4 E2B installed" else "not installed"), color = Pk.Ink)
            Text("Words, 2nd reader (NPU): " + when {
                !vm.npu.runtimeIncluded -> "not in this build (snapdragon build has it)"
                vm.npu.isInstalled() -> "model installed"
                else -> "runtime ready, no model"
            }, color = Pk.Ink)
            Text("Folder: ${vm.models.pushDir?.absolutePath ?: "-"}", style = MaterialTheme.typography.bodyMedium, color = Pk.InkSoft)
            if (vm.npu.isInstalled()) {
                Gap(6.dp)
                androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text("Use the NPU reader for checks", color = Pk.Ink, modifier = Modifier.weight(1f))
                    androidx.compose.material3.Switch(checked = vm.useNpu, onCheckedChange = { vm.useNpu = it })
                }
            }
        }
    }
}

@Composable
private fun BenchmarkCard(vm: AppViewModel) {
    val b = vm.benchProgress
    SectionCard {
        Column {
            Text("GPU vs CPU vs NPU", style = MaterialTheme.typography.titleMedium, color = Pk.Ink)
            Text("Reads the words line of the specimen cheque 5 times on each installed engine. Measures latency, speed, battery and temperature.",
                style = MaterialTheme.typography.bodyMedium, color = Pk.InkSoft)
            Gap(10.dp)
            Button(
                onClick = vm::runBenchmark, enabled = !vm.benchRunning,
                modifier = Modifier.fillMaxWidth().height(50.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Pk.Ink),
            ) { Text(if (vm.benchRunning) "Running…" else "Run benchmark") }
            b?.let {
                Gap(8.dp)
                Text(it.status, color = Pk.Ink, style = MaterialTheme.typography.bodyMedium)
                it.rows.forEach { r ->
                    Gap(6.dp)
                    Text(r.backend, style = MaterialTheme.typography.titleMedium, color = Pk.Ink)
                    Text(
                        r.error?.let { e -> "Error: $e" } ?: ("median ${r.medianMs} ms · load ${r.loadMs} ms" +
                            (r.decodeTokPerSec?.let { s -> " · %.1f tok/s".format(s) } ?: "") +
                            " · ${r.tempStartC ?: "?"}→${r.tempEndC ?: "?"}°C · ${r.thermalEnd}"),
                        style = MaterialTheme.typography.bodyMedium, color = Pk.InkSoft,
                    )
                }
                if (!it.report.isNullOrEmpty()) Text("Saved as eval/benchmark.md", style = MaterialTheme.typography.labelMedium, color = Pk.InkSoft)
            }
        }
    }
}

