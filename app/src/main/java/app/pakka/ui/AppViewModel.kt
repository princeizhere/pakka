package app.pakka.ui

import android.app.Application
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.pakka.agent.CheckAgent
import app.pakka.agent.TraceStep
import app.pakka.agent.Tracer
import app.pakka.core.amount.HindiNumberParser
import app.pakka.core.amount.IndianAmountWords
import app.pakka.core.cheque.Expected
import app.pakka.core.cheque.Field
import app.pakka.vision.ChequeReader
import app.pakka.vision.ImageSource
import app.pakka.voice.Speaker
import app.pakka.voice.VoiceInput
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

enum class Screen { HOME, GUIDE_ASK, GUIDE_WRITE, CAMERA_CHECK, CHECKING, RESULT }
enum class GuideStep { AMOUNT, PAYEE, REVIEW }

data class GuideState(
    val step: GuideStep = GuideStep.AMOUNT,
    val amount: Long? = null,
    val payee: String = "",
    val date: LocalDate = LocalDate.now(),
    val listening: Boolean = false,
    val level: Float = 0f,
    val partial: String = "",
    val heard: String = "",
    val candidate: Long? = null,
    val voiceError: String? = null,
    val activeField: Int = 0,
    val trace: List<TraceStep> = emptyList(),
)

/** One instruction in the write-along guide. */
data class WriteItem(val field: Field, val text: String, val hi: String, val en: String)

class AppViewModel(app: Application) : AndroidViewModel(app) {

    val speaker = Speaker(app)
    private val voice = VoiceInput(app)
    private val reader = ChequeReader()
    private val agent = CheckAgent(app, reader)

    var screen by mutableStateOf(Screen.HOME)
        private set
    var guide by mutableStateOf(GuideState())
        private set

    var tracer by mutableStateOf(Tracer())
        private set
    var result by mutableStateOf<CheckAgent.Result?>(null)
        private set
    var checkError by mutableStateOf<String?>(null)
        private set
    /** True while a check started from Guide mode, so the result compares paper against intent. */
    private var checkingAgainstGuide = false
    private var checkJob: Job? = null

    /** A scan launched now should be compared against the guide (write screen, or a rescan of a guide result). */
    fun scanIsFromGuide(): Boolean =
        screen == Screen.GUIDE_WRITE || (screen == Screen.RESULT && checkingAgainstGuide && guide.amount != null)

    // ---------------------------------------------------------------- navigation

    fun open(s: Screen) { screen = s }

    /** Returns false when the system should handle back (we're home). */
    fun back(): Boolean {
        voice.stop(); speaker.stop()
        if (screen == Screen.CHECKING) { checkJob?.cancel(); checkJob = null }
        screen = when (screen) {
            Screen.HOME -> return false
            Screen.GUIDE_ASK -> when (guide.step) {
                GuideStep.AMOUNT -> Screen.HOME
                GuideStep.PAYEE -> { guide = guide.copy(step = GuideStep.AMOUNT, candidate = guide.amount); Screen.GUIDE_ASK }
                GuideStep.REVIEW -> { guide = guide.copy(step = GuideStep.PAYEE); Screen.GUIDE_ASK }
            }
            Screen.GUIDE_WRITE -> Screen.GUIDE_ASK
            Screen.CAMERA_CHECK -> Screen.HOME
            Screen.CHECKING -> if (checkingAgainstGuide) Screen.GUIDE_WRITE else Screen.HOME
            Screen.RESULT -> if (checkingAgainstGuide) Screen.GUIDE_WRITE else Screen.HOME
        }
        return true
    }

    fun home() { checkJob?.cancel(); checkJob = null; voice.stop(); speaker.stop(); screen = Screen.HOME }

    // ---------------------------------------------------------------- guide: ask

    fun startGuide() {
        guide = GuideState()
        screen = Screen.GUIDE_ASK
        speaker.say("कितने रुपये का चेक भरना है?", "How much is the cheque for?")
    }

    fun listen() {
        if (guide.listening) { voice.stop(); guide = guide.copy(listening = false); return }
        speaker.stop()
        if (!voice.isAvailable) {
            guide = guide.copy(voiceError = "This phone has no speech recogniser. Please type instead.")
            return
        }
        val step = guide.step
        val started = SystemClock.elapsedRealtime()
        guide = guide.copy(listening = true, partial = "", voiceError = null)
        voice.start(if (step == GuideStep.AMOUNT) "hi-IN" else "en-IN", object : VoiceInput.Listener {
            override fun onLevel(rmsDb: Float) { guide = guide.copy(level = ((rmsDb + 2f) / 12f).coerceIn(0f, 1f)) }
            override fun onPartial(text: String) { guide = guide.copy(partial = text) }
            override fun onError(message: String) { guide = guide.copy(listening = false, voiceError = message, level = 0f) }
            override fun onFinal(candidates: List<String>, engine: VoiceInput.Engine) {
                val asrMs = SystemClock.elapsedRealtime() - started
                val asr = TraceStep("Listen", engine.label, asrMs, "\"${candidates.first()}\"")
                if (step == GuideStep.AMOUNT) {
                    val t0 = SystemClock.elapsedRealtime()
                    val hit = candidates.firstNotNullOfOrNull { c -> HindiNumberParser.parse(c).value?.let { c to it } }
                    val parse = TraceStep("Understand amount", "Hindi number parser (on-device)",
                        SystemClock.elapsedRealtime() - t0, hit?.let { "₹${IndianAmountWords.groupIndian(it.second)}" } ?: "no amount")
                    guide = guide.copy(
                        listening = false, level = 0f, partial = "",
                        heard = hit?.first ?: candidates.first(),
                        candidate = hit?.second,
                        voiceError = if (hit == null) "Couldn't find an amount in that. Try \"paanch hazaar\" or type it." else null,
                        trace = guide.trace + asr + parse,
                    )
                    hit?.second?.let { confirmPrompt(it) }
                } else {
                    guide = guide.copy(listening = false, level = 0f, partial = "", heard = candidates.first(),
                        payee = candidates.first().trim(), trace = guide.trace + asr)
                }
            }
        })
    }

    fun micDenied() {
        guide = guide.copy(listening = false, voiceError = "Microphone is blocked. Type below, or allow the microphone in Settings → Apps → Pakka.")
    }

    private fun confirmPrompt(v: Long) =
        speaker.say("आपने ${IndianAmountWords.groupIndian(v)} रुपये कहा। सही है?", "You said rupees ${IndianAmountWords.groupIndian(v)}. Is that right?")

    fun typeAmount(text: String) {
        val digits = text.filter { it.isDigit() }.take(11)
        guide = guide.copy(candidate = digits.toLongOrNull()?.takeIf { it > 0 }, heard = "", voiceError = null)
    }

    fun confirmAmount() {
        val c = guide.candidate ?: return
        voice.stop()
        guide = guide.copy(amount = c, step = GuideStep.PAYEE, heard = "", partial = "", listening = false)
        speaker.say("चेक किसके नाम पर है?", "Who is the cheque for?")
    }

    fun setPayee(text: String) { guide = guide.copy(payee = text) }
    fun setDate(d: LocalDate) { guide = guide.copy(date = d) }

    fun confirmPayee() {
        if (guide.payee.isBlank()) return
        voice.stop()
        guide = guide.copy(step = GuideStep.REVIEW, listening = false)
        speaker.say("ठीक है। अब कैमरा चेक पर रखें, मैं बताऊँगा कहाँ क्या लिखना है।", "Now point the camera at the cheque and I'll show you what to write where.")
    }

    // ---------------------------------------------------------------- guide: write

    fun writeItems(): List<WriteItem> {
        val g = guide
        val amount = g.amount ?: 0
        val dateText = g.date.format(DateTimeFormatter.ofPattern("dd MM yyyy"))
        val words = "${IndianAmountWords.spell(amount)} Only"
        val figures = IndianAmountWords.forFiguresBox(amount)
        return listOf(
            WriteItem(Field.DATE, dateText,
                "ऊपर दाईं ओर तारीख के डिब्बों में लिखें: $dateText",
                "Top right, in the date boxes, write $dateText"),
            WriteItem(Field.PAYEE, g.payee,
                "Pay वाली लाइन पर नाम लिखें: ${g.payee}",
                "On the Pay line, write ${g.payee}"),
            WriteItem(Field.WORDS, words,
                "Rupees वाली लाइन पर अंग्रेज़ी में लिखें: $words",
                "On the Rupees line, write $words"),
            WriteItem(Field.FIGURES, figures,
                "₹ वाले बॉक्स में लिखें ${IndianAmountWords.groupIndian(amount)}, और आख़िर में स्लैश डैश।",
                "In the rupee box, write $figures"),
            WriteItem(Field.SIGNATURE, "Sign here",
                "नीचे दाईं ओर हस्ताक्षर करें।",
                "Sign at the bottom right."),
        )
    }

    fun openWriteGuide() {
        guide = guide.copy(activeField = 0)
        screen = Screen.GUIDE_WRITE
        speakActive()
    }

    fun moveField(delta: Int) {
        val n = writeItems().size
        guide = guide.copy(activeField = (guide.activeField + delta).coerceIn(0, n - 1))
        speakActive()
    }

    fun speakActive() {
        val item = writeItems()[guide.activeField]
        speaker.say(item.hi, item.en)
    }

    private fun expected() = guide.amount?.let { Expected(it, guide.payee.ifBlank { null }, guide.date) }

    // ---------------------------------------------------------------- check

    fun check(source: ImageSource, fromGuide: Boolean) {
        checkingAgainstGuide = fromGuide
        val t = Tracer()
        tracer = t
        result = null
        checkError = null
        speaker.stop()
        screen = Screen.CHECKING
        checkJob?.cancel()
        checkJob = viewModelScope.launch {
            try {
                val r = agent.run(source, if (fromGuide) expected() else null, t)
                if (screen != Screen.CHECKING) return@launch // user left while we were reading
                result = r
                screen = Screen.RESULT
                speaker.say(r.summaryHi, r.summaryEn)
            } catch (e: CancellationException) {
                throw e
            } catch (e: OutOfMemoryError) {
                checkError = "This photo is too large for the phone's memory. Try the document scanner or a smaller photo."
            } catch (e: Throwable) {
                checkError = e.message ?: "Couldn't read this image."
            }
        }
    }

    override fun onCleared() {
        voice.stop()
        speaker.shutdown()
        reader.close()
    }
}
