package kz.aizer.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import kz.aizer.app.R

object AizerColors {
    // Primary dark charcoal from reference image
    val Ink = Color(0xFF1E1F24)
    val InkSoft = Color(0xFF3A3D47)
    val InkMuted = Color(0xFF6B7080)
    val InkHint = Color(0xFF9399A8)

    // Frosted surfaces
    val GlassFill = Color(0xB8FFFFFF)       // ~72% white
    val GlassFillStrong = Color(0xDBFFFFFF) // ~86% white
    val GlassBorder = Color(0xD9FFFFFF)
    val DividerSubtle = Color(0x181E1F24)

    // Mesh background stops (top-left teal -> center pearl -> bottom lavender/pink)
    val MeshTopLeft = Color(0xFFC8DFE5)
    val MeshTopRight = Color(0xFFD9E7ED)
    val MeshMid = Color(0xFFEEEFF6)
    val MeshBottomLeft = Color(0xFFE7D6EE)
    val MeshBottomRight = Color(0xFFEFD0E7)

    // Status dot tones
    val MintOk = Color(0xFF4BB59A)
    val SkyActive = Color(0xFF5FAFD0)
    val VioletVideo = Color(0xFF8C7AE6)
    val AmberWait = Color(0xFFE2A84B)
    val RoseError = Color(0xFFD96C7E)

    // Dot-grid inactive cell
    val DotIdle = Color(0x99FFFFFF)
    val DotIdleDark = Color(0x38FFFFFF)

    // Pastel language card gradients (0: lavender/pink, 1: peach/rose, 2: mint/sky)
    fun cardGradient(palette: Int): Brush = when (palette % 3) {
        0 -> Brush.linearGradient(listOf(Color(0xFFE9C7ED), Color(0xFFDADDF5)))
        1 -> Brush.linearGradient(listOf(Color(0xFFF3DCA9), Color(0xFFEFC5CB)))
        else -> Brush.linearGradient(listOf(Color(0xFFC3E2E6), Color(0xFFDCE4F4)))
    }

    fun cardGradientSolid(palette: Int): Pair<Color, Color> = when (palette % 3) {
        0 -> Color(0xFFE9C7ED) to Color(0xFFDADDF5)
        1 -> Color(0xFFF3DCA9) to Color(0xFFEFC5CB)
        else -> Color(0xFFC3E2E6) to Color(0xFFDCE4F4)
    }

    val meshBackgroundBrush = Brush.verticalGradient(
        colorStops = arrayOf(
            0.0f to MeshTopLeft,
            0.34f to MeshTopRight,
            0.62f to MeshMid,
            0.86f to MeshBottomLeft,
            1.0f to MeshBottomRight
        )
    )
}

@OptIn(ExperimentalTextApi::class)
val OnestFontFamily: FontFamily = FontFamily(
    Font(
        resId = R.font.onest_variable,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400))
    ),
    Font(
        resId = R.font.onest_variable,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(FontVariation.weight(500))
    ),
    Font(
        resId = R.font.onest_variable,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(600))
    ),
    Font(
        resId = R.font.onest_variable,
        weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(FontVariation.weight(700))
    ),
    Font(
        resId = R.font.onest_variable,
        weight = FontWeight.ExtraBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(800))
    )
)

private val AizerTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = OnestFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.6).sp,
        color = AizerColors.Ink
    ),
    headlineMedium = TextStyle(
        fontFamily = OnestFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.4).sp,
        color = AizerColors.Ink
    ),
    titleLarge = TextStyle(
        fontFamily = OnestFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.2).sp,
        color = AizerColors.Ink
    ),
    titleMedium = TextStyle(
        fontFamily = OnestFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        color = AizerColors.Ink
    ),
    bodyLarge = TextStyle(
        fontFamily = OnestFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 21.sp,
        color = AizerColors.Ink
    ),
    bodyMedium = TextStyle(
        fontFamily = OnestFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        lineHeight = 19.sp,
        color = AizerColors.InkMuted
    ),
    labelLarge = TextStyle(
        fontFamily = OnestFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        color = AizerColors.Ink
    ),
    labelMedium = TextStyle(
        fontFamily = OnestFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = AizerColors.InkSoft
    ),
    labelSmall = TextStyle(
        fontFamily = OnestFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        color = AizerColors.InkMuted
    )
)

private val AizerColorScheme = lightColorScheme(
    primary = AizerColors.Ink,
    onPrimary = Color.White,
    secondary = AizerColors.SkyActive,
    onSecondary = Color.White,
    background = AizerColors.MeshMid,
    onBackground = AizerColors.Ink,
    surface = Color.White,
    onSurface = AizerColors.Ink,
    surfaceVariant = AizerColors.GlassFill,
    onSurfaceVariant = AizerColors.InkMuted,
    error = AizerColors.RoseError
)

@Composable
fun AizerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AizerColorScheme,
        typography = AizerTypography,
        content = content
    )
}
