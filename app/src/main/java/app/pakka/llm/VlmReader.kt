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
 * Second reader for the amount-in-words line: Gemma 4 E2B (LiteRT-LM format) on the phone's GPU,
 * falling back to CPU.
 *
 * The model is asked for a *blind* transcription: it is never told the expected amount or the
 * figures, so it can't just agree with them. Its text goes through the same deterministic
 * parser as OCR, and the rule engine decides. The model never writes amounts or verdicts.
 */
class VlmReader(private val context: Context, private val store: ModelStore) : SecondReader {

    enum class Accel(val label: String) { GPU("GPU"), CPU("CPU") }

    data class Loaded(val model: String, val accel: Accel, val loadMillis: Long)

    override val id = "litert"
    private val lock = Mutex()
    private var engine: Engine? = null
    /** The accelerator the current engine was asked for (it may have fallen back to CPU). */
    private var requested: Accel? = null
    var loaded: Loaded? = null
        private set
    override var loadError: String? = null
        private set
    override val engineLabel: String? get() = loaded?.let { "${it.model} · ${it.accel.label}" }

    /** Preferred accelerator; the benchmark switches it. */
    var preferred: Accel = Accel.GPU

    override fun isInstalled() = store.litertlm() != null

    override suspend fun ensureLoaded(): String? = load(preferred)?.let { "${it.model} on ${it.accel.label} in ${it.loadMillis} ms" }

    /** Load lazily and keep warm for the session. GPU falls back to CPU when it can't run the model. */
    suspend fun load(accel: Accel): Loaded? = lock.withLock {
        if (engine != null && requested == accel) return loaded
        if (engine == null && requested == accel && loadError != null) return null   // don't retry a failed load every check
        val file = store.litertlm() ?: return null
        engine?.close(); engine = null; loaded = null
        requested = accel
        val order = if (accel == Accel.GPU) listOf(Accel.GPU, Accel.CPU) else listOf(Accel.CPU)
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
        val backend = if (a == Accel.GPU) Backend.GPU() else Backend.CPU()
        return EngineConfig(
            modelPath = file.absolutePath,
            backend = backend,
            visionBackend = backend,
            maxNumImages = 1,
            cacheDir = context.cacheDir.absolutePath,
        )
    }

    /** Transcribe the handwritten amount in words from a crop of the "Rupees" line. */
    override suspend fun transcribe(crop: Bitmap): Transcription? {
        ensureLoaded() ?: return null
        val e = engine ?: return null
        val label = engineLabel ?: "LiteRT-LM"
        return lock.withLock {
            withContext(Dispatchers.IO) {
                val png = ByteArrayOutputStream().also { crop.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
                val t0 = SystemClock.elapsedRealtime()
                e.createConversation(
                    ConversationConfig(
                        systemInstruction = Contents.of(SecondReader.SYSTEM),
                        samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0, seed = 0),
                    ),
                ).use { c ->
                    // Text before media, as the LiteRT-LM docs require.
                    val reply = c.sendMessage(Contents.of(Content.Text(SecondReader.PROMPT), Content.ImageBytes(png)))
                    val text = reply.contents.contents.filterIsInstance<Content.Text>().joinToString(" ") { it.text }
                    Transcription(SecondReader.clean(text), SystemClock.elapsedRealtime() - t0, label,
                        tokens = runCatching { c.getTokenCount() }.getOrNull())
                }
            }
        }
    }

    override fun close() {
        engine?.close(); engine = null; loaded = null; requested = null
    }
}
