package app.pakka.ui

import android.app.Application
import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.pakka.agent.CheckAgent
import app.pakka.agent.TraceStep
import app.pakka.agent.Tracer
import app.pakka.audit.AuditStore
import app.pakka.core.amount.HindiNumberParser
import app.pakka.core.amount.IndianAmountWords
import app.pakka.core.audit.AuditChain
import app.pakka.core.cheque.DocKind
import app.pakka.core.cheque.DocumentNotVisibleException
import app.pakka.core.cheque.Expected
import app.pakka.core.cheque.Field
import app.pakka.core.slip.AccountCheck
import app.pakka.core.slip.Profile
import app.pakka.eval.Benchmark
import app.pakka.eval.EvalRunner
import app.pakka.llm.ModelStore
import app.pakka.llm.NpuBackends
import app.pakka.llm.VlmReader
import app.pakka.profile.ProfileVault
import app.pakka.profile.Unlock
import app.pakka.vision.ChequeReader
import app.pakka.vision.ImageSource
import app.pakka.voice.IndicAsr
import app.pakka.voice.Speaker
import app.pakka.voice.VoiceInput
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Screen { HOME, GUIDE_ASK, GUIDE_WRITE, CAMERA_CHECK, CHECKING, RESULT, EVAL, SLIPS, PROFILE, ASSISTED }
enum class GuideStep { AMOUNT, PAYEE, REVIEW }

data class GuideState(
    val step: GuideStep = GuideStep.AMOUNT,
    val amount: Long? = null,
    val payee: String = "",
    /** Slips: the account holder and account number to write. */
    val name: String = "",
    val account: String = "",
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

    val speaker = Speaker(app) { AppLang.english }
    private val reader = ChequeReader()
    val models = ModelStore(app)
    val vlm = VlmReader(app, models)
    val npu = NpuBackends.create(app, models)
    /** Which second reader checks use: Gemma on GPU/CPU, or the NPU model when installed and chosen. */
    var useNpu by mutableStateOf(false)
    private val indic = IndicAsr(models)
    private val voice = VoiceInput(app, indic, viewModelScope)
    private val agent = CheckAgent(app, reader) { if (useNpu && npu.isInstalled()) npu else vlm }
    private val evalRunner = EvalRunner(app, agent)

    var evalProgress by mutableStateOf<EvalRunner.Progress?>(null)
        private set
    val evalDir: String? get() = evalRunner.dir?.absolutePath

    // ---------------------------------------------------------------- benchmark (GPU vs CPU vs NPU)
    private val benchmark by lazy { Benchmark(getApplication(), vlm, npu) }
    var benchProgress by mutableStateOf<Benchmark.Progress?>(null)
        private set
    val benchRunning get() = benchProgress?.let { it.report == null } == true

    fun runBenchmark() {
        if (benchRunning) return
        speaker.stop()
        viewModelScope.launch {
            runCatching { benchmark.run { benchProgress = it } }
                .onFailure { benchProgress = Benchmark.Progress("Failed: ${it.message}", benchProgress?.rows.orEmpty(), "") }
        }
    }

    // ---------------------------------------------------------------- assisted mode (BC agents)
    private val auditStore = AuditStore(app)
    var audit by mutableStateOf(auditStore.load())
        private set
    var agentName by mutableStateOf("")
    val queue = mutableStateListOf<String>()
    var activeCustomer by mutableStateOf<String?>(null)
        private set
    private var customerCounter = 0

    fun addCustomer(label: String) {
        val l = label.trim().ifEmpty { "${t("ग्राहक", "Customer")} ${++customerCounter}" }
        if (l !in queue) queue += l
    }

    fun serve(customer: String) { activeCustomer = customer }
    fun finishCustomer() { activeCustomer?.let { queue.remove(it) }; activeCustomer = null }
    fun auditBrokenAt(): Int? = AuditChain.firstBroken(audit)

    private suspend fun record(r: CheckAgent.Result) {
        val customer = activeCustomer ?: return
        val imageHash = withContext(Dispatchers.Default) {
            val jpeg = ByteArrayOutputStream().also { r.bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            AuditChain.sha256(jpeg.toByteArray())
        }
        val v = r.verdict
        val outcome = when {
            v.errors.isNotEmpty() -> "${v.errors.size} problem(s)"
            v.warnings.isNotEmpty() -> "Re-check"
            else -> "Ready"
        }
        val engines = r.steps.filter { it.name.startsWith("Read") || it.name.startsWith("Second read") }.joinToString(" + ") { it.tool }
        val e = AuditChain.append(
            audit, System.currentTimeMillis(), agentName.ifBlank { "Agent" }, customer, r.kind.en, outcome,
            v.findings.filter { it.severity != app.pakka.core.cheque.Severity.PASS }.joinToString(",") { it.code }.ifEmpty { "all checks passed" },
            (v.figuresValue ?: v.wordsValue)?.let { "₹" + IndianAmountWords.groupIndian(it) } ?: "-",
            engines, imageHash,
        )
        withContext(Dispatchers.IO) { auditStore.append(e) }
        audit = audit + e
    }

    var screen by mutableStateOf(Screen.HOME)
        private set
    /** What's being filled or checked right now. */
    var docKind by mutableStateOf(DocKind.CHEQUE)
        private set

    // ---------------------------------------------------------------- profile (encrypted)
    private val vault = ProfileVault(app)
    /** Decrypted only after unlock; kept in memory for this session only. */
    var profile by mutableStateOf<Profile?>(null)
        private set
    var profileMessage by mutableStateOf<String?>(null)
        private set
    val hasSavedProfile get() = vault.exists()
    val canSecureProfile get() = vault.deviceSecure()

    /** Unlock with fingerprint / face / screen lock, then decrypt. */
    fun unlockProfile(activity: FragmentActivity, then: () -> Unit = {}) {
        val tryLoad = {
            runCatching { vault.load() }
                .onSuccess { profile = it; profileMessage = null; then() }
                .onFailure { profileMessage = if (it is ProfileVault.NeedsAuth) t("लॉक नहीं खुला।", "Unlock didn't complete.") else t("आपकी जानकारी नहीं खुल सकी।", "Couldn't open your details.") }
        }
        // Inside the key's 60-second window no prompt is needed.
        val quick = runCatching { vault.load() }
        if (quick.isSuccess) { profile = quick.getOrNull(); then(); return }
        Unlock.prompt(activity, onOk = { tryLoad() }, onFail = { profileMessage = it })
    }

    fun saveProfile(activity: FragmentActivity, name: String, account: String) {
        val p = Profile(name.trim(), AccountCheck.digits(account))
        val trySave = {
            runCatching { vault.save(p) }
                .onSuccess { profile = p; profileMessage = SAVED() }
                .onFailure { profileMessage = if (it is ProfileVault.NeedsAuth) t("लॉक नहीं खुला।", "Unlock didn't complete.") else t("सेव नहीं हो सका: ", "Couldn't save: ") + it.message }
        }
        if (runCatching { vault.save(p) }.isSuccess) { profile = p; profileMessage = SAVED(); return }
        Unlock.prompt(activity, onOk = { trySave() }, onFail = { profileMessage = it })
    }

    private fun SAVED() = t("सेव हो गया, इसी फ़ोन पर ताले में।", "Saved, encrypted on this phone.")

    fun deleteProfile() { vault.delete(); profile = null; profileMessage = t("इस फ़ोन से हटा दिया गया।", "Deleted from this phone.") }

    fun useProfileInGuide() {
        profile?.let { guide = guide.copy(name = it.name, account = it.account) }
    }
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
    fun setKind(k: DocKind) { docKind = k }

    /** Where a check that didn't come from the guide was started. */
    private fun checkOrigin() = when {
        activeCustomer != null -> Screen.ASSISTED
        docKind.isSlip -> Screen.SLIPS
        else -> Screen.HOME
    }

    /** Returns false when the system should handle back (we're home). */
    fun back(): Boolean {
        stopListening(); speaker.stop()
        if (screen == Screen.CHECKING) { checkJob?.cancel(); checkJob = null }
        screen = when (screen) {
            Screen.HOME -> return false
            Screen.GUIDE_ASK -> when (guide.step) {
                GuideStep.AMOUNT -> if (docKind.isSlip) Screen.SLIPS else Screen.HOME
                GuideStep.PAYEE -> { guide = guide.copy(step = GuideStep.AMOUNT, candidate = guide.amount); Screen.GUIDE_ASK }
                GuideStep.REVIEW -> { guide = guide.copy(step = GuideStep.PAYEE); Screen.GUIDE_ASK }
            }
            Screen.GUIDE_WRITE -> Screen.GUIDE_ASK
            Screen.CAMERA_CHECK -> checkOrigin()
            Screen.CHECKING, Screen.RESULT -> if (checkingAgainstGuide) Screen.GUIDE_WRITE else checkOrigin()
            Screen.EVAL, Screen.SLIPS, Screen.ASSISTED -> Screen.HOME
            Screen.PROFILE -> Screen.SLIPS
        }
        return true
    }

    fun home() { checkJob?.cancel(); checkJob = null; stopListening(); speaker.stop(); screen = Screen.HOME }

    /** Stops the mic and the "listening" animation together, so the button never looks stuck on. */
    private fun stopListening() {
        voice.stop()
        if (guide.listening) guide = guide.copy(listening = false, level = 0f, partial = "")
    }

    // ---------------------------------------------------------------- guide: ask

    fun startGuide(kind: DocKind = DocKind.CHEQUE) {
        docKind = kind
        guide = GuideState(name = profile?.name.orEmpty(), account = profile?.account.orEmpty())
        screen = Screen.GUIDE_ASK
        if (indic.isInstalled()) viewModelScope.launch { indic.warmUp() }
        when (kind) {
            DocKind.CHEQUE -> speaker.say("कितने रुपये का चेक भरना है?", "How much is the cheque for?")
            DocKind.DEPOSIT_SLIP -> speaker.say("कितने रुपये जमा करने हैं?", "How much cash are you depositing?")
            DocKind.WITHDRAWAL_SLIP -> speaker.say("कितने रुपये निकालने हैं?", "How much are you withdrawing?")
        }
    }

    /** Check a filled document of [kind] with the in-app camera. */
    fun openCameraCheck(kind: DocKind) { docKind = kind; screen = Screen.CAMERA_CHECK }

    fun listen() {
        if (guide.listening) { stopListening(); return }
        speaker.stop()
        // Amounts are heard in the chosen language; names are heard in English, as they are written on the paper.
        val language = if (guide.step == GuideStep.AMOUNT && !AppLang.english) "hi-IN" else "en-IN"
        if (!voice.isAvailable(language)) {
            guide = guide.copy(voiceError = t("इस फ़ोन में आवाज़ पहचानने की सुविधा नहीं है। कृपया लिखकर भरें।", "This phone has no speech recogniser. Please type instead."))
            return
        }
        val step = guide.step
        val started = SystemClock.elapsedRealtime()
        guide = guide.copy(listening = true, partial = "", voiceError = null)
        voice.start(language, object : VoiceInput.Listener {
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
                        voiceError = if (hit == null) t("इसमें रकम नहीं मिली। \"पाँच हज़ार\" जैसे बोलें, या लिख दें।", "Couldn't find an amount in that. Try \"five thousand\" or type it.") else null,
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
        guide = guide.copy(listening = false, voiceError = t("माइक बंद है। नीचे लिखें, या Settings → Apps → Pakka में माइक चालू करें।", "Microphone is blocked. Type below, or allow the microphone in Settings → Apps → Pakka."))
    }

    private fun confirmPrompt(v: Long) =
        speaker.say("₹${IndianAmountWords.groupIndian(v)}, ठीक है?", "Rupees ${IndianAmountWords.groupIndian(v)}. Is that right?")

    fun typeAmount(text: String) {
        val digits = text.filter { it.isDigit() }.take(11)
        guide = guide.copy(candidate = digits.toLongOrNull()?.takeIf { it > 0 }, heard = "", voiceError = null)
    }

    fun confirmAmount() {
        val c = guide.candidate ?: return
        voice.stop()
        guide = guide.copy(amount = c, step = GuideStep.PAYEE, heard = "", partial = "", listening = false)
        if (docKind.isSlip) speaker.say("अपना नाम और खाता संख्या जाँच लें।", "Check your name and account number.")
        else speaker.say("चेक किसके नाम पर है?", "Who is the cheque for?")
    }

    fun setName(text: String) { guide = guide.copy(name = text) }
    fun setAccount(text: String) { guide = guide.copy(account = text.filter { it.isDigit() }.take(18)) }

    fun confirmDetails() {
        if (guide.name.isBlank() || guide.account.length < 6) return
        guide = guide.copy(step = GuideStep.REVIEW)
        speaker.say("ठीक है। अब कैमरा पर्ची पर रखें, मैं बताऊँगी कहाँ क्या लिखना है।", "Now point the camera at the slip and I'll show you what to write where.")
    }

    fun setPayee(text: String) { guide = guide.copy(payee = text) }
    fun setDate(d: LocalDate) { guide = guide.copy(date = d) }

    fun confirmPayee() {
        if (guide.payee.isBlank()) return
        voice.stop()
        guide = guide.copy(step = GuideStep.REVIEW, listening = false)
        speaker.say("ठीक है। अब कैमरा चेक पर रखें, मैं बताऊँगी कहाँ क्या लिखना है।", "Now point the camera at the cheque and I'll show you what to write where.")
    }

    // ---------------------------------------------------------------- guide: write

    fun writeItems(): List<WriteItem> {
        val g = guide
        val amount = g.amount ?: 0
        val dateText = g.date.format(DateTimeFormatter.ofPattern("dd MM yyyy"))
        val words = "${IndianAmountWords.spell(amount)} Only"
        val figures = IndianAmountWords.forFiguresBox(amount)
        if (docKind.isSlip) return listOf(
            WriteItem(Field.DATE, dateText,
                "ऊपर दाईं ओर आज की तारीख लिखें: $dateText", "Top right, write today's date: $dateText"),
            WriteItem(Field.NAME, g.name,
                "नाम वाली लाइन पर लिखें: ${g.name}", "On the name line, write: ${g.name}"),
            WriteItem(Field.ACCOUNT, g.account.chunked(4).joinToString(" "),
                "खाता संख्या के बॉक्स में हर बॉक्स में एक अंक लिखें।", "In the account boxes, write one digit per box."),
            WriteItem(Field.FIGURES, figures,
                "₹ वाले बॉक्स में लिखें: ${IndianAmountWords.groupIndian(amount)}, और आख़िर में स्लैश डैश।", "In the rupee box, write: $figures"),
            WriteItem(Field.WORDS, words,
                "Rupees वाली लाइन पर अंग्रेज़ी में लिखें: $words", "On the Rupees line, write: $words"),
            WriteItem(Field.SIGNATURE, t("यहाँ साइन करें", "Sign here"),
                "नीचे दाईं ओर हस्ताक्षर करें। कभी भी खाली पर्ची पर साइन न करें।",
                "Sign at the bottom right. Never sign a blank slip, whoever asks."),
        )
        return listOf(
            WriteItem(Field.DATE, dateText,
                "ऊपर दाईं ओर तारीख के डिब्बों में लिखें: $dateText",
                "Top right, in the date boxes, write: $dateText"),
            WriteItem(Field.PAYEE, g.payee,
                "Pay वाली लाइन पर नाम लिखें: ${g.payee}",
                "On the Pay line, write: ${g.payee}"),
            WriteItem(Field.WORDS, words,
                "Rupees वाली लाइन पर अंग्रेज़ी में लिखें: $words",
                "On the Rupees line, write: $words"),
            WriteItem(Field.FIGURES, figures,
                "₹ वाले बॉक्स में लिखें: ${IndianAmountWords.groupIndian(amount)}, और आख़िर में स्लैश डैश।",
                "In the rupee box, write: $figures"),
            WriteItem(Field.SIGNATURE, t("यहाँ साइन करें", "Sign here"),
                "नीचे दाईं ओर हस्ताक्षर करें। कभी भी खाली चेक पर साइन न करें।",
                "Sign at the bottom right. Never sign a blank cheque, whoever asks."),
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

    private fun expected() = guide.amount?.let { Expected(it, if (docKind.isSlip) null else guide.payee.ifBlank { null }, guide.date) }

    // ---------------------------------------------------------------- check

    fun check(source: ImageSource, fromGuide: Boolean, kind: DocKind? = null) {
        if (kind != null) docKind = kind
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
                // In Fill mode the slip is checked against the details being written, even if not saved.
                val against = if (docKind.isSlip && fromGuide && profile == null && guide.account.isNotBlank())
                    Profile(guide.name, guide.account) else profile
                val r = agent.run(source, if (fromGuide) expected() else null, t, kind = docKind, profile = if (docKind.isSlip) against else null)
                ensureActive()   // the user left, or started another check, while this one was reading
                result = r
                record(r)
                screen = Screen.RESULT
                speaker.say(r.summaryHi, r.summaryEn)
            } catch (e: CancellationException) {
                throw e
            } catch (e: DocumentNotVisibleException) {
                val en = "Can't see a ${e.kind.en.lowercase()} in this picture. Fill the frame with it, in good light, and try again."
                val seen = if (e.kind.isSlip) "रही" else "रहा"   // पर्ची is feminine, चेक masculine
                val hi = "${e.kind.hi} साफ़ नज़र नहीं आ $seen है। रोशनी में, पूरे फ़्रेम में रखकर फिर से कोशिश करें।"
                checkError = t(hi, en)
                speaker.say(hi, en)
            } catch (e: OutOfMemoryError) {
                checkError = t("यह फ़ोटो फ़ोन की मेमोरी के लिए बहुत बड़ी है। डॉक्यूमेंट स्कैनर या छोटी फ़ोटो से कोशिश करें।", "This photo is too large for the phone's memory. Try the document scanner or a smaller photo.")
            } catch (e: Throwable) {
                checkError = e.message ?: t("यह फ़ोटो पढ़ी नहीं जा सकी।", "Couldn't read this image.")
            }
        }
    }

    // ---------------------------------------------------------------- evaluation

    fun runEval() {
        if (evalProgress?.let { it.report == null } == true) return
        speaker.stop()
        viewModelScope.launch { evalRunner.run { evalProgress = it } }
    }

    override fun onCleared() {
        voice.stop()
        speaker.shutdown()
        reader.close()
        vlm.close()
        npu.close()
        indic.close()
    }
}
