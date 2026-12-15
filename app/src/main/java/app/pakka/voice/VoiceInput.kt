package app.pakka.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Speech input that prefers the phone's on-device recogniser and reports honestly which one ran.
 *
 * Order: on-device recogniser (Android 12+, if it has the language) -> system recogniser with
 * EXTRA_PREFER_OFFLINE. The roadmap swaps in AI4Bharat IndicConformer via sherpa-onnx so Hindi
 * recognition is guaranteed offline on every phone.
 */
class VoiceInput(private val context: Context) {

    enum class Engine(val label: String) {
        ON_DEVICE("On-device speech recogniser"),
        SYSTEM_OFFLINE_PREFERRED("System recogniser (offline preferred)"),
    }

    interface Listener {
        fun onReady() {}
        fun onLevel(rmsDb: Float) {}
        fun onPartial(text: String) {}
        fun onFinal(candidates: List<String>, engine: Engine)
        fun onError(message: String)
    }

    private var recognizer: SpeechRecognizer? = null

    val isAvailable: Boolean get() = SpeechRecognizer.isRecognitionAvailable(context)

    /** Must be called on the main thread. */
    fun start(languageTag: String, listener: Listener) {
        val onDevice = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        begin(if (onDevice) Engine.ON_DEVICE else Engine.SYSTEM_OFFLINE_PREFERRED, languageTag, listener)
    }

    fun stop() {
        recognizer?.run { stopListening(); cancel(); destroy() }
        recognizer = null
    }

    private fun begin(engine: Engine, languageTag: String, listener: Listener) {
        stop()
        val r = if (engine == Engine.ON_DEVICE && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        } else {
            SpeechRecognizer.createSpeechRecognizer(context)
        }
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = listener.onReady()
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) = listener.onLevel(rmsdB)
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}

            override fun onPartialResults(partialResults: Bundle?) {
                partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()?.takeIf { it.isNotBlank() }?.let(listener::onPartial)
            }

            override fun onResults(results: Bundle?) {
                val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                if (list.isEmpty()) listener.onError("Didn't catch that. Please try again.")
                else listener.onFinal(list, engine)
            }

            override fun onError(error: Int) {
                // On-device recognisers vary by OEM (Samsung/Xiaomi report 11, 14, busy...). For anything other
                // than "the user said nothing" or a missing permission, retry with the system recogniser.
                val userSide = error == SpeechRecognizer.ERROR_NO_MATCH ||
                    error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ||
                    error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS
                if (engine == Engine.ON_DEVICE && !userSide) {
                    // Fall back, and say so in the trace.
                    begin(Engine.SYSTEM_OFFLINE_PREFERRED, languageTag, listener)
                    return
                }
                listener.onError(describe(error))
            }
        })
        r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
        })
    }

    private fun describe(error: Int) = when (error) {
        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Didn't catch that. Tap the mic and speak again."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is needed."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER ->
            "This phone's recogniser needs its offline Hindi pack. Type the amount instead."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Recogniser busy. Try again in a moment."
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
            "Hindi speech isn't installed on this phone. Type the amount instead."
        else -> "Speech error ($error). Type the amount instead."
    }
}
