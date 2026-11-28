package dev.pschmitt.alles.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.pschmitt.alles.R

/** The alles palette: near-black ground, one loud accent, three supporting hues. */
object Alles {
    val Ink = Color(0xFF0C0C0F)
    val Surface = Color(0xFF17171C)
    val SurfaceHigh = Color(0xFF1D1D23)
    val Outline = Color(0xFF2E2E36)
    val Text = Color(0xFFF4F4F1)
    val TextSoft = Color(0xFFCFCFD4)
    val Muted = Color(0xFF9A9AA3)
    val Faint = Color(0xFF45454D)
    val Lime = Color(0xFFC8F031)
    val Coral = Color(0xFFFF8A5C)
    val Sky = Color(0xFF8FB8FF)
    val Sun = Color(0xFFF5D547)

    /** Server palette slot name to colour. */
    fun slot(name: String): Color =
        when (name) {
            "lime" -> Lime
            "coral" -> Coral
            "sky" -> Sky
            "sun" -> Sun
            else -> Surface
        }

    fun onSlot(name: String): Color = if (name == "surface") Text else Ink
}

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun display(weight: Int) =
    Font(
        R.font.bricolage_grotesque,
        weight = FontWeight(weight),
        variationSettings =
            FontVariation.Settings(
                FontVariation.weight(weight),
                FontVariation.Setting("opsz", 96f),
            ),
    )

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun body(weight: Int) =
    Font(
        R.font.inter,
        weight = FontWeight(weight),
        variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
    )

val Display = FontFamily(display(500), display(700), display(800))
val Body = FontFamily(body(400), body(500), body(600), body(700))

private val typography =
    Typography(
        displayLarge =
            TextStyle(
                fontFamily = Display,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 60.sp,
                lineHeight = 57.sp,
                letterSpacing = (-0.03).em,
            ),
        displayMedium =
            TextStyle(
                fontFamily = Display,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 52.sp,
                lineHeight = 50.sp,
                letterSpacing = (-0.03).em,
            ),
        headlineMedium =
            TextStyle(
                fontFamily = Display,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 34.sp,
                lineHeight = 36.sp,
            ),
        headlineSmall =
            TextStyle(
                fontFamily = Display,
                fontWeight = FontWeight.Bold,
                fontSize = 26.sp,
                lineHeight = 29.sp,
            ),
        titleLarge =
            TextStyle(fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 22.sp),
        titleMedium =
            TextStyle(fontFamily = Body, fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
        bodyLarge =
            TextStyle(
                fontFamily = Body,
                fontWeight = FontWeight.Normal,
                fontSize = 17.sp,
                lineHeight = 25.sp,
            ),
        bodyMedium =
            TextStyle(
                fontFamily = Body,
                fontWeight = FontWeight.Normal,
                fontSize = 15.sp,
                lineHeight = 21.sp,
            ),
        labelLarge = TextStyle(fontFamily = Body, fontWeight = FontWeight.Bold, fontSize = 15.sp),
        labelMedium =
            TextStyle(
                fontFamily = Body,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                letterSpacing = 0.04.em,
            ),
    )

private val colors =
    darkColorScheme(
        primary = Alles.Lime,
        onPrimary = Alles.Ink,
        secondary = Alles.Coral,
        onSecondary = Alles.Ink,
        tertiary = Alles.Sky,
        onTertiary = Alles.Ink,
        background = Alles.Ink,
        onBackground = Alles.Text,
        surface = Alles.Ink,
        onSurface = Alles.Text,
        surfaceVariant = Alles.Surface,
        onSurfaceVariant = Alles.TextSoft,
        surfaceContainer = Alles.Surface,
        surfaceContainerHigh = Alles.SurfaceHigh,
        outline = Alles.Outline,
        error = Alles.Coral,
        onError = Alles.Ink,
    )

private val shapes =
    Shapes(
        small = RoundedCornerShape(14.dp),
        medium = RoundedCornerShape(22.dp),
        large = RoundedCornerShape(28.dp),
        extraLarge = RoundedCornerShape(34.dp),
    )

@Composable
fun AllesTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, typography = typography, shapes = shapes, content = content)
}
