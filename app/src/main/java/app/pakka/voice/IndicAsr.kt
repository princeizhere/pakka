package app.pakka.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import app.pakka.core.voice.Endpointer
import app.pakka.llm.ModelStore
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineNemoEncDecCtcModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.sqrt

/**
 * Guaranteed-offline Hindi speech: AI4Bharat IndicConformer (CTC, int8) run by sherpa-onnx on the CPU.
 * Works the same on every phone, with or without the phone maker's speech packs.
 */
class IndicAsr(private val store: ModelStore) {

    private val lock = Mutex()
    private var recognizer: OfflineRecognizer? = null
    private var loadedFrom: File? = null

    fun isInstalled() = store.speechDir() != null

    private suspend fun ensureLoaded(): OfflineRecognizer = lock.withLock {
        val dir = store.speechDir() ?: error("Speech model not installed")
        recognizer?.takeIf { loadedFrom == dir }?.let { return it }
        withContext(Dispatchers.IO) {
            recognizer?.release()
            val model = dir.listFiles { f -> f.name.endsWith(".onnx") }!!.sortedBy { if (it.name.contains("int8")) 0 else 1 }.first()
            OfflineRecognizer(
                config = OfflineRecognizerConfig(
                    featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80),
                    modelConfig = OfflineModelConfig(
                        nemo = OfflineNemoEncDecCtcModelConfig(model = model.absolutePath),
                        tokens = File(dir, "tokens.txt").absolutePath,
                        numThreads = 2,
                        provider = "cpu",
                    ),
                ),
            ).also { recognizer = it; loadedFrom = dir }
        }
    }

    /** Pre-load while the user reads the prompt, so the first answer isn't slowed by model load. */
    suspend fun warmUp() { runCatching { ensureLoaded() } }

    data class Heard(val text: String, val audioMs: Int, val decodeMs: Long)

    /**
     * Record until the speaker stops, then decode. [onLevel] gets 0..1 loudness for the mic animation.
     * Returns null if no speech was heard.
     */
    @SuppressLint("MissingPermission")   // the UI requests RECORD_AUDIO before calling
    suspend fun listen(onLevel: (Float) -> Unit): Heard? {
        val rec = ensureLoaded()
        val audio = withContext(Dispatchers.IO) { record(onLevel) } ?: return null
        return withContext(Dispatchers.Default) {
            val t0 = System.nanoTime()
            val stream = rec.createStream()
            try {
                stream.acceptWaveform(audio, SAMPLE_RATE)
                rec.decode(stream)
                Heard(rec.getResult(stream).text.trim(), audio.size * 1000 / SAMPLE_RATE, (System.nanoTime() - t0) / 1_000_000)
            } finally {
                stream.release()
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun record(onLevel: (Float) -> Unit): FloatArray? {
        val frame = SAMPLE_RATE / 50   // 20 ms
        val minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        val ar = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_FLOAT, maxOf(minBuf, frame * 4 * 4))
        check(ar.state == AudioRecord.STATE_INITIALIZED) { "Microphone unavailable" }
        val out = ArrayList<FloatArray>()
        val endpointer = Endpointer()
        try {
            ar.startRecording()
            val buf = FloatArray(frame)
            while (true) {
                currentCoroutineContext().ensureActive()
                val n = ar.read(buf, 0, frame, AudioRecord.READ_BLOCKING)
                if (n <= 0) continue
                out += buf.copyOf(n)
                var sum = 0.0
                for (i in 0 until n) sum += buf[i] * buf[i]
                val rms = sqrt(sum / n)
                onLevel((rms * 12).toFloat().coerceIn(0f, 1f))
                when (endpointer.feed(rms)) {
                    Endpointer.State.DONE -> break
                    Endpointer.State.NO_SPEECH -> return null
                    else -> {}
                }
            }
        } finally {
            runCatching { ar.stop() }
            ar.release()
            onLevel(0f)
        }
        val total = out.sumOf { it.size }
        val all = FloatArray(total)
        var o = 0
        for (f in out) { f.copyInto(all, o); o += f.size }
        return all
    }

    fun close() { recognizer?.release(); recognizer = null }

    companion object { const val SAMPLE_RATE = 16000 }
}
