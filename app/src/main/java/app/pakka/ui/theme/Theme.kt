package app.pakka.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.pakka.core.cheque.Severity

object Pk {
    val Ink = Color(0xFF0F1B33)
    val InkSoft = Color(0xFF4A5670)
    val Line = Color(0xFFE2E6EE)
    val Mist = Color(0xFFF3F5F9)
    val Card = Color.White
    val Paper = Color(0xFFF6F1E7)
    val Green = Color(0xFF0E9F6E)
    val GreenTint = Color(0xFFE3F6EE)
    val Red = Color(0xFFD92D20)
    val RedTint = Color(0xFFFDECEA)
    val Amber = Color(0xFFDB8B00)
    val AmberTint = Color(0xFFFFF4DB)
    val Blue = Color(0xFF2457F5)
    val BlueTint = Color(0xFFE6EDFF)

    fun color(s: Severity?) = when (s) {
        Severity.ERROR -> Red
        Severity.WARNING -> Amber
        Severity.TIP -> Blue
        Severity.PASS -> Green
        null -> InkSoft
    }

    fun tint(s: Severity?) = when (s) {
        Severity.ERROR -> RedTint
        Severity.WARNING -> AmberTint
        Severity.TIP -> BlueTint
        Severity.PASS -> GreenTint
        null -> Mist
    }
}

private val type = Typography(
    displayLarge = TextStyle(fontSize = 44.sp, lineHeight = 46.sp, fontWeight = FontWeight.Black, letterSpacing = (-1).sp),
    headlineLarge = TextStyle(fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontSize = 24.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontSize = 15.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold),
)

@Composable
fun PakkaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Pk.Ink,
            onPrimary = Color.White,
            secondary = Pk.Green,
            background = Pk.Mist,
            surface = Pk.Card,
            onSurface = Pk.Ink,
            onBackground = Pk.Ink,
            error = Pk.Red,
            outline = Pk.Line,
        ),
        typography = type,
        content = content,
    )
}
