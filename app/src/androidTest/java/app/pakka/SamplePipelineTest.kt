package app.pakka

import android.graphics.Bitmap
import android.graphics.Color
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.pakka.agent.CheckAgent
import app.pakka.agent.Tracer
import app.pakka.core.cheque.DocKind
import app.pakka.core.cheque.DocumentNotVisibleException
import app.pakka.core.slip.Profile
import app.pakka.vision.ChequeReader
import app.pakka.vision.ImageSource
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/** The whole Check pipeline (real OCR included) on a device, over the bundled specimens. */
@RunWith(AndroidJUnit4::class)
class SamplePipelineTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val today = LocalDate.of(2026, 12, 15)   // the date written on the specimens

    private fun check(asset: String, kind: DocKind = DocKind.CHEQUE, profile: Profile? = null): CheckAgent.Result = runBlocking {
        val reader = ChequeReader()
        try {
            CheckAgent(context, reader).run(ImageSource.FromAsset("samples/$asset", asset), null, Tracer(), today, kind, profile)
                .also { Log.i("PakkaTest", "$asset ${it.reading} ${it.verdict.findings.map { f -> f.code }}") }
        } finally {
            reader.close()
        }
    }

    private fun CheckAgent.Result.codes() = verdict.findings.map { it.code }

    @Test fun correctChequePasses() {
        val r = check("cheque_ok.jpg")
        assertEquals(today, r.verdict.date)
        assertTrue("${r.codes()}", r.verdict.errors.isEmpty() && r.verdict.warnings.isEmpty())
    }

    @Test fun mismatchIsTheOnlyError() {
        val r = check("cheque_mismatch.jpg")
        assertEquals(listOf("WORDS_FIGURES_MISMATCH"), r.verdict.errors.map { it.code })
    }

    @Test fun staleUnsignedChequeIsCaught() {
        val r = check("cheque_stale_unsigned.jpg")
        assertEquals(setOf("DATE_STALE", "SIGNATURE_MISSING"), r.verdict.errors.map { it.code }.toSet())
    }

    @Test fun depositSlipMatchesTheSavedAccount() {
        val r = check("deposit_ok.jpg", DocKind.DEPOSIT_SLIP, Profile("Ramesh Kumar", "30124567890"))
        assertTrue("${r.codes()}", "ACCOUNT_MATCH" in r.codes() && "DATE_OK" in r.codes() && "PAN_REQUIRED" in r.codes())
    }

    @Test fun swappedAccountDigitsAreCaught() {
        val r = check("withdrawal_wrong_digit.jpg", DocKind.WITHDRAWAL_SLIP, Profile("Ramesh Kumar", "30124567890"))
        assertTrue("${r.codes()} ${r.reading.accountText}", "ACCOUNT_NEAR_MISS" in r.codes())
    }

    @Test fun emptyFrameGetsNoVerdict() {
        val blank = Bitmap.createBitmap(1600, 727, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK) }
        val reader = ChequeReader()
        try {
            assertThrows(DocumentNotVisibleException::class.java) {
                runBlocking { CheckAgent(context, reader).run(ImageSource.FromBitmap(blank), null, Tracer(), today) }
            }
        } finally {
            reader.close()
        }
    }
}
