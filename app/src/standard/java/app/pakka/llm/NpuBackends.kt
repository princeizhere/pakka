package app.pakka.llm

import android.content.Context
import android.graphics.Bitmap

/** Standard flavour: no NPU runtime in the APK. Build the snapdragon flavour to get it. */
object NpuBackends {
    fun create(@Suppress("UNUSED_PARAMETER") context: Context, @Suppress("UNUSED_PARAMETER") store: ModelStore): NpuBackend = object : NpuBackend {
        override val runtimeIncluded = false
        override val id = "npu"
        override fun isInstalled() = false
        override suspend fun ensureLoaded(): String? = null
        override val loadError = "This build has no NPU runtime (use the snapdragon build)"
        override val engineLabel: String? = null
        override suspend fun transcribe(crop: Bitmap): Transcription? = null
        override fun close() {}
    }
}
