package app.pakka.core

import app.pakka.core.cheque.Field
import app.pakka.core.voice.ClipScript
import app.pakka.core.voice.ClipScript.Seg
import app.pakka.core.voice.SpokenCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * The clip voice and its build check. If a check here fails after you add or change a spoken line,
 * re-record the clips with tools/record_clips.sh.
 */
class ClipVoiceTest {

    private val clipIndex = File("src/main/assets/voice_clips/index.txt")

    @Test fun numbersAreStitchedFromWords() {
        val piece = ClipScript.pieces("शब्दों में ₹47,850 लिखा है।").single()
        assertEquals(
            listOf("शब्दों में", "सैंतालीस", "हज़ार", "आठ", "सौ", "पचास", "रुपये लिखा है।"),
            ClipScript.split(piece).filterIsInstance<Seg.Clip>().map { it.text },
        )
    }

    @Test fun aColonEndsAPhraseSoNamesStandAlone() {
        val parts = ClipScript.split(ClipScript.pieces("Pay वाली लाइन पर नाम लिखें: Ramesh Traders").single())
        assertEquals(listOf("Pay वाली लाइन पर नाम लिखें:", "Ramesh Traders"), parts.filterIsInstance<Seg.Clip>().map { it.text })
    }

    @Test fun englishAmountWordsAreNumberWords() {
        val parts = ClipScript.split("लिखें: Forty Seven Thousand Eight Hundred Fifty Only").filterIsInstance<Seg.Clip>().map { it.text }
        assertEquals(listOf("लिखें:", "Forty", "Seven", "Thousand", "Eight", "Hundred", "Fifty", "Only"), parts)
    }

    /** Build check: every finding the rule engines can give is in the catalogue the clips are recorded from. */
    @Test fun catalogueReachesEveryFinding() {
        val inCode = File("src/main/java/app/pakka/core").walk().filter { it.extension == "kt" }
            .flatMap { Regex("""Finding\("([A-Z_]+)"""").findAll(it.readText()).map { m -> m.groupValues[1] } }.toSet()
        val missing = inCode - SpokenCatalog.findingCodes()
        assertTrue("Add example readings to SpokenCatalog for: $missing", missing.isEmpty())
    }

    /**
     * Build check: every Hindi word written in the rule engines is said somewhere in the catalogue. Catches a
     * sentence part that only some readings produce, such as the "और" joining two wrong account digits.
     * Only files that make findings: the number parser's words are what people say to Pakka, not what it says.
     */
    @Test fun everyHindiWordInTheRulesIsSaid() {
        // Field names ("किसको") label the screen and are never spoken.
        val said = (SpokenCatalog.lines(0) + SpokenCatalog.lines(1) + Field.entries.map { it.hi }).flatMap { words(it) }.toSet()
        val literal = Regex(""""((?:[^"\\\n]|\\.)*)"""")
        val missing = File("src/main/java/app/pakka/core").walk().filter { it.extension == "kt" && "/voice/" !in it.path && "Finding(" in it.readText() }
            .flatMap { f -> literal.findAll(f.readText()).map { it.groupValues[1] }.flatMap { s -> words(s.replace(Regex("""\$\{[^}]*}|\$\w+"""), " ")).map { w -> "$w (${f.name})" } } }
            .filter { it.substringBefore(" (") !in said }.toSortedSet()
        assertTrue("Hindi words in the rules that no catalogue line says (add readings to SpokenCatalog): $missing", missing.isEmpty())
    }

    private fun words(s: String) = Regex("[\\u0900-\\u097F]+").findAll(s).map { it.value }.toList()

    /** Build check: every fixed line the app speaks is in the catalogue. */
    @Test fun catalogueHasEveryPrompt() {
        val source = File("src/main/java/app/pakka/ui/AppViewModel.kt").readText()
        val prompts = Regex("""speaker\.say\("([^"$]+)"""").findAll(source).map { it.groupValues[1] }.toList()
        assertTrue(prompts.isNotEmpty())
        val missing = prompts - SpokenCatalog.lines().toSet()
        assertTrue("Add to SpokenCatalog.prompts: $missing", missing.isEmpty())
    }

    /** Build check: the recorded clips cover everything the catalogue says has to be recorded. */
    @Test fun clipsAreRecordedForEverything() {
        assumeTrue("No clip voice in this build", clipIndex.exists())
        val recorded = clipIndex.readLines().mapNotNull { it.substringAfter('\t', "").takeIf(String::isNotEmpty) }.toSet()
        val missing = SpokenCatalog.recordings() - recorded
        assertTrue("${missing.size} lines aren't recorded, run tools/record_clips.sh: ${missing.take(5)}", missing.isEmpty())
        val files = clipIndex.parentFile!!.list()!!.filter { it.endsWith(".ogg") }.map { it.removeSuffix(".ogg") }.toSet()
        val noFile = clipIndex.readLines().map { it.substringBefore('\t') }.filter { it.isNotEmpty() && it !in files }
        assertTrue("Clips listed but missing: ${noFile.take(5)}", noFile.isEmpty())
    }
}
