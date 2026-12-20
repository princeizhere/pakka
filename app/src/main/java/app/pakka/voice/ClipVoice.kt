package app.pakka.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaDataSource
import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.Log
import app.pakka.core.voice.ClipScript
import app.pakka.core.voice.ClipScript.Seg
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.ByteOrder

/**
 * Pakka's Hindi voice from clips recorded ahead of time with the same Supertonic voice
 * (see [ClipScript] and SpokenCatalog). A few MB of Opus instead of a 124 MB model, nothing to load,
 * and no model running on the phone. A line with anything that wasn't recorded, such as a name, is
 * handed back through `onFailure` so the phone's own voice can say it.
 */
class ClipVoice(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile private var speaking: Job? = null

    /** Recording key -> clip file name. */
    private val index: Map<String, String> by lazy {
        runCatching {
            context.assets.open("$DIR/index.txt").bufferedReader().readLines().mapNotNull { line ->
                val tab = line.indexOf('\t')
                if (tab <= 0) null else ClipScript.key(line.substring(tab + 1)) to line.substring(0, tab)
            }.toMap()
        }.getOrDefault(emptyMap())
    }

    /** Recently used clips, decoded. Prompts and number words repeat, so most lines start at once. */
    private val decoded = object : LinkedHashMap<String, FloatArray>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, FloatArray>) = size > CACHED_CLIPS
    }

    val isAvailable: Boolean get() = index.isNotEmpty()

    /** The clips and pauses for [line], or null if any part of it wasn't recorded. */
    fun plan(line: String): List<Seg>? {
        val out = mutableListOf<Seg>()
        for ((i, piece) in ClipScript.pieces(line).withIndex()) {
            if (i > 0) out += Seg.Pause(PIECE_PAUSE_MS)
            if (piece in index) { out += Seg.Clip(piece); continue }
            val parts = ClipScript.split(piece)
            val missing = parts.filterIsInstance<Seg.Clip>().firstOrNull { it.text !in index }
            if (missing != null) {
                Log.i(TAG, "Not recorded: \"${missing.text}\" in \"$piece\"")
                return null
            }
            parts.forEachIndexed { j, s ->
                if (j > 0 && s is Seg.Clip && parts[j - 1] is Seg.Clip) out += Seg.Pause(WORD_GAP_MS)
                out += s
            }
        }
        return out.takeIf { it.any { s -> s is Seg.Clip } }
    }

    /** Speak [line], cutting off whatever is being said. [onFailure] runs if it can't be said from clips. */
    fun say(line: String, onFailure: () -> Unit) {
        val plan = plan(line)
        val previous = speaking
        previous?.cancel()
        if (plan == null) { onFailure(); return }
        speaking = scope.launch {
            previous?.join()
            var started = false
            runCatching {
                val t0 = System.nanoTime()
                val audio = render(plan)
                Log.i(TAG, "${audio.size * 1000L / SAMPLE_RATE} ms of speech ready in ${(System.nanoTime() - t0) / 1_000_000} ms")
                started = true
                play(audio)
            }.onFailure {
                currentCoroutineContext().ensureActive()   // stopped on purpose
                Log.w(TAG, "Couldn't speak from clips", it)
                if (!started) withContext(Dispatchers.Main) { onFailure() }
            }
        }
    }

    fun stop() { speaking?.cancel() }

    fun shutdown() { speaking?.cancel() }

    private fun render(plan: List<Seg>): FloatArray {
        val parts = plan.map { s ->
            when (s) {
                is Seg.Clip -> clip(index.getValue(s.text))
                is Seg.Pause -> FloatArray(SAMPLE_RATE * s.ms / 1000)
            }
        }
        val out = FloatArray(parts.sumOf { it.size })
        var at = 0
        for (p in parts) { p.copyInto(out, at); at += p.size }
        return out
    }

    private fun clip(name: String): FloatArray =
        synchronized(decoded) { decoded[name] } ?: decode(name).also { synchronized(decoded) { decoded[name] = it } }

    /** Opus in Ogg from the APK's assets, to 48 kHz mono samples between -1 and 1. */
    private fun decode(name: String): FloatArray {
        val bytes = context.assets.open("$DIR/$name.ogg").use { it.readBytes() }
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(BytesSource(bytes))
            extractor.selectTrack(0)
            val format = extractor.getTrackFormat(0)
            val codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            try {
                codec.configure(format, null, null, 0)
                codec.start()
                val samples = ShortList()
                val info = MediaCodec.BufferInfo()
                var inputDone = false
                var rate = SAMPLE_RATE
                var channels = 1
                var rounds = 0
                while (true) {
                    check(++rounds < MAX_DECODE_ROUNDS) { "Decoder stalled on clip $name" }
                    if (!inputDone) {
                        val i = codec.dequeueInputBuffer(TIMEOUT_US)
                        if (i >= 0) {
                            val n = extractor.readSampleData(codec.getInputBuffer(i)!!, 0)
                            if (n < 0) {
                                codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(i, 0, n, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                    val o = codec.dequeueOutputBuffer(info, TIMEOUT_US)
                    if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        rate = codec.outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = codec.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    } else if (o >= 0) {
                        val buf = codec.getOutputBuffer(o)!!
                        buf.position(info.offset); buf.limit(info.offset + info.size)
                        val shorts = buf.order(ByteOrder.nativeOrder()).asShortBuffer()
                        while (shorts.hasRemaining()) samples.add(shorts.get())
                        codec.releaseOutputBuffer(o, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                    }
                }
                check(rate == SAMPLE_RATE) { "Clip $name is $rate Hz" }
                return samples.toMonoFloats(channels)
            } finally {
                codec.stop(); codec.release()
            }
        } finally {
            extractor.release()
        }
    }

    private suspend fun play(audio: FloatArray) {
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                .setSampleRate(SAMPLE_RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(SAMPLE_RATE * BUFFER_MS / 1000 * Float.SIZE_BYTES)
            .build()
        try {
            track.play()
            var from = 0
            while (from < audio.size) {
                currentCoroutineContext().ensureActive()
                val n = track.write(audio, from, minOf(CHUNK, audio.size - from), AudioTrack.WRITE_BLOCKING)
                check(n > 0) { "Audio output failed ($n)" }
                from += n
            }
            track.stop()
            delay(BUFFER_MS.toLong())   // let the last words play out
        } finally {
            runCatching { track.pause(); track.flush() }
            track.release()
        }
    }

    private class BytesSource(private val bytes: ByteArray) : MediaDataSource() {
        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
            if (position >= bytes.size) return -1
            val n = minOf(size, bytes.size - position.toInt())
            System.arraycopy(bytes, position.toInt(), buffer, offset, n)
            return n
        }
        override fun getSize() = bytes.size.toLong()
        override fun close() {}
    }

    private class ShortList {
        private var data = ShortArray(48_000)
        private var size = 0
        fun add(s: Short) {
            if (size == data.size) data = data.copyOf(size * 2)
            data[size++] = s
        }
        fun toMonoFloats(channels: Int) = FloatArray(size / channels) { i -> data[i * channels] / 32768f }
    }

    companion object {
        const val SAMPLE_RATE = 48_000
        private const val TAG = "ClipVoice"
        private const val DIR = "voice_clips"
        private const val PIECE_PAUSE_MS = 260
        private const val WORD_GAP_MS = 25
        private const val BUFFER_MS = 300
        private const val CHUNK = SAMPLE_RATE / 20
        private const val CACHED_CLIPS = 160
        private const val TIMEOUT_US = 10_000L
        private const val MAX_DECODE_ROUNDS = 20_000
    }
}
