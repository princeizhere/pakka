package app.pakka.core.voice

/**
 * Decides when the speaker has finished, from per-frame loudness. Pure logic so it can be tested.
 *
 * Calibrates the noise floor from the first frames, then needs [minSpeechMs] of speech before
 * [trailingSilenceMs] of quiet ends the utterance. [maxMs] caps the recording either way.
 */
class Endpointer(
    private val frameMs: Int = 20,
    private val calibrationMs: Int = 200,
    private val minSpeechMs: Int = 200,
    private val trailingSilenceMs: Int = 900,
    private val maxMs: Int = 8000,
    private val noWordsTimeoutMs: Int = 5000,
) {
    enum class State { CALIBRATING, WAITING, SPEECH, DONE, NO_SPEECH }

    var state = State.CALIBRATING
        private set
    private var elapsed = 0
    private var floorSum = 0.0
    private var floorFrames = 0
    private var floor = 0.0
    private var speechMs = 0
    private var silenceMs = 0

    /** Feed one frame's RMS (0..1 float samples). Returns the state after this frame. */
    fun feed(rms: Double): State {
        if (state == State.DONE || state == State.NO_SPEECH) return state
        elapsed += frameMs
        when (state) {
            State.CALIBRATING -> {
                floorSum += rms; floorFrames++
                if (elapsed >= calibrationMs) { floor = floorSum / floorFrames; state = State.WAITING }
            }
            State.WAITING, State.SPEECH -> {
                val loud = rms > maxOf(floor * 3.0, 0.01)
                if (loud) { speechMs += frameMs; silenceMs = 0 } else silenceMs += frameMs
                if (state == State.WAITING && speechMs >= minSpeechMs) state = State.SPEECH
                if (state == State.SPEECH && silenceMs >= trailingSilenceMs) state = State.DONE
                if (state == State.WAITING && elapsed >= noWordsTimeoutMs) state = State.NO_SPEECH
            }
            else -> {}
        }
        if (elapsed >= maxMs && state != State.NO_SPEECH) state = if (speechMs >= minSpeechMs) State.DONE else State.NO_SPEECH
        return state
    }
}
