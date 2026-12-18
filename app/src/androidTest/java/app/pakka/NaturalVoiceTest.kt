package app.pakka

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.pakka.core.voice.HindiSpeech
import app.pakka.voice.NaturalVoice
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/** The bundled Hindi voice must keep ahead of its own playback, or Pakka would stutter mid-sentence. */
@RunWith(AndroidJUnit4::class)
class NaturalVoiceTest {

    @Test fun speaksFasterThanRealTime() = runBlocking {
        val voice = NaturalVoice(InstrumentationRegistry.getInstrumentation().targetContext)
        assumeTrue("Run tools/fetch_voice.sh to bundle the voice", voice.isAvailable)
        val loading = System.currentTimeMillis()
        voice.speech("ठीक है।")
        Log.i("NaturalVoiceTest", "load + first words: ${System.currentTimeMillis() - loading} ms")

        val line = "शब्दों में ₹47,850 और अंकों में ₹47,580 लिखा है। बैंक ऐसा चेक लौटा देता है, और काट-छाँट मान्य नहीं है। नया चेक लें।"
        var audioMs = 0L
        var workMs = 0L
        for (piece in HindiSpeech.pieces(HindiSpeech.speakable(line))) {
            val t0 = System.currentTimeMillis()
            val samples = voice.speech(piece)
            val took = System.currentTimeMillis() - t0
            val length = samples.size * 1000L / NaturalVoice.SAMPLE_RATE
            Log.i("NaturalVoiceTest", "$length ms of speech in $took ms: $piece")
            assertTrue("silent: $piece", samples.maxOf { abs(it) } > 0.05f)
            audioMs += length
            workMs += took
        }
        voice.shutdown()
        assertTrue("$audioMs ms of speech took $workMs ms", workMs < audioMs)
    }
}
