package app.pakka.agent

import android.content.Context
import android.graphics.Bitmap
import app.pakka.core.amount.EnglishAmountParser
import app.pakka.core.cheque.ChequeRules
import app.pakka.core.cheque.Expected
import app.pakka.core.cheque.Severity
import app.pakka.core.cheque.Verdict
import app.pakka.vision.ChequeReader
import app.pakka.vision.ImageSource
import java.time.LocalDate

/**
 * The Check agent: perceive -> read -> parse -> apply bank rules -> explain.
 *
 * Each stage is a traced step with the engine that ran it. The language of the explanation is
 * produced by templates attached to deterministic rules, so Pakka never "hallucinates" a verdict.
 */
class CheckAgent(private val context: Context, private val reader: ChequeReader) {

    data class Result(
        val bitmap: Bitmap,
        val words: List<ChequeReader.Word>,
        val geometry: app.pakka.core.cheque.ChequeGeometry,
        val reading: app.pakka.core.cheque.ChequeReading,
        val verdict: Verdict,
        val steps: List<TraceStep>,
        val totalMillis: Long,
        val vitalsBefore: Vitals,
        val vitalsAfter: Vitals,
        val sourceLabel: String,
        val summaryHi: String,
        val summaryEn: String,
    ) {
        /** Network bytes this app used during the check; null if the OS doesn't report it. */
        val networkBytes: Long? get() =
            if (vitalsBefore.appNetworkBytes != null && vitalsAfter.appNetworkBytes != null)
                vitalsAfter.appNetworkBytes - vitalsBefore.appNetworkBytes else null
    }

    suspend fun run(source: ImageSource, expected: Expected?, tracer: Tracer, today: LocalDate = LocalDate.now()): Result {
        val before = Vitals.read(context)

        val image = tracer.step("Capture cheque image", sourceTool(source), { "${it.width}×${it.height}px" }) {
            source.load(context)
        }
        val read = reader.read(image, tracer)

        tracer.step("Parse amount in words", "Fuzzy Indian-numbering parser", { r ->
            when {
                r.value == null -> "no amount found"
                r.isClean -> "₹${r.value}"
                else -> "₹${r.value} (corrected ${r.correctedTokens}, unknown ${r.unknownTokens.size})"
            }
        }) { EnglishAmountParser.parse(read.reading.wordsText) }

        val verdict = tracer.step("Apply bank rules", "RBI/CTS rule engine (deterministic)", { v ->
            "${v.errors.size} errors · ${v.warnings.size} warnings"
        }) { ChequeRules.evaluate(read.reading, today, expected) }

        val (hi, en) = tracer.step("Explain in Hindi", "Rule templates → Android TTS", { "${it.first.length} chars" }) {
            summarise(verdict)
        }

        return Result(
            bitmap = read.bitmap,
            words = read.words,
            geometry = read.geometry,
            reading = read.reading,
            verdict = verdict,
            steps = tracer.steps.value,
            totalMillis = tracer.totalMillis,
            vitalsBefore = before,
            vitalsAfter = Vitals.read(context),
            sourceLabel = when (source) {
                is ImageSource.FromAsset -> "Sample: ${source.label}"
                is ImageSource.FromBitmap -> "Camera"
                is ImageSource.FromUri -> "Scanned cheque"
                is ImageSource.FromFile -> "Test set: ${source.file.name}"
            },
            summaryHi = hi,
            summaryEn = en,
        )
    }

    private fun sourceTool(s: ImageSource) = when (s) {
        is ImageSource.FromAsset -> "Bundled sample image"
        is ImageSource.FromBitmap -> "CameraX · in-app frame"
        is ImageSource.FromUri -> "ML Kit Document Scanner · on-device"
        is ImageSource.FromFile -> "Evaluation image (sideloaded)"
    }

    private fun summarise(v: Verdict): Pair<String, String> {
        val errors = v.errors
        val warnings = v.warnings
        return when {
            errors.isEmpty() && warnings.isEmpty() ->
                "चेक पक्का है। जमा करने के लिए तैयार है।" to "The cheque is pakka. Ready to deposit."
            errors.isNotEmpty() -> {
                val first = errors.first()
                val n = errors.size
                "$n गड़बड़ी मिली। ${first.hi}" to "$n problem${if (n > 1) "s" else ""} found. ${first.en}"
            }
            else -> {
                val first = warnings.first()
                "एक बार जाँच लें। ${first.hi}" to "Please double-check. ${first.en}"
            }
        }
    }

    companion object {
        fun worst(v: Verdict): Severity = v.findings.minByOrNull { it.severity.ordinal }?.severity ?: Severity.PASS
    }
}
