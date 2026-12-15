package app.pakka.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/** Speaks Hindi through the phone's own TTS engine; falls back to English if no Hindi voice exists. */
class Speaker(context: Context) : TextToSpeech.OnInitListener {

    private val tts = TextToSpeech(context.applicationContext, this)
    private var ready = false
    /** A line asked for before the engine finished starting; spoken from onInit. */
    private var pending: Pair<String, String>? = null
    var hindi = false
        private set
    var enabled = true

    override fun onInit(status: Int) {
        ready = status == TextToSpeech.SUCCESS
        if (!ready) return
        val r = tts.setLanguage(Locale.forLanguageTag("hi-IN"))
        hindi = r >= TextToSpeech.LANG_AVAILABLE
        if (!hindi) tts.setLanguage(Locale.forLanguageTag("en-IN"))
        tts.setSpeechRate(0.95f)
        pending?.let { (hi, en) -> pending = null; say(hi, en) }
    }

    /** Speak [hi] if a Hindi voice is installed, otherwise [en]. */
    fun say(hi: String, en: String) {
        if (!enabled) return
        if (!ready) { pending = hi to en; return }
        tts.speak(if (hindi) hi else en, TextToSpeech.QUEUE_FLUSH, null, "pakka-${System.nanoTime()}")
    }

    fun stop() { pending = null; if (ready) tts.stop() }

    fun shutdown() = tts.shutdown()
}
