package com.smartcar.control.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** NEON DOMINION color tokens — COMPOSE_SPEC v1. Protocol logic unchanged. */
object NdColors {
    val Bg = Color(0xFF070B12)
    val Surface = Color(0xFF0E1520)
    val Card = Color(0xCC121A28)
    val Stroke = Color(0xFF1E3A5F)
    val Cyan = Color(0xFF00E5FF)
    val CyanDim = Color(0x6600E5FF)
    val Magenta = Color(0xFFFF2BD6)
    val Orange = Color(0xFFFF9100)
    val Ok = Color(0xFF00E676)
    val Warn = Color(0xFFFFB300)
    val Bad = Color(0xFFFF1744)
    val EStop = Color(0xFFFF1744)
    val EStopGlow = Color(0x66FF1744)
    val TextPrimary = Color(0xFFE8F1FF)
    val TextMuted = Color(0xFF8A9BB5)
}

object NdType {
    val Display = 48.sp
    val Title = 18.sp
    val Body = 14.sp
    val Caption = 11.sp
    val Mono = FontFamily.Monospace
}

object NdSpace {
    val Xs = 4.dp
    val Sm = 8.dp
    val Md = 12.dp
    val Lg = 16.dp
    val Xl = 24.dp
}

object NdRadius {
    val Card = 12.dp
    val Chip = 8.dp
    val Pill = 999.dp
}

enum class NdStatus { Ok, Warn, Bad }

fun NdStatus.toColor(): Color = when (this) {
    NdStatus.Ok -> NdColors.Ok
    NdStatus.Warn -> NdColors.Warn
    NdStatus.Bad -> NdColors.Bad
}

private val NdDarkScheme = darkColorScheme(
    primary = NdColors.Cyan,
    onPrimary = NdColors.Bg,
    secondary = NdColors.Magenta,
    background = NdColors.Bg,
    surface = NdColors.Surface,
    onBackground = NdColors.TextPrimary,
    onSurface = NdColors.TextPrimary,
    error = NdColors.Bad,
)

@Composable
fun NdTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = NdDarkScheme,
        typography = MaterialTheme.typography.copy(
            // bodyLarge is the default LocalTextStyle. Material 3 ships it with a
            // fixed 24sp line height, so every Text that only sets a small
            // fontSize (6–9sp across the HUD) still reserved 24sp per line and
            // was clipped inside compact rows. Let line height follow font size.
            bodyLarge = MaterialTheme.typography.bodyLarge.copy(lineHeight = TextUnit.Unspecified),
            displayLarge = TextStyle(
                fontSize = NdType.Display,
                fontWeight = FontWeight.Bold,
                color = NdColors.TextPrimary,
                fontFamily = NdType.Mono,
            ),
            titleMedium = TextStyle(
                fontSize = NdType.Title,
                fontWeight = FontWeight.SemiBold,
                color = NdColors.TextPrimary,
            ),
            bodyMedium = TextStyle(
                fontSize = NdType.Body,
                color = NdColors.TextPrimary,
            ),
            labelSmall = TextStyle(
                fontSize = NdType.Caption,
                color = NdColors.TextMuted,
            ),
        ),
        content = content,
    )
}
