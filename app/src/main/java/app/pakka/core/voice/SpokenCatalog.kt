package app.pakka.core.voice

import app.pakka.core.amount.IndianAmountWords
import app.pakka.core.cheque.ChequeReading
import app.pakka.core.cheque.ChequeRules
import app.pakka.core.cheque.DocKind
import app.pakka.core.cheque.Expected
import app.pakka.core.cheque.Verdict
import app.pakka.core.slip.Profile
import app.pakka.core.slip.SlipRules
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Everything Pakka says aloud, so that the clip voice can be recorded ahead of time.
 *
 * Rule findings come from running the real rule engines over many example readings; prompts are the
 * app's own lines. [lines] is made twice with different numbers, dates and names: a piece that is the
 * same both times never changes and is recorded whole, the rest is stitched from phrases and number words.
 * Lines that change here must change in AppViewModel too (the build check scans it for prompts).
 */
object SpokenCatalog {

    private class Values(
        val today: LocalDate, val amount: Long, val other: Long, val big: Long,
        val payee: String, val otherPayee: String, val name: String, val otherName: String,
        val account: String, val nearAccount: String, val otherAccount: String,
        val stale: LocalDate, val postDated: LocalDate, val notToday: LocalDate,
    )

    private val VARIANTS = listOf(
        Values(LocalDate.of(2026, 12, 15), 47_850, 47_580, 75_000, "Ramesh Traders", "Mahesh Stores", "Ramesh Kumar", "Suresh Yadav",
            "30124567890", "30124567899", "99887766554", LocalDate.of(2026, 8, 15), LocalDate.of(2027, 3, 15), LocalDate.of(2026, 12, 14)),
        Values(LocalDate.of(2025, 3, 10), 12_345, 12_354, 99_999, "Sunita Devi", "Kavita Enterprises", "Sunita Sharma", "Anil Verma",
            "55551234567", "55551234576", "11112222333", LocalDate.of(2024, 11, 1), LocalDate.of(2025, 4, 20), LocalDate.of(2025, 3, 9)),
    )

    private val BOXES = DateTimeFormatter.ofPattern("ddMMyyyy")

    /** Every line Pakka can say, made with one set of example values. */
    fun lines(variant: Int = 0): List<String> {
        val v = VARIANTS[variant]
        val out = linkedSetOf<String>()
        for ((r, kind) in verdicts(v)) {
            out += r.findings.map { it.hi }
            out += summary(r, kind)
        }
        out += prompts(v)
        return out.toList()
    }

    /** Finding codes the example readings reach; the build check compares them with the rule engines. */
    fun findingCodes(): Set<String> = VARIANTS.flatMap { v -> verdicts(v).flatMap { (r, _) -> r.findings.map { it.code } } }.toSet()

    private fun verdicts(v: Values): List<Pair<Verdict, DocKind>> {
        val out = mutableListOf<Pair<Verdict, DocKind>>()
        for (reading in readings(v, slip = false)) for (expected in expectations(v)) {
            out += ChequeRules.evaluate(reading, v.today, expected) to DocKind.CHEQUE
        }
        val me = Profile(v.name, v.account)
        for (kind in listOf(DocKind.DEPOSIT_SLIP, DocKind.WITHDRAWAL_SLIP)) for (reading in readings(v, slip = true)) {
            for (profile in listOf(null, me)) out += SlipRules.evaluate(reading, kind, v.today, profile) to kind
        }
        return out
    }

    /** What has to be recorded for the clip voice to say every line in [lines]. */
    fun recordings(): Set<String> {
        val a = lines(0).flatMap(ClipScript::pieces).toSet()
        val b = lines(1).flatMap(ClipScript::pieces).toSet()
        val whole = a intersect b
        fun phrases(pieces: Set<String>) = pieces.filter { it !in whole }
            .flatMap(ClipScript::split).filterIsInstance<ClipScript.Seg.Clip>().map { it.text }
            .filterNot(ClipScript::isNumberWord).toSet()
        // A phrase in only one set holds a name or other value that changes, so it can't be recorded.
        return whole + (phrases(a) intersect phrases(b)) + ClipScript.hindiNumberWords + ClipScript.englishNumberWords
    }

    /** As CheckAgent.summarise. */
    private fun summary(v: Verdict, kind: DocKind): String = when {
        v.errors.isEmpty() && v.warnings.isEmpty() -> "${kind.hi} ${if (kind.isSlip) "पक्की" else "पक्का"} है। बैंक में देने के लिए तैयार है।"
        v.errors.isNotEmpty() -> "${v.errors.size} गड़बड़ी मिली। ${v.errors.first().hi}"
        else -> "एक बार जाँच लें। ${v.warnings.first().hi}"
    }

    private fun expectations(v: Values) = listOf(null, Expected(v.amount, v.payee, v.today), Expected(v.other, v.otherPayee, v.today))

    private fun readings(v: Values, slip: Boolean): List<ChequeReading> {
        val dates = listOf(null, "garbled", v.today.format(BOXES), v.stale.format(BOXES), v.postDated.format(BOXES), v.notToday.format(BOXES))
        val words = "${IndianAmountWords.spell(v.amount)} Only"
        val figures = "${IndianAmountWords.groupIndian(v.amount)}/-"
        val otherFigures = "${IndianAmountWords.groupIndian(v.other)}/-"
        val guessedFigures = otherFigures.replaceFirst('1', 'l').replaceFirst('5', 'S').replaceFirst('0', 'O')
        // words, second reader, figures
        val amounts = listOf(
            Triple(null, null, null),
            Triple(words, null, figures),
            Triple(words, null, otherFigures),
            Triple(words, null, guessedFigures),
            Triple(words, null, "abc"),
            Triple("xyz qwe", null, figures),
            Triple(words, null, v.amount.toString()),
            Triple(words, "${IndianAmountWords.spell(v.other)} Only", figures),
            Triple("${IndianAmountWords.spell(v.big)} Only", null, "${IndianAmountWords.groupIndian(v.big)}/-"),
        )
        val out = mutableListOf<ChequeReading>()
        for (date in dates) for ((w, second, f) in amounts) for (ink in listOf(0f, 0.02f)) {
            if (!slip) {
                for (payee in listOf(null, v.payee)) out += ChequeReading(date, payee, w, f, ink, wordsSecondText = second)
            } else {
                // One wrong digit ("अंक 11"), two swapped ("अंक 6 और 7") and three wrong ("अंक 2, 3 और 4" or "2 और 3 और 4").
                val swapped = v.account.toCharArray().also { a -> val t = a[5]; a[5] = a[6]; a[6] = t }.concatToString()
                val threeWrong = v.account.substring(0, 1) + "999" + v.account.substring(4)
                for (account in listOf(null, v.account, v.nearAccount, swapped, threeWrong, v.otherAccount)) for (name in listOf(null, v.name, v.otherName)) {
                    out += ChequeReading(date, null, w, f, ink, wordsSecondText = second, nameText = name, accountText = account)
                }
            }
        }
        return out
    }

    /** The app's own prompts, as in AppViewModel. */
    private fun prompts(v: Values): List<String> {
        val groupIndian = IndianAmountWords.groupIndian(v.amount)
        val dateText = v.today.format(DateTimeFormatter.ofPattern("dd MM yyyy"))
        val words = "${IndianAmountWords.spell(v.amount)} Only"
        return listOf(
            "कितने रुपये का चेक भरना है?",
            "कितने रुपये जमा करने हैं?",
            "कितने रुपये निकालने हैं?",
            "₹$groupIndian, ठीक है?",
            "अपना नाम और खाता संख्या जाँच लें।",
            "चेक किसके नाम पर है?",
            "ठीक है। अब कैमरा पर्ची पर रखें, मैं बताऊँगी कहाँ क्या लिखना है।",
            "ठीक है। अब कैमरा चेक पर रखें, मैं बताऊँगी कहाँ क्या लिखना है।",
            // Fill guide, slips
            "ऊपर दाईं ओर आज की तारीख लिखें: $dateText",
            "नाम वाली लाइन पर लिखें: ${v.name}",
            "खाता संख्या के बॉक्स में हर बॉक्स में एक अंक लिखें।",
            "₹ वाले बॉक्स में लिखें: $groupIndian, और आख़िर में स्लैश डैश।",
            "Rupees वाली लाइन पर अंग्रेज़ी में लिखें: $words",
            "नीचे दाईं ओर हस्ताक्षर करें। कभी भी खाली पर्ची पर साइन न करें।",
            // Fill guide, cheques
            "ऊपर दाईं ओर तारीख के डिब्बों में लिखें: $dateText",
            "Pay वाली लाइन पर नाम लिखें: ${v.payee}",
            "नीचे दाईं ओर हस्ताक्षर करें। कभी भी खाली चेक पर साइन न करें।",
            // No document in the picture
            "चेक साफ़ नज़र नहीं आ रहा है। रोशनी में, पूरे फ़्रेम में रखकर फिर से कोशिश करें।",
            "नकद जमा पर्ची साफ़ नज़र नहीं आ रही है। रोशनी में, पूरे फ़्रेम में रखकर फिर से कोशिश करें।",
            "निकासी पर्ची साफ़ नज़र नहीं आ रही है। रोशनी में, पूरे फ़्रेम में रखकर फिर से कोशिश करें।",
        )
    }
}
