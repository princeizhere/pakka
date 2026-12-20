package app.pakka.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.pakka.ui.AppViewModel
import app.pakka.ui.theme.Pk

/** Developer screen: run the real pipeline over the labelled test set and show the report. */
@Composable
fun EvalScreen(vm: AppViewModel) {
    PkPage("On-device AI lab", onBack = { vm.back() }, subtitle = "Engines, speed and accuracy") {
        Engines(vm)
        SectionTitle("Speed", "Reads the same words line 5 times on each installed engine. Records time, battery and temperature.")
        BenchmarkSection(vm)
        SectionTitle("Accuracy", "Checks the bundled samples and any photos you add, then scores each field.")
        AccuracySection(vm)
    }
}

@Composable
private fun Engines(vm: AppViewModel) {
    Group {
        GroupRow("Reads the paper", "ML Kit Text Recognition v2, always on")
        GroupDivider()
        GroupRow("Second reader, GPU or CPU", if (vm.vlm.isInstalled()) "Gemma 4 E2B, installed" else "Gemma 4 E2B, not installed")
        GroupDivider()
        GroupRow(
            "Second reader, NPU",
            when {
                !vm.npu.runtimeIncluded -> "Not in this build (the snapdragon build has it)"
                vm.npu.isInstalled() -> "Installed. Turn on to use it for checks."
                else -> "Runtime ready, model not installed"
            },
            trailing = { if (vm.npu.isInstalled()) Switch(checked = vm.useNpu, onCheckedChange = { vm.useNpu = it }) },
        )
    }
    Gap(10.dp)
    PathText("Models folder: ${vm.models.pushDir?.absolutePath ?: "unavailable"}")
}

@Composable
private fun BenchmarkSection(vm: AppViewModel) {
    SecondaryButton(if (vm.benchRunning) "Running…" else "Run benchmark", vm::runBenchmark, Modifier.fillMaxWidth(), enabled = !vm.benchRunning)
    val b = vm.benchProgress ?: return
    Gap(10.dp)
    Text(b.status, color = Pk.Ink, style = MaterialTheme.typography.bodyMedium)
    if (b.rows.isNotEmpty()) {
        Gap(10.dp)
        Group {
            b.rows.forEachIndexed { i, r ->
                if (i > 0) GroupDivider()
                GroupRow(
                    r.backend,
                    r.error?.let { e -> "Error: $e" } ?: ("median ${r.medianMs} ms, ${if (r.backend.startsWith("ML Kit")) "first run" else "load"} ${r.loadMs} ms" +
                        (r.decodeTokPerSec?.let { s -> ", %.1f tok/s".format(s) } ?: "") +
                        "\n${r.tempStartC ?: "?"} to ${r.tempEndC ?: "?"}°C, ${r.thermalEnd}"),
                )
            }
        }
    }
    if (!b.report.isNullOrEmpty()) PathText("Saved as eval/benchmark.md", Modifier.padding(top = 8.dp))
}

@Composable
private fun AccuracySection(vm: AppViewModel) {
    val p = vm.evalProgress
    val report = p?.report
    if (p == null || report != null) {
        SecondaryButton(if (p == null) "Run evaluation" else "Run again", vm::runEval, Modifier.fillMaxWidth())
    } else {
        Text("Checking ${p.done + 1} of ${p.total}: ${p.current}", style = MaterialTheme.typography.bodyMedium, color = Pk.Ink)
        Gap(8.dp)
        LinearProgressIndicator(
            progress = { if (p.total == 0) 0f else p.done / p.total.toFloat() },
            modifier = Modifier.fillMaxWidth(), color = Pk.Brand, trackColor = Pk.Line,
        )
    }
    Gap(10.dp)
    PathText("Photos folder: ${vm.evalDir ?: "unavailable"}")
    if (report != null) {
        Gap(12.dp)
        Group { Column(Modifier.horizontalScroll(rememberScrollState()).padding(16.dp)) { PathText(report) } }
        PathText("Saved as report.md in the folder above", Modifier.padding(top = 8.dp))
    }
}
