package app.pakka.eval

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.SystemClock
import app.pakka.agent.Vitals
import app.pakka.core.cheque.ChequeLayout
import app.pakka.core.cheque.Field
import app.pakka.llm.NpuBackend
import app.pakka.llm.SecondReader
import app.pakka.llm.VlmReader
import app.pakka.vision.ImageSource
import app.pakka.vision.await
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The same task Pakka really does, on every engine this phone has: transcribe the words line of the bundled
 * specimen cheque. ML Kit OCR is in every build, so it always runs; Gemma (GPU, CPU) and the NPU model run
 * when they are installed. Every number is measured on this phone, this run.
 */
class Benchmark(private val context: Context, private val gemma: VlmReader, private val npu: NpuBackend) {

    data class Row(
        val backend: String,
        val loadMs: Long?,
        val runsMs: List<Long>,
        val text: String?,
        val decodeTokPerSec: Double?,
        val ttftMs: Double?,
        val batteryDrop: Int?,
        val tempStartC: Float?,
        val tempEndC: Float?,
        val thermalEnd: String,
        val error: String?,
    ) {
        val medianMs get() = runsMs.sorted().let { if (it.isEmpty()) null else it[it.size / 2] }
    }

    data class Progress(val status: String, val rows: List<Row>, val report: String?)

    suspend fun run(runs: Int = 5, onProgress: (Progress) -> Unit): Progress {
        val crop = withContext(Dispatchers.Default) {
            val b = ImageSource.FromAsset("samples/cheque_ok.jpg", "sample").load(context)
            val r = ChequeLayout.regions.getValue(Field.WORDS)
            Bitmap.createBitmap(b, (r.left * b.width).toInt(), (r.top * b.height).toInt(),
                ((r.right - r.left) * b.width).toInt(), ((r.bottom - r.top) * b.height).toInt())
        }
        val rows = mutableListOf<Row>()
        val plan = buildList {
            if (gemma.isInstalled()) { add("Gemma 4 E2B · GPU" to VlmReader.Accel.GPU); add("Gemma 4 E2B · CPU" to VlmReader.Accel.CPU) }
            if (npu.isInstalled()) add("NPU model · GenieX" to null)
        }
        onProgress(Progress("ML Kit OCR: running…", rows.toList(), null))
        rows += ocrRow(crop, runs)
        for ((label, accel) in plan) {
            onProgress(Progress("Loading $label…", rows.toList(), null))
            val before = Vitals.read(context)
            val t0 = SystemClock.elapsedRealtime()
            val reader: SecondReader
            val loadedOk = if (accel != null) {
                gemma.close(); gemma.preferred = accel; reader = gemma
                gemma.load(accel)?.takeIf { it.accel == accel } != null
            } else {
                reader = npu
                npu.ensureLoaded() != null
            }
            val loadMs = SystemClock.elapsedRealtime() - t0
            if (!loadedOk) {
                rows += Row(label, null, emptyList(), null, null, null, null, before.batteryTempC, null, before.thermal,
                    reader.loadError ?: "fell back to another accelerator")
                continue
            }
            val times = mutableListOf<Long>()
            var last: app.pakka.llm.Transcription? = null
            var error: String? = null
            reader.transcribe(crop)   // warm-up, not counted
            for (i in 1..runs) {
                onProgress(Progress("$label: run $i of $runs", rows.toList(), null))
                val t = runCatching { reader.transcribe(crop) }.onFailure { error = it.message }.getOrNull() ?: break
                times += t.millis; last = t
            }
            val after = Vitals.read(context)
            rows += Row(label, loadMs, times, last?.text, last?.decodeTokensPerSec, last?.timeToFirstTokenMs,
                if (before.batteryPct != null && after.batteryPct != null) before.batteryPct - after.batteryPct else null,
                before.batteryTempC, after.batteryTempC, after.thermal, error)
        }
        gemma.close(); gemma.preferred = VlmReader.Accel.GPU
        val report = report(rows, runs)
        withContext(Dispatchers.IO) { context.getExternalFilesDir("eval")?.resolve("benchmark.md")?.writeText(report) }
        val status = if (plan.isEmpty()) "Done. No AI model is installed, so only the OCR ran; see docs/MODELS.md to add Gemma." else "Done"
        return Progress(status, rows, report).also(onProgress)
    }

    /** ML Kit text recognition, bundled in the APK: the reader every check uses. Its first run includes loading. */
    private suspend fun ocrRow(crop: Bitmap, runs: Int): Row {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val before = Vitals.read(context)
            val t0 = SystemClock.elapsedRealtime()
            recognizer.process(InputImage.fromBitmap(crop, 0)).await()
            val loadMs = SystemClock.elapsedRealtime() - t0
            val times = mutableListOf<Long>()
            var text = ""
            repeat(runs) {
                val t = SystemClock.elapsedRealtime()
                text = recognizer.process(InputImage.fromBitmap(crop, 0)).await().text.replace('\n', ' ').trim()
                times += SystemClock.elapsedRealtime() - t
            }
            val after = Vitals.read(context)
            return Row("ML Kit OCR · CPU", loadMs, times, text, null, null,
                if (before.batteryPct != null && after.batteryPct != null) before.batteryPct - after.batteryPct else null,
                before.batteryTempC, after.batteryTempC, after.thermal, null)
        } catch (e: Exception) {
            return Row("ML Kit OCR · CPU", null, emptyList(), null, null, null, null, null, null, "-", e.message ?: "failed")
        } finally {
            recognizer.close()
        }
    }

    private fun report(rows: List<Row>, runs: Int) = buildString {
        appendLine("# On-device benchmark: transcribe the words line of the specimen cheque")
        appendLine()
        appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} · ${Build.SOC_MODEL} · Android ${Build.VERSION.RELEASE}  ")
        appendLine("Runs per backend: $runs (after one warm-up)")
        appendLine()
        appendLine("| Backend | Load ms | Median ms | Decode tok/s | TTFT ms | Battery drop % | Temp °C start→end | Thermal | Read |")
        appendLine("|---|---|---|---|---|---|---|---|---|")
        rows.forEach { r ->
            fun f(v: Any?) = v?.toString() ?: "–"
            appendLine("| ${r.backend} | ${f(r.loadMs)} | ${f(r.medianMs)} | ${r.decodeTokPerSec?.let { "%.1f".format(it) } ?: "–"} | " +
                "${r.ttftMs?.let { "%.0f".format(it) } ?: "–"} | ${f(r.batteryDrop)} | ${f(r.tempStartC)}→${f(r.tempEndC)} | ${r.thermalEnd} | " +
                "${r.error?.let { "error: $it" } ?: "\"${r.text}\""} |")
        }
    }
}
