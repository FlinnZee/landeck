package com.tknirmal.landeck.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tknirmal.landeck.R

/**
 * One near-black ground, surfaces separated by a step of lightness (never a shadow), ink in two
 * greys, and a single cyan that only ever marks live data, the connection and the one main action.
 */
object Ld {
    val Ground = Color(0xFF0A0B0C)
    val Sunken = Color(0xFF0E0F10)
    val Surface = Color(0xFF141517)
    val Raised = Color(0xFF1C1D20)
    val Pressed = Color(0xFF26282B)
    val Line = Color(0xFF232529)
    val Outline = Color(0xFF383B40)

    val Ink = Color(0xFFF3F4F5)
    val Ink2 = Color(0xFFB2B6BC)
    val Ink3 = Color(0xFF8B9097)

    val Accent = Color(0xFF22D3EE)
    val AccentInk = Color(0xFF032A31)
    val AccentTint = Color(0xFF0C2429)

    val Danger = Color(0xFFF2626E)
    val DangerTint = Color(0xFF2A1416)
    val Warn = Color(0xFFF2B544)
    val WarnTint = Color(0xFF2A2212)
    val Good = Color(0xFF41C47E)
    val GoodTint = Color(0xFF12261B)

    val Scrim = Color(0xB3000000)
}

private fun manrope(weight: Int) = Font(
    R.font.manrope,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

val Manrope = FontFamily(
    manrope(400), manrope(500), manrope(600), manrope(700), manrope(800),
)

private val trim = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

/** Six sizes do all the work. Figures use tabular digits so live numbers don't jitter. */
object Type {
    private val base = TextStyle(fontFamily = Manrope, color = Ld.Ink, lineHeightStyle = trim)
    val Figure = base.copy(fontSize = 40.sp, lineHeight = 44.sp, fontWeight = FontWeight(700),
        letterSpacing = (-1.2).sp, fontFeatureSettings = "tnum")
    val Title = base.copy(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight(700), letterSpacing = (-0.5).sp)
    val Heading = base.copy(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight(700), letterSpacing = (-0.2).sp)
    val Body = base.copy(fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight(500))
    val Label = base.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight(600))
    val Meta = base.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight(500), color = Ld.Ink3)
    val Num = Body.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight(600))
}

object Dims {
    val Pad = 20.dp
    val Gap = 12.dp
    val CardRadius = 24.dp
    val ControlRadius = 16.dp
    val Touch = 48.dp
}

/** Motion: springs everywhere, nothing linear. Presses settle fast, screens glide. */
object Motion {
    val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val Exit = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
    fun <T> press() = spring<T>(dampingRatio = 0.55f, stiffness = 900f)
    fun <T> settle() = spring<T>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
    fun <T> bouncy() = spring<T>(dampingRatio = 0.72f, stiffness = Spring.StiffnessLow)
    val slide = spring(dampingRatio = 0.9f, stiffness = 420f, visibilityThreshold = IntOffset(1, 1))
}

@Composable
fun LanDeckTheme(content: @Composable () -> Unit) {
    val scheme = darkColorScheme(
        primary = Ld.Accent, onPrimary = Ld.AccentInk,
        background = Ld.Ground, onBackground = Ld.Ink,
        surface = Ld.Surface, onSurface = Ld.Ink,
        surfaceVariant = Ld.Raised, onSurfaceVariant = Ld.Ink2,
        outline = Ld.Outline, error = Ld.Danger,
    )
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(
            LocalContentColor provides Ld.Ink,
            LocalTextSelectionColors provides TextSelectionColors(Ld.Accent, Ld.Accent.copy(alpha = 0.3f)),
            content = content,
        )
    }
}
