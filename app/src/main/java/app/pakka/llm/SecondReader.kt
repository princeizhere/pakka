package app.pakka.llm

import android.graphics.Bitmap

/** One transcription of the words line by an on-device model, with what it cost. */
data class Transcription(
    val text: String,
    val millis: Long,
    /** Engine label for the trace, e.g. "gemma-4-E2B-it · GPU". */
    val engine: String,
    val tokens: Int? = null,
    val decodeTokensPerSec: Double? = null,
    val timeToFirstTokenMs: Double? = null,
)

/**
 * A model that can read the handwritten amount-in-words line. Implemented by LiteRT-LM (Gemma on
 * GPU/CPU) and, in the snapdragon flavour, by Qualcomm GenieX on the NPU.
 */
interface SecondReader {
    val id: String
    fun isInstalled(): Boolean
    /** Loads if needed; returns a label like "gemma-4-E2B-it on GPU in 2100 ms", or null on failure. */
    suspend fun ensureLoaded(): String?
    val loadError: String?
    val engineLabel: String?
    suspend fun transcribe(crop: Bitmap): Transcription?
    fun close()

    companion object {
        const val SYSTEM =
            "You transcribe handwriting from Indian bank cheques and slips. You copy exactly what is written. " +
                "You never convert words to digits, never correct the writer, and never add words."

        const val PROMPT =
            "This image is the \"Rupees\" line of an Indian cheque or bank slip. Transcribe only the handwritten " +
                "amount in words, exactly as written. Reply with the words only, on one line."

        /** Strip quotes, labels and markdown a model sometimes adds around the answer. */
        fun clean(raw: String): String = raw.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
            .removePrefix("Rupees:").removePrefix("Answer:").trim().trim('"', '*', '`', '.').trim()
    }
}

/** The NPU reader, configured by `models/npu/pakka-npu.json` (see docs/MODELS.md). */
interface NpuBackend : SecondReader {
    /** False in the standard flavour, which doesn't ship the NPU runtime. */
    val runtimeIncluded: Boolean
}
