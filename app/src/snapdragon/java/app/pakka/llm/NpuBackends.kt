package app.pakka.llm

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import com.geniex.sdk.GenieXSdk
import com.geniex.sdk.VlmWrapper
import com.geniex.sdk.bean.GenerationConfig
import com.geniex.sdk.bean.LlmStreamResult
import com.geniex.sdk.bean.ModelConfig
import com.geniex.sdk.bean.VlmChatMessage
import com.geniex.sdk.bean.VlmContent
import com.geniex.sdk.bean.VlmCreateInput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import kotlin.coroutines.resume

/** Snapdragon flavour: Qualcomm GenieX running a vision-language model on the Hexagon NPU. */
object NpuBackends {
    fun create(context: Context, store: ModelStore): NpuBackend = GenieXBackend(context.applicationContext, store)
}

/**
 * Reads `models/npu/pakka-npu.json`:
 * ```
 * { "name": "Qwen2.5-VL-7B (SM8850)", "runtime_id": "qairt", "compute_unit": "HTP0",
 *   "model_path": "<file or folder, relative to this json>", "mmproj_path": "<vision encoder>" }
 * ```
 * Paths come from the model bundle (Qualcomm AI Hub); nothing is downloaded by Pakka.
 */
private class GenieXBackend(private val context: Context, private val store: ModelStore) : NpuBackend {

    override val runtimeIncluded = true
    override val id = "npu"
    private val lock = Mutex()
    private var vlm: VlmWrapper? = null
    private var sdkReady = false
    private var name: String? = null
    override var loadError: String? = null
        private set
    override val engineLabel: String? get() = name?.let { "$it · NPU (GenieX)" }

    override fun isInstalled() = store.npuManifest() != null

    override suspend fun ensureLoaded(): String? = lock.withLock {
        if (vlm != null) return engineLabel
        val manifest = store.npuManifest() ?: return null
        val t0 = SystemClock.elapsedRealtime()
        try {
            if (!sdkReady) {
                sdkReady = suspendCancellableCoroutine { c ->
                    GenieXSdk.getInstance().init(context, object : GenieXSdk.InitCallback {
                        override fun onSuccess() { c.resume(true) }
                        override fun onFailure(reason: String) { loadError = reason; c.resume(false) }
                    })
                }
                if (!sdkReady) return null
            }
            val j = JSONObject(manifest.readText())
            fun path(key: String) = j.optString(key).takeIf { it.isNotEmpty() }?.let { p ->
                File(p).takeIf { it.isAbsolute }?.path ?: File(manifest.parentFile, p).path
            }
            val runtime = j.optString("runtime_id", GenieXSdk.PLUGIN_ID_QAIRT)
            val isQairt = runtime == GenieXSdk.PLUGIN_ID_QAIRT
            // QAIRT bundles fix context and layers at compile time and reject non-zero values.
            val config = if (isQairt) ModelConfig(nCtx = 0, nGpuLayers = 0, nThreads = 8)
            else ModelConfig(nCtx = 4096, nThreads = 4, nBatch = 2048, nUBatch = 512)
            val w = withContext(Dispatchers.IO) {
                VlmWrapper.builder().vlmCreateInput(
                    VlmCreateInput(
                        model_path = path("model_path") ?: error("model_path missing in pakka-npu.json"),
                        mmproj_path = path("mmproj_path"),
                        config = config,
                        runtime_id = runtime,
                        compute_unit = j.optString("compute_unit", "HTP0"),
                    ),
                ).build().getOrThrow()
            }
            vlm = w
            name = j.optString("name", manifest.parentFile?.name ?: "NPU model")
            loadError = null
            "$name on NPU in ${SystemClock.elapsedRealtime() - t0} ms"
        } catch (t: Throwable) {
            loadError = t.message ?: t.javaClass.simpleName
            null
        }
    }

    override suspend fun transcribe(crop: Bitmap): Transcription? {
        ensureLoaded() ?: return null
        val w = vlm ?: return null
        return lock.withLock {
            val img = withContext(Dispatchers.IO) {
                File(context.cacheDir, "npu_words.png").apply { outputStream().use { crop.compress(Bitmap.CompressFormat.PNG, 100, it) } }
            }
            val msg = VlmChatMessage(
                role = "user",
                contents = listOf(VlmContent("image", img.absolutePath), VlmContent("text", "${SecondReader.SYSTEM}\n\n${SecondReader.PROMPT}")),
            )
            val t0 = SystemClock.elapsedRealtime()
            w.reset()
            val formatted = w.applyChatTemplate(arrayOf(msg), null, false).getOrThrow().formattedText
            val cfg = w.injectMediaPathsToConfig(arrayOf(msg), GenerationConfig(maxTokens = 48))
            val sb = StringBuilder()
            var done: LlmStreamResult.Completed? = null
            w.generateStreamFlow(formatted, cfg).collect { r ->
                when (r) {
                    is LlmStreamResult.Token -> sb.append(r.text)
                    is LlmStreamResult.Completed -> done = r
                    is LlmStreamResult.Error -> throw r.throwable
                }
            }
            val p = done?.profile
            Transcription(
                text = SecondReader.clean(sb.toString()),
                millis = SystemClock.elapsedRealtime() - t0,
                engine = engineLabel ?: "NPU",
                tokens = p?.generatedTokens?.toInt(),
                decodeTokensPerSec = p?.decodingSpeed,
                timeToFirstTokenMs = p?.ttftMs,
            )
        }
    }

    override fun close() { runCatching { vlm?.close() }; vlm = null }
}
