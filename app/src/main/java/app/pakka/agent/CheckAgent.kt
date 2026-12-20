package app.pakka.agent

import app.pakka.ui.t
import android.content.Context
import android.graphics.Bitmap
import app.pakka.core.amount.WordsFusion
import app.pakka.core.cheque.ChequeReading
import app.pakka.core.cheque.DocKind
import app.pakka.core.cheque.DocumentNotVisibleException
import app.pakka.core.slip.Profile
import app.pakka.core.slip.SlipRules
import app.pakka.core.cheque.Field
import app.pakka.core.cheque.NRect
import app.pakka.llm.SecondReader
import app.pakka.core.cheque.ChequeRules
import app.pakka.core.cheque.Expected
import app.pakka.core.cheque.Severity
import app.pakka.core.cheque.Verdict
import app.pakka.vision.ChequeReader
import app.pakka.vision.ImageSource
import kotlinx.coroutines.CancellationException
import java.time.LocalDate

/**
 * The Check agent: perceive -> read -> parse -> apply bank rules -> explain.
 *
 * Each stage is a traced step with the engine that ran it. The language of the explanation is
 * produced by templates attached to deterministic rules, so Pakka never "hallucinates" a verdict.
 */
class CheckAgent(
    private val context: Context,
    private val reader: ChequeReader,
    /** Which second reader to use right now (GPU/CPU Gemma or the NPU model); null = OCR only. */
    private val secondReader: () -> SecondReader? = { null },
) {

    data class Result(
        val bitmap: Bitmap,
        val words: List<ChequeReader.Word>,
        val geometry: app.pakka.core.cheque.ChequeGeometry,
        val kind: DocKind,
        val reading: ChequeReading,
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

    /** @throws DocumentNotVisibleException if the picture shows no [kind] to judge. */
    suspend fun run(
        source: ImageSource,
        expected: Expected?,
        tracer: Tracer,
        today: LocalDate = LocalDate.now(),
        kind: DocKind = DocKind.CHEQUE,
        profile: Profile? = null,
    ): Result {
        val before = Vitals.read(context)

        val image = tracer.step("Capture ${kind.en.lowercase()} image", sourceTool(source), { "${it.width}×${it.height}px" }) {
            source.load(context)
        }
        val read = reader.read(image, tracer, kind)
        if (!read.documentVisible) throw DocumentNotVisibleException(kind)
        val reading = secondRead(read, tracer)

        tracer.step("Parse amount in words", "Fuzzy Indian-numbering parser", { f ->
            val v = f.value?.let { "₹$it" } ?: "no amount found"
            when (f.agreement) {
                WordsFusion.Agreement.SINGLE_READER -> if (f.confident) v else "$v (fuzzy-corrected)"
                WordsFusion.Agreement.AGREE -> "$v · both readers agree"
                WordsFusion.Agreement.DISAGREE -> "readers disagree: ₹${f.primaryValue} vs ₹${f.secondValue}"
                WordsFusion.Agreement.ONLY_PRIMARY -> "$v · OCR only"
                WordsFusion.Agreement.ONLY_SECOND -> "$v · model only"
                WordsFusion.Agreement.NEITHER -> v
            }
        }) { WordsFusion.fuse(reading.wordsText, reading.wordsSecondText) }

        val verdict = tracer.step(
            "Apply bank rules",
            if (kind.isSlip) "Slip rule engine (deterministic)" + (if (profile != null) " · vs your saved account" else "")
            else "RBI/CTS rule engine (deterministic)",
            { v -> "${v.errors.size} errors · ${v.warnings.size} warnings" },
        ) {
            if (kind.isSlip) SlipRules.evaluate(reading, kind, today, profile, expected)
            else ChequeRules.evaluate(reading, today, expected)
        }

        val (hi, en) = tracer.step("Explain the result", "Rule templates → Pakka's voice", { "${it.first.length} chars" }) {
            summarise(verdict, kind)
        }

        return Result(
            bitmap = read.bitmap,
            words = read.words,
            geometry = read.geometry,
            kind = kind,
            reading = reading,
            verdict = verdict,
            steps = tracer.steps.value,
            totalMillis = tracer.totalMillis,
            vitalsBefore = before,
            vitalsAfter = Vitals.read(context),
            sourceLabel = when (source) {
                is ImageSource.FromAsset -> t("नमूना: ${source.label}", "Sample: ${source.label}")
                is ImageSource.FromBitmap -> t("कैमरा", "Camera")
                is ImageSource.FromUri -> t(if (kind.isSlip) "स्कैन की गई पर्ची" else "स्कैन किया गया चेक", "Scanned ${kind.en.lowercase()}")
                is ImageSource.FromFile -> "Test set: ${source.file.name}"
            },
            summaryHi = hi,
            summaryEn = en,
        )
    }

    /** Run the on-device model over the words line, if one is installed. Labelled honestly either way. */
    private suspend fun secondRead(read: ChequeReader.Output, tracer: Tracer): ChequeReading {
        val v = secondReader()
        if (v == null || !v.isInstalled()) {
            tracer.step("Second reader for words", "Not installed · OCR only", { "sideload a model to enable" }) { }
            return read.reading
        }
        if (v.engineLabel == null) {
            val l = tracer.step("Load on-device model", if (v.id == "npu") "Qualcomm GenieX" else "LiteRT-LM", { l ->
                l ?: "failed: ${v.loadError}"
            }) { v.ensureLoaded() }
            if (l == null) return read.reading
        }
        val crop = cropRegion(read.bitmap, read.geometry.regions.getValue(Field.WORDS))
        val tool = "${v.engineLabel ?: v.id} · on-device"
        val t = runCatching {
            tracer.step("Second read: amount in words", tool, { t ->
                if (t == null) "no answer" else {
                    val temp = Vitals.read(context).batteryTempC?.let { " · %.1f°C".format(it) } ?: ""
                    val speed = t.decodeTokensPerSec?.let { " · %.1f tok/s".format(it) } ?: ""
                    "\"${t.text}\" · ${t.tokens?.let { "$it tokens · " } ?: ""}${t.millis} ms$speed$temp"
                }
            }) { v.transcribe(crop) }
        }.onFailure { if (it is CancellationException) throw it }   // a cancelled check must stop, not carry on
            .getOrNull()
        return if (t == null || t.text.isBlank()) read.reading else read.reading.copy(wordsSecondText = t.text)
    }

    fun cropRegion(b: Bitmap, r: NRect): Bitmap {
        val padX = 0.01f; val padY = 0.02f
        val x0 = ((r.left - padX) * b.width).toInt().coerceIn(0, b.width - 2)
        val y0 = ((r.top - padY) * b.height).toInt().coerceIn(0, b.height - 2)
        val x1 = ((r.right + padX) * b.width).toInt().coerceIn(x0 + 1, b.width)
        val y1 = ((r.bottom + padY) * b.height).toInt().coerceIn(y0 + 1, b.height)
        return Bitmap.createBitmap(b, x0, y0, x1 - x0, y1 - y0)
    }

    private fun sourceTool(s: ImageSource) = when (s) {
        is ImageSource.FromAsset -> "Bundled sample image"
        is ImageSource.FromBitmap -> "CameraX · in-app frame"
        is ImageSource.FromUri -> "ML Kit Document Scanner · on-device"
        is ImageSource.FromFile -> "Evaluation image (sideloaded)"
    }

    private fun summarise(v: Verdict, kind: DocKind): Pair<String, String> {
        val errors = v.errors
        val warnings = v.warnings
        return when {
            errors.isEmpty() && warnings.isEmpty() ->
                "${kind.hi} ${if (kind.isSlip) "पक्की" else "पक्का"} है। बैंक में देने के लिए तैयार है।" to "The ${kind.en.lowercase()} is pakka. Ready for the bank."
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
