package app.pakka.voice

import android.app.ActivityManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import app.pakka.core.voice.EnglishSpeech
import app.pakka.core.voice.HindiSpeech
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsSupertonicModelConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Pakka's own voice, in Hindi or English: Supertonic 3 run by sherpa-onnx on the CPU, bundled in the APK so that it
 * sounds the same on every phone. `tools/fetch_voice.sh` puts the model in `assets/voice`; a build
 * without it still works and speaks through the phone's engine instead (see [Speaker]).
 */
class NaturalVoice(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    /** The model makes one piece of speech at a time. */
    private val model = Mutex()
    private var tts: OfflineTts? = null
    @Volatile private var speaking: Job? = null

    /** Recently spoken pieces. Prompts repeat, so most of a conversation starts instantly. */
    private val made = object : LinkedHashMap<String, FloatArray>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, FloatArray>) = size > CACHED_PIECES
    }

    val isAvailable: Boolean by lazy {
        val lowRam = context.getSystemService(ActivityManager::class.java).isLowRamDevice
        !lowRam && context.assets.list(DIR).orEmpty().toSet().containsAll(FILES)
    }

    /** Load the model and make [lines] ahead of time, giving way whenever Pakka has something to say. */
    fun prepare(lines: List<String>) {
        scope.launch {
            for (piece in lines.flatMap { HindiSpeech.pieces(HindiSpeech.speakable(it)) }) {
                while (speaking?.isActive == true) delay(200)
                runCatching { speech(piece) }.onFailure { Log.w(TAG, "Couldn't prepare the voice", it); return@launch }
            }
        }
    }

    /** Speak [line], cutting off whatever is being said. [onFailure] runs if nothing could be spoken. */
    fun say(line: String, english: Boolean = false, onFailure: () -> Unit) {
        val previous = speaking
        previous?.cancel()
        speaking = scope.launch {
            previous?.join()
            var started = false
            runCatching {
                coroutineScope {
                    val ready = Channel<FloatArray>(1)
                    launch {
                        val spoken = if (english) EnglishSpeech.speakable(line) else HindiSpeech.speakable(line)
                        for (piece in HindiSpeech.pieces(spoken)) ready.send(speech(piece, english))
                        ready.close()
                    }
                    play(ready) { started = true }
                }
            }.onFailure {
                ensureActive()   // stopped on purpose
                Log.w(TAG, "Couldn't speak", it)
                if (!started) withContext(Dispatchers.Main) { onFailure() }
            }
        }
    }

    fun stop() { speaking?.cancel() }

    fun shutdown() {
        scope.cancel()
        // The model may still be finishing a piece; free it only once it has.
        CoroutineScope(Dispatchers.Default).launch { model.withLock { tts?.release(); tts = null } }
    }

    /** Samples for one [piece], between -1 and 1 at [SAMPLE_RATE]. */
    internal suspend fun speech(piece: String, english: Boolean = false): FloatArray = model.withLock {
        val key = if (english) "en|$piece" else piece
        made[key]?.let { return it }
        scope.ensureActive()
        val engine = tts ?: load().also { tts = it }
        engine.generateWithConfig(piece, GenerationConfig(sid = SPEAKER, speed = SPEED, numSteps = STEPS, extra = mapOf("lang" to if (english) "en" else "hi")))
            .samples.also { check(it.isNotEmpty()) { "No speech made" }; made[key] = it }
    }

    private fun load() = OfflineTts(
        context.assets,
        OfflineTtsConfig(
            model = OfflineTtsModelConfig(
                supertonic = OfflineTtsSupertonicModelConfig(
                    durationPredictor = "$DIR/duration_predictor.int8.onnx",
                    textEncoder = "$DIR/text_encoder.int8.onnx",
                    vectorEstimator = "$DIR/vector_estimator.int8.onnx",
                    vocoder = "$DIR/vocoder.int8.onnx",
                    ttsJson = "$DIR/tts.json",
                    unicodeIndexer = "$DIR/unicode_indexer.bin",
                    voiceStyle = "$DIR/voice.bin",
                ),
                numThreads = 2,
            ),
        ),
    ).also { check(it.sampleRate() == SAMPLE_RATE) { "Unexpected sample rate ${it.sampleRate()}" } }

    private suspend fun play(pieces: Channel<FloatArray>, onStart: () -> Unit) {
        val format = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
            .setSampleRate(SAMPLE_RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(format)
            .setBufferSizeInBytes((SAMPLE_RATE * BUFFER_MS / 1000).toInt() * Float.SIZE_BYTES)
            .build()
        try {
            track.play()
            for (samples in pieces) {
                onStart()
                var from = 0
                while (from < samples.size) {
                    currentCoroutineContext().ensureActive()
                    val n = track.write(samples, from, minOf(CHUNK, samples.size - from), AudioTrack.WRITE_BLOCKING)
                    check(n > 0) { "Audio output failed ($n)" }
                    from += n
                }
            }
            // stop() lets the buffer play out; releasing too early would clip the last word.
            track.stop()
            delay(BUFFER_MS)
        } finally {
            runCatching { track.pause(); track.flush() }
            track.release()
        }
    }

    companion object {
        const val SAMPLE_RATE = 44_100
        private const val TAG = "NaturalVoice"
        private const val DIR = "voice"
        private val FILES = listOf("duration_predictor.int8.onnx", "text_encoder.int8.onnx", "vector_estimator.int8.onnx",
            "vocoder.int8.onnx", "tts.json", "unicode_indexer.bin", "voice.bin")
        /** The second of the model's ten voices: female, lively, about 215 Hz. */
        private const val SPEAKER = 1
        /** Slightly slow, so that instructions are easy to follow. */
        private const val SPEED = 0.92f
        /** More steps take longer and scored no clearer on Pakka's lines. */
        private const val STEPS = 5
        private const val BUFFER_MS = 300L
        private const val CHUNK = SAMPLE_RATE / 20
        private const val CACHED_PIECES = 24
    }
}
