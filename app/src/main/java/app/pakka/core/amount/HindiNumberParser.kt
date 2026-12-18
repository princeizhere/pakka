package app.pakka.core.amount

/**
 * Turns a spoken amount into rupees. Handles what Indian speech recognisers actually return:
 *  - Devanagari:   "सैंतालीस हज़ार आठ सौ पचास"
 *  - Hinglish:     "saintalis hazaar aath sau pachaas"
 *  - mixed digits: "47 हज़ार 850", "47,850", "1.5 lakh"
 *  - fractional idioms: "साढ़े तीन हज़ार" (3,500), "डेढ़ लाख" (1,50,000), "ढाई सौ" (250),
 *    "सवा दो हज़ार" (2,250), "पौने पाँच सौ" (475)
 *  - English number words, since people code-switch mid-sentence.
 *
 * Hindi numbers 1–99 are irregular (no tens+units rule), so they are a lookup table.
 */
object HindiNumberParser {

    data class Result(val value: Long?, val unknownTokens: List<String>)

    internal val DEVANAGARI_1_TO_99 = listOf(
        "एक", "दो", "तीन", "चार", "पांच", "छह", "सात", "आठ", "नौ", "दस",
        "ग्यारह", "बारह", "तेरह", "चौदह", "पंद्रह", "सोलह", "सत्रह", "अठारह", "उन्नीस", "बीस",
        "इक्कीस", "बाईस", "तेईस", "चौबीस", "पच्चीस", "छब्बीस", "सत्ताईस", "अट्ठाईस", "उनतीस", "तीस",
        "इकतीस", "बत्तीस", "तैंतीस", "चौंतीस", "पैंतीस", "छत्तीस", "सैंतीस", "अड़तीस", "उनतालीस", "चालीस",
        "इकतालीस", "बयालीस", "तैंतालीस", "चौवालीस", "पैंतालीस", "छियालीस", "सैंतालीस", "अड़तालीस", "उनचास", "पचास",
        "इक्यावन", "बावन", "तिरेपन", "चौवन", "पचपन", "छप्पन", "सत्तावन", "अट्ठावन", "उनसठ", "साठ",
        "इकसठ", "बासठ", "तिरेसठ", "चौंसठ", "पैंसठ", "छियासठ", "सड़सठ", "अड़सठ", "उनहत्तर", "सत्तर",
        "इकहत्तर", "बहत्तर", "तिहत्तर", "चौहत्तर", "पचहत्तर", "छिहत्तर", "सतहत्तर", "अठहत्तर", "उन्यासी", "अस्सी",
        "इक्यासी", "बयासी", "तिरासी", "चौरासी", "पचासी", "छियासी", "सत्तासी", "अट्ठासी", "नवासी", "नब्बे",
        "इक्यानवे", "बानवे", "तिरानवे", "चौरानवे", "पचानवे", "छियानवे", "सत्तानवे", "अट्ठानवे", "निन्यानवे",
    )

    private val ROMAN_1_TO_99 = listOf(
        "ek", "do", "teen", "char", "paanch", "chhah", "saat", "aath", "nau", "das",
        "gyarah", "barah", "terah", "chaudah", "pandrah", "solah", "satrah", "atharah", "unnis", "bees",
        "ikkis", "bais", "teis", "chaubis", "pachchis", "chhabbis", "sattais", "atthais", "untis", "tees",
        "iktis", "battis", "taintis", "chauntis", "paintis", "chhattis", "saintis", "adtis", "untalis", "chalis",
        "iktalis", "bayalis", "taintalis", "chauvalis", "paintalis", "chhiyalis", "saintalis", "adtalis", "unchas", "pachas",
        "ikyavan", "bavan", "tirepan", "chauvan", "pachpan", "chhappan", "sattavan", "atthavan", "unsath", "saath",
        "iksath", "basath", "tiresath", "chaunsath", "painsath", "chhiyasath", "sadsath", "adsath", "unhattar", "sattar",
        "ikhattar", "bahattar", "tihattar", "chauhattar", "pachhattar", "chhihattar", "satahattar", "athahattar", "unyasi", "assi",
        "ikyasi", "bayasi", "tirasi", "chaurasi", "pachasi", "chhiyasi", "sattasi", "atthasi", "navasi", "nabbe",
        "ikyanve", "baanve", "tiranve", "chauranve", "pachanve", "chhiyanve", "sattanve", "atthanve", "ninyanve",
    )

    /** Common alternative spellings the recogniser produces. */
    private val EXTRA_DEVANAGARI = mapOf(
        "पाँच" to 5, "पांच" to 5, "छः" to 6, "छे" to 6, "छै" to 6, "पन्द्रह" to 15, "अठ्ठाईस" to 28,
        "अठाईस" to 28, "अड़तीस" to 38, "अड़तालीस" to 48, "अठ्ठावन" to 58, "अठ्ठासी" to 88,
        "चवालीस" to 44, "छयालीस" to 46, "सैंतालिस" to 47, "उन्नचास" to 49, "इकावन" to 51,
        "तिरपन" to 53, "चव्वन" to 54, "उनसाठ" to 59, "तिरसठ" to 63, "चौसठ" to 64, "पैसठ" to 65,
        "सरसठ" to 67, "इकहतर" to 71, "बहतर" to 72, "तिहतर" to 73, "चौहतर" to 74, "पचहतर" to 75,
        "छियतर" to 76, "सतहतर" to 77, "अठहतर" to 78, "उनासी" to 79, "नवासी" to 89, "बानबे" to 92,
        "निन्यानबे" to 99, "शून्य" to 0, "जीरो" to 0,
    )
    private val EXTRA_ROMAN = mapOf(
        "paanch" to 5, "panch" to 5, "chhe" to 6, "che" to 6, "chah" to 6, "chheh" to 6, "sat" to 7,
        "aat" to 8, "athh" to 8, "dus" to 10, "gyara" to 11, "bara" to 12, "pandra" to 15, "sola" to 16,
        "athara" to 18, "unees" to 19, "bis" to 20, "pachees" to 25, "pachis" to 25, "tis" to 30,
        "chaalis" to 40, "saintalees" to 47, "pachaas" to 50, "sath" to 60,
        "sattar" to 70, "assee" to 80, "nabbe" to 90, "nabe" to 90,
    )

    private val SCALE_WORDS = mapOf(
        "सौ" to 100L, "सो" to 100L, "sau" to 100L, "so" to 100L, "sow" to 100L,
        "हजार" to 1_000L, "हज़ार" to 1_000L, "hazar" to 1_000L, "hazaar" to 1_000L, "hajar" to 1_000L,
        "hajaar" to 1_000L, "hazzar" to 1_000L,
        "लाख" to 100_000L, "लाख़" to 100_000L, "lakh" to 100_000L, "lac" to 100_000L, "lakhs" to 100_000L, "laakh" to 100_000L,
        "करोड़" to 10_000_000L, "करोड" to 10_000_000L, "crore" to 10_000_000L, "karod" to 10_000_000L, "karor" to 10_000_000L,
    )

    private val MODIFIERS = mapOf(
        "साढ़े" to NumberAccumulator.Modifier.SADHE, "साढे" to NumberAccumulator.Modifier.SADHE,
        "sadhe" to NumberAccumulator.Modifier.SADHE, "saadhe" to NumberAccumulator.Modifier.SADHE, "sade" to NumberAccumulator.Modifier.SADHE,
        "डेढ़" to NumberAccumulator.Modifier.DEDH, "डेढ" to NumberAccumulator.Modifier.DEDH, "dedh" to NumberAccumulator.Modifier.DEDH, "derh" to NumberAccumulator.Modifier.DEDH,
        "ढाई" to NumberAccumulator.Modifier.DHAI, "dhai" to NumberAccumulator.Modifier.DHAI, "dhaai" to NumberAccumulator.Modifier.DHAI,
        "सवा" to NumberAccumulator.Modifier.SAWA, "sawa" to NumberAccumulator.Modifier.SAWA, "sava" to NumberAccumulator.Modifier.SAWA,
        "पौने" to NumberAccumulator.Modifier.PAUNE, "paune" to NumberAccumulator.Modifier.PAUNE, "pone" to NumberAccumulator.Modifier.PAUNE,
    )

    private val DEVANAGARI_NUMBERS: Map<String, Int> by lazy {
        val m = HashMap<String, Int>()
        DEVANAGARI_1_TO_99.forEachIndexed { i, w -> m[normalize(w)] = i + 1 }
        EXTRA_DEVANAGARI.forEach { (w, v) -> m[normalize(w)] = v }
        m
    }
    private val ROMAN_NUMBERS: Map<String, Int> by lazy {
        val m = HashMap<String, Int>()
        ROMAN_1_TO_99.forEachIndexed { i, w -> m[w] = i + 1 }
        m.putAll(EXTRA_ROMAN)
        m
    }
    private val SCALES_NORMALIZED by lazy { SCALE_WORDS.mapKeys { normalize(it.key) } }
    private val MODIFIERS_NORMALIZED by lazy { MODIFIERS.mapKeys { normalize(it.key) } }

    fun parse(text: String?): Result {
        if (text.isNullOrBlank()) return Result(null, emptyList())
        val acc = NumberAccumulator()
        val unknown = mutableListOf<String>()

        val tokens = normalize(text)
            .replace(Regex("(?<=\\d),(?=\\d)"), "")   // 47,850 -> 47850
            .replace("₹", " ")
            .replace(Regex("(?<!\\d)\\.|\\.(?!\\d)"), " ")  // keep the dot only inside 1.5
            .replace(Regex("[/\\-–,?!।]"), " ")
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }

        for (tok in tokens) {
            tok.toDoubleOrNull()?.let { acc.addValue(it); continue }
            SCALES_NORMALIZED[tok]?.let { acc.scale(it); continue }
            MODIFIERS_NORMALIZED[tok]?.let { acc.setModifier(it); continue }
            DEVANAGARI_NUMBERS[tok]?.let { acc.addValue(it.toDouble()); continue }
            if (tok.first().isLatinLetter()) {
                Fuzzy.closest(tok, ROMAN_NUMBERS)?.let { acc.addValue(it.second.toDouble()); continue }
                Fuzzy.closest(tok, EnglishAmountParser.UNITS)?.let { acc.addValue(it.second.toDouble()); continue }
                Fuzzy.closest(tok, EnglishAmountParser.SCALES)?.let { acc.scale(it.second); continue }
            }
            unknown += tok   // filler like "रुपये", "जमा", "करने", "hain" is simply ignored
        }
        return Result(acc.result(), unknown)
    }

    /** Lower-case, strip nukta and joiners, unify chandrabindu with anusvara. */
    internal fun normalize(s: String): String = s.lowercase()
        .replace("़", "")          // nukta
        .replace("ँ", "ं")    // chandrabindu -> anusvara
        .replace("‍", "").replace("‌", "")
        .trim()

    private fun Char.isLatinLetter() = this in 'a'..'z'
}
