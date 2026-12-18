package app.pakka.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import app.pakka.core.voice.HindiSpeech
import java.util.Locale

/**
 * Says Pakka's lines aloud. Uses the bundled [NaturalVoice]; if this build or phone can't run it, uses the
 * phone's own Hindi voice, and English only when there is no Hindi voice at all.
 */
class Speaker(context: Context) {

    private val app = context.applicationContext
    private val natural = NaturalVoice(app)
    private var phone: PhoneVoice? = null

    init {
        if (natural.isAvailable) natural.prepare(OFTEN_SAID) else phone = PhoneVoice(app)
    }

    fun say(hi: String, en: String) {
        val fallback = phone
        if (fallback != null) fallback.say(hi, en)
        else natural.say(hi) { (phone ?: PhoneVoice(app).also { phone = it }).say(hi, en) }
    }

    fun stop() { natural.stop(); phone?.stop() }

    fun shutdown() { natural.shutdown(); phone?.shutdown() }

    private companion object {
        /** Made ahead of time so that these start without a pause. */
        val OFTEN_SAID = listOf(
            "1 गड़बड़ी मिली।", "चेक पक्का है।", "एक बार जाँच लें।",
            "कितने रुपये का चेक भरना है?", "चेक किसके नाम पर है?", "बैंक में देने के लिए तैयार है।",
        )
    }
}

/** The phone's text-to-speech engine. */
private class PhoneVoice(context: Context) : TextToSpeech.OnInitListener {

    private val tts = TextToSpeech(context, this)
    private var ready = false
    private var hindi = false
    /** A line asked for before the engine finished starting; spoken from onInit. */
    private var pending: Pair<String, String>? = null

    override fun onInit(status: Int) {
        ready = status == TextToSpeech.SUCCESS
        if (!ready) return
        hindi = tts.setLanguage(Locale.forLanguageTag("hi-IN")) >= TextToSpeech.LANG_AVAILABLE
        if (hindi) runCatching { tts.voices }.getOrNull()?.firstOrNull { it.name == PREFERRED && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features }?.let { tts.voice = it }
        else tts.setLanguage(Locale.forLanguageTag("en-IN"))
        tts.setSpeechRate(0.92f)
        pending?.let { (hi, en) -> pending = null; say(hi, en) }
    }

    fun say(hi: String, en: String) {
        if (!ready) { pending = hi to en; return }
        tts.speak(if (hindi) HindiSpeech.speakable(hi) else en, TextToSpeech.QUEUE_FLUSH, null, "pakka-${System.nanoTime()}")
    }

    fun stop() { pending = null; if (ready) tts.stop() }

    fun shutdown() = tts.shutdown()

    private companion object {
        /** Google's calmer female Hindi voice; its default one is shrill. */
        const val PREFERRED = "hi-in-x-hia-local"
    }
}
