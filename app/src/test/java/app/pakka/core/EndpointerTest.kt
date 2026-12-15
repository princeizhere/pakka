package app.pakka.core

import app.pakka.core.voice.Endpointer
import app.pakka.core.voice.Endpointer.State
import org.junit.Assert.assertEquals
import org.junit.Test

class EndpointerTest {
    private fun run(e: Endpointer, vararg parts: Pair<Double, Int>): State {
        var s = e.state
        for ((rms, ms) in parts) repeat(ms / 20) { s = e.feed(rms) }
        return s
    }

    @Test fun endsAfterSpeechThenSilence() {
        assertEquals(State.DONE, run(Endpointer(), 0.002 to 200, 0.1 to 1200, 0.002 to 1000))
    }

    @Test fun shortPauseInsideSpeechDoesNotEnd() {
        assertEquals(State.SPEECH, run(Endpointer(), 0.002 to 200, 0.1 to 600, 0.002 to 400, 0.1 to 400))
    }

    @Test fun silenceOnlyTimesOut() {
        assertEquals(State.NO_SPEECH, run(Endpointer(), 0.002 to 6000))
    }

    @Test fun clickIsNotSpeech() {
        assertEquals(State.WAITING, run(Endpointer(), 0.002 to 200, 0.2 to 100, 0.002 to 1000))
    }

    @Test fun noisyRoomRaisesTheBar() {
        // Fan noise at 0.03: speech must be well above it.
        assertEquals(State.WAITING, run(Endpointer(), 0.03 to 200, 0.05 to 1000))
        assertEquals(State.DONE, run(Endpointer(), 0.03 to 200, 0.2 to 800, 0.03 to 1000))
    }

    @Test fun longSpeechIsCapped() {
        assertEquals(State.DONE, run(Endpointer(), 0.002 to 200, 0.1 to 9000))
    }
}
