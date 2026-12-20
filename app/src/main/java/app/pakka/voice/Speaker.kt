package app.pakka.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import app.pakka.core.voice.HindiSpeech
import java.util.Locale

/**
 * Says Pakka's lines aloud, in the language [english] picks. Hindi comes from the pre-recorded [ClipVoice]
 * when the build has clips, else from the bundled [NaturalVoice] model. Anything neither can say, and English
 * when the build has clips but no model, goes to the phone's own voice (Hindi falls back to English only when
 * the phone has no Hindi voice at all).
 */
class Speaker(context: Context, private val english: () -> Boolean = { false }) {

    private val app = context.applicationContext
    private val clips = ClipVoice(app)
    private val natural = NaturalVoice(app)
    private var phone: PhoneVoice? = null

    init {
        when {
            // The phone's voice is started now so that a line with a name in it doesn't wait for it.
            clips.isAvailable -> phone = PhoneVoice(app)
            natural.isAvailable -> natural.prepare(OFTEN_SAID)
            else -> phone = PhoneVoice(app)
        }
    }

    private fun phoneVoice() = phone ?: PhoneVoice(app).also { phone = it }

    fun say(hi: String, en: String) {
        val inEnglish = english()
        when {
            clips.isAvailable && !inEnglish -> { phone?.stop(); clips.say(hi) { phoneVoice().say(hi, en, false) } }
            clips.isAvailable -> { clips.stop(); phoneVoice().say(hi, en, true) }
            natural.isAvailable -> natural.say(if (inEnglish) en else hi, inEnglish) { phoneVoice().say(hi, en, inEnglish) }
            else -> phoneVoice().say(hi, en, inEnglish)
        }
    }

    fun stop() { clips.stop(); natural.stop(); phone?.stop() }

    fun shutdown() { clips.shutdown(); natural.shutdown(); phone?.shutdown() }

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

    /** The voice picked in [onInit]: Hindi if the phone has one. Kept so English can switch away and back. */
    private var hindiVoice: android.speech.tts.Voice? = null

    private val tts = TextToSpeech(context, this)
    private var ready = false
    private var hindi = false
    /** A line asked for before the engine finished starting; spoken from onInit. */
    private var pending: Triple<String, String, Boolean>? = null

    override fun onInit(status: Int) {
        ready = status == TextToSpeech.SUCCESS
        if (!ready) return
        hindi = tts.setLanguage(Locale.forLanguageTag("hi-IN")) >= TextToSpeech.LANG_AVAILABLE
        if (hindi) runCatching { tts.voices }.getOrNull()?.firstOrNull { it.name == PREFERRED && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features }?.let { tts.voice = it }
        else tts.setLanguage(Locale.forLanguageTag("en-IN"))
        tts.setSpeechRate(0.92f)
        hindiVoice = tts.voice
        pending?.let { (hi, en, inEnglish) -> pending = null; say(hi, en, inEnglish) }
    }

    fun say(hi: String, en: String, english: Boolean) {
        if (!ready) { pending = Triple(hi, en, english); return }
        val useHindi = hindi && !english
        if (useHindi) hindiVoice?.let { if (tts.voice != it) tts.voice = it }
        else if (hindi) tts.setLanguage(Locale.forLanguageTag("en-IN"))
        tts.speak(if (useHindi) HindiSpeech.speakable(hi) else en, TextToSpeech.QUEUE_FLUSH, null, "pakka-${System.nanoTime()}")
    }

    fun stop() { pending = null; if (ready) tts.stop() }

    fun shutdown() = tts.shutdown()

    private companion object {
        /** Google's calmer female Hindi voice; its default one is shrill. */
        const val PREFERRED = "hi-in-x-hia-local"
    }
}
