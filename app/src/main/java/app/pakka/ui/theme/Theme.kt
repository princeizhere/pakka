package app.pakka.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp
import app.pakka.R
import app.pakka.core.cheque.Severity

/**
 * Pakka's colours come from the paper it checks: the pale green of cheque security print, the deep
 * green of bank stationery, and pen blue, which is used only for what is (or should be) handwritten.
 */
object Pk {
    val Ink = Color(0xFF14231F)
    val InkSoft = Color(0xFF53625D)
    val Line = Color(0xFFDCE4E0)
    val Ground = Color(0xFFF3F6F4)
    val Card = Color.White
    val Leaf = Color(0xFFE6F0EB)
    val LeafPrint = Color(0xFF9CC4B3)

    val Brand = Color(0xFF0B4A3C)
    val OnBrandSoft = Color(0xFFB5D3C8)
    val Pen = Color(0xFF1D3F9E)

    val Pass = Color(0xFF17795A)
    val Amber = Color(0xFF8F5B00)
    val Red = Color(0xFFB3261E)

    fun color(s: Severity?) = when (s) {
        Severity.ERROR -> Red
        Severity.WARNING -> Amber
        Severity.TIP -> Pen
        Severity.PASS -> Pass
        null -> InkSoft
    }
}

/**
 * Anek: one Indian family drawn for Devanagari and Latin together, so mixed lines sit evenly.
 * The bundled file has rebalanced vertical metrics (tools/balance_font.py).
 */
@OptIn(ExperimentalTextApi::class)
private fun anek(weight: Int, width: Float = 100f) = Font(
    R.font.anek, FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight), FontVariation.width(width)),
)

val Anek = FontFamily(anek(400), anek(500), anek(600))
private val AnekDisplay = FontFamily(anek(600, width = 88f))

/** Only for text that stands for handwriting on paper. */
val Handwriting = FontFamily(Font(R.font.kalam))

private val Centred = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

private fun text(size: Int, line: Int, weight: FontWeight = FontWeight.Normal, family: FontFamily = Anek) =
    TextStyle(fontFamily = family, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, lineHeightStyle = Centred)

private val type = Typography(
    displayLarge = text(38, 44, FontWeight.SemiBold, AnekDisplay),
    headlineLarge = text(30, 38, FontWeight.SemiBold, AnekDisplay),
    headlineMedium = text(24, 31, FontWeight.SemiBold, AnekDisplay),
    titleLarge = text(19, 26, FontWeight.SemiBold),
    titleMedium = text(17, 24, FontWeight.Medium),
    bodyLarge = text(16, 24),
    bodyMedium = text(15, 21),
    bodySmall = text(13, 18),
    labelLarge = text(16, 22, FontWeight.Medium),
    labelMedium = text(13, 18, FontWeight.Medium),
)

@Composable
fun PakkaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Pk.Brand,
            onPrimary = Color.White,
            secondary = Pk.Pass,
            background = Pk.Ground,
            surface = Pk.Card,
            onSurface = Pk.Ink,
            onSurfaceVariant = Pk.InkSoft,
            onBackground = Pk.Ink,
            error = Pk.Red,
            outline = Pk.Line,
        ),
        typography = type,
        content = content,
    )
}
