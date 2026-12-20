package app.pakka

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.pakka.core.voice.ClipScript
import app.pakka.core.voice.SpokenCatalog
import app.pakka.voice.NaturalVoice
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.DataOutputStream
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Records the clip voice with the bundled Supertonic model (tools/record_clips.sh runs this).
 * Skipped unless asked for with `-e record true`, because it takes minutes.
 */
@RunWith(AndroidJUnit4::class)
class RecordClipsTest {

    @Test fun recordEveryClip() = runBlocking<Unit> {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue("Run with -e record true", args.getString("record") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val voice = NaturalVoice(context)
        assumeTrue("Run tools/fetch_voice.sh first", voice.isAvailable)

        val out = File(context.getExternalFilesDir(null), "clips").apply { deleteRecursively(); mkdirs() }
        val texts = SpokenCatalog.recordings().sorted()
        Log.i(TAG, "Recording ${texts.size} clips")
        val index = StringBuilder()
        val t0 = System.currentTimeMillis()
        texts.forEachIndexed { i, text ->
            val samples = trim(voice.speech(text))
            val name = ClipScript.fileName(text)
            writeWav(File(out, "$name.wav"), samples, NaturalVoice.SAMPLE_RATE)
            index.append(name).append('\t').append(text).append('\n')
            if (i % 50 == 0) Log.i(TAG, "$i/${texts.size} after ${(System.currentTimeMillis() - t0) / 1000} s")
        }
        File(out, "index.txt").writeText(index.toString())
        voice.shutdown()
        Log.i(TAG, "Recorded ${texts.size} clips in ${(System.currentTimeMillis() - t0) / 1000} s")
    }

    /** Cut leading and trailing silence, keeping a short margin so words don't start abruptly. */
    private fun trim(s: FloatArray): FloatArray {
        val loud = 0.015f
        val first = s.indexOfFirst { abs(it) > loud }.takeIf { it >= 0 } ?: return s
        val last = s.indexOfLast { abs(it) > loud }
        val margin = NaturalVoice.SAMPLE_RATE * 25 / 1000
        return s.copyOfRange((first - margin).coerceAtLeast(0), (last + margin).coerceAtMost(s.size))
    }

    private fun writeWav(file: File, samples: FloatArray, rate: Int) {
        DataOutputStream(file.outputStream().buffered()).use { o ->
            fun le32(v: Int) { o.write(v and 0xff); o.write(v shr 8 and 0xff); o.write(v shr 16 and 0xff); o.write(v shr 24 and 0xff) }
            fun le16(v: Int) { o.write(v and 0xff); o.write(v shr 8 and 0xff) }
            val bytes = samples.size * 2
            o.writeBytes("RIFF"); le32(36 + bytes); o.writeBytes("WAVE")
            o.writeBytes("fmt "); le32(16); le16(1); le16(1); le32(rate); le32(rate * 2); le16(2); le16(16)
            o.writeBytes("data"); le32(bytes)
            for (x in samples) le16((x.coerceIn(-1f, 1f) * 32767f).roundToInt())
        }
    }

    private companion object { const val TAG = "RecordClips" }
}
