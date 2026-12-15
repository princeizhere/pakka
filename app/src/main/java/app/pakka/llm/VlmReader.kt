package app.pakka.llm

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Second reader for the amount-in-words line: a vision-language model (Gemma 4 E2B in
 * LiteRT-LM format) running on the phone's GPU, CPU or NPU.
 *
 * The model is asked for a *blind* transcription: it is never told the expected amount or the
 * figures, so it can't just agree with them. Its text goes through the same deterministic
 * parser as OCR, and the rule engine decides. The model never writes amounts or verdicts.
 */
class VlmReader(private val context: Context, private val store: ModelStore) {

    enum class Accel(val label: String) { NPU("NPU"), GPU("GPU"), CPU("CPU") }

    data class Loaded(val model: String, val accel: Accel, val loadMillis: Long)
    data class Transcription(val text: String, val millis: Long, val tokens: Int?, val loaded: Loaded)

    private val lock = Mutex()
    private var engine: Engine? = null
    /** The accelerator the current engine was asked for (it may have fallen back to a slower one). */
    private var requested: Accel? = null
    var loaded: Loaded? = null
        private set
    /** Why the last load failed, for the trace; null if it didn't. */
    var loadError: String? = null
        private set

    /** Preferred accelerator; P5's benchmark screen switches this. */
    var preferred: Accel = Accel.GPU

    fun isInstalled() = store.litertlm() != null

    /**
     * Load lazily and keep warm for the session. Falls back GPU → CPU (or NPU → GPU → CPU) when an
     * accelerator can't run the model on this phone.
     */
    suspend fun ensureLoaded(accel: Accel = preferred): Loaded? = lock.withLock {
        if (engine != null && requested == accel) return loaded
        if (engine == null && requested == accel && loadError != null) return null   // don't retry a failed load every check
        val file = store.litertlm() ?: return null
        engine?.close(); engine = null; loaded = null
        requested = accel
        val order = when (accel) {
            Accel.NPU -> listOf(Accel.NPU, Accel.GPU, Accel.CPU)
            Accel.GPU -> listOf(Accel.GPU, Accel.CPU)
            Accel.CPU -> listOf(Accel.CPU)
        }
        withContext(Dispatchers.IO) {
            var lastError: Throwable? = null
            for (a in order) {
                val t0 = SystemClock.elapsedRealtime()
                try {
                    val e = Engine(config(file, a))
                    e.initialize()
                    engine = e
                    loaded = Loaded(file.nameWithoutExtension, a, SystemClock.elapsedRealtime() - t0)
                    loadError = null
                    return@withContext
                } catch (t: Throwable) {   // UnsatisfiedLinkError on unsupported ABIs is an Error, not an Exception
                    lastError = t
                }
            }
            loadError = lastError?.message ?: lastError?.javaClass?.simpleName
        }
        loaded
    }

    private fun config(file: File, a: Accel): EngineConfig {
        val backend = when (a) {
            Accel.GPU -> Backend.GPU()
            Accel.CPU -> Backend.CPU()
            Accel.NPU -> Backend.NPU(nativeLibraryDir = context.applicationInfo.nativeLibraryDir)
        }
        return EngineConfig(
            modelPath = file.absolutePath,
            backend = backend,
            visionBackend = if (a == Accel.NPU) Backend.GPU() else backend,
            maxNumImages = 1,
            cacheDir = context.cacheDir.absolutePath,
        )
    }

    /** Transcribe the handwritten amount in words from a crop of the "Rupees" line. */
    suspend fun transcribeWords(crop: Bitmap): Transcription? {
        val l = ensureLoaded() ?: return null
        val e = engine ?: return null
        return lock.withLock {
            withContext(Dispatchers.IO) {
                val png = ByteArrayOutputStream().also { crop.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
                val t0 = SystemClock.elapsedRealtime()
                e.createConversation(
                    ConversationConfig(
                        systemInstruction = Contents.of(SYSTEM),
                        samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0, seed = 0),
                    ),
                ).use { c ->
                    // Text before media, as the LiteRT-LM docs require.
                    val reply = c.sendMessage(Contents.of(Content.Text(PROMPT), Content.ImageBytes(png)))
                    val text = reply.contents.contents.filterIsInstance<Content.Text>().joinToString(" ") { it.text }
                    Transcription(clean(text), SystemClock.elapsedRealtime() - t0, runCatching { c.getTokenCount() }.getOrNull(), l)
                }
            }
        }
    }

    fun close() {
        engine?.close(); engine = null; loaded = null; requested = null
    }

    companion object {
        private const val SYSTEM =
            "You transcribe handwriting from Indian bank cheques. You copy exactly what is written. " +
                "You never convert words to digits, never correct the writer, and never add words."

        private const val PROMPT =
            "This image is the \"Rupees\" line of an Indian cheque. Transcribe only the handwritten " +
                "amount in words, exactly as written. Reply with the words only, on one line."

        /** Strip quotes, labels and markdown a model sometimes adds around the answer. */
        internal fun clean(raw: String): String = raw.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
            .removePrefix("Rupees:").removePrefix("Answer:").trim().trim('"', '*', '`', '.').trim()
    }
}
