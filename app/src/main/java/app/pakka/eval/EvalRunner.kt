package app.pakka.eval

import android.content.Context
import android.os.Build
import app.pakka.agent.CheckAgent
import app.pakka.agent.Tracer
import app.pakka.vision.ImageSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Runs the real check pipeline over a labelled test set and writes a Markdown report.
 *
 * Test set = the 3 bundled samples (always) + every image listed in
 * `Android/data/app.pakka/files/eval/truth.csv` (pushed with adb; see docs/EVALUATION.md).
 * The report is written next to it as `report.md`, so `adb pull` gets the numbers.
 */
class EvalRunner(private val context: Context, private val agent: CheckAgent) {

    data class Progress(val done: Int, val total: Int, val current: String?, val scores: List<Score>, val report: String?)

    val dir: File? get() = context.getExternalFilesDir("eval")

    private val bundled = listOf(
        Truth("samples/cheque_ok.jpg", d(15, 12, 2026), "Ramesh Traders", 47850, 47850, true),
        Truth("samples/cheque_mismatch.jpg", d(15, 12, 2026), "Ramesh Traders", 47850, 47580, true),
        Truth("samples/cheque_stale_unsigned.jpg", d(10, 8, 2026), "Sunita Devi", 12000, 12000, false),
    )

    private fun d(day: Int, m: Int, y: Int) = java.time.LocalDate.of(y, m, day)

    suspend fun run(onProgress: (Progress) -> Unit): Progress {
        val user = withContext(Dispatchers.IO) {
            dir?.resolve("truth.csv")?.takeIf { it.exists() }?.readText()?.let(Truth::parseCsv).orEmpty()
        }
        val all = bundled.map { it to ImageSource.FromAsset(it.file, it.file) } +
            user.map { it to ImageSource.FromFile(File(dir, it.file)) }
        val scores = mutableListOf<Score>()
        for ((i, pair) in all.withIndex()) {
            val (truth, src) = pair
            onProgress(Progress(i, all.size, truth.file, scores.toList(), null))
            val tracer = Tracer()
            val r = runCatching { agent.run(src, null, tracer) }.getOrNull()
            scores += if (r == null) {
                Score(truth.file, app.pakka.core.cheque.DocKind.CHEQUE.fields.associateWith { false }, truth.plantedMismatch, false, tracer.totalMillis)
            } else {
                EvalScoring.score(truth, r.reading, r.verdict, r.totalMillis)
            }
        }
        val device = "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} · ${Build.SOC_MODEL}"
        val report = EvalScoring.report(scores, device)
        withContext(Dispatchers.IO) { dir?.resolve("report.md")?.writeText(report) }
        return Progress(all.size, all.size, null, scores, report).also(onProgress)
    }
}
