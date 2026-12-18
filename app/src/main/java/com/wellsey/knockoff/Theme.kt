package com.wellsey.knockoff

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// The colours of fluorescent market price cards, and the marker pen used on them
val Ink = Color(0xFF17133A)
val Fluoro = Color(0xFFEBFF1F)
val Marker = FontFamily(Font(R.font.marker))

private val light = lightColorScheme(
    primary = Ink, onPrimary = Color.White,
    background = Color(0xFFF3F2FA), onBackground = Ink,
    surface = Color(0xFFF3F2FA), onSurface = Ink,
    surfaceVariant = Color(0xFFE2E0F0), onSurfaceVariant = Color(0xFF565172),
    surfaceContainer = Color.White, surfaceContainerHigh = Color.White, surfaceContainerLow = Color.White,
    secondaryContainer = Color(0xFFE2E0F0), onSecondaryContainer = Ink,
    outline = Color(0xFF8A86A3), outlineVariant = Color(0xFFD6D3E6),
    error = Color(0xFFB3123F),
)

private val dark = darkColorScheme(
    primary = Color(0xFFEDEBFA), onPrimary = Ink,
    background = Color(0xFF100D28), onBackground = Color(0xFFEDEBFA),
    surface = Color(0xFF100D28), onSurface = Color(0xFFEDEBFA),
    surfaceVariant = Color(0xFF2D2852), onSurfaceVariant = Color(0xFFB4AFD0),
    surfaceContainer = Color(0xFF1D193D), surfaceContainerHigh = Color(0xFF242047), surfaceContainerLow = Color(0xFF1D193D),
    secondaryContainer = Color(0xFF2D2852), onSecondaryContainer = Color(0xFFEDEBFA),
    outline = Color(0xFF7F7A9E), outlineVariant = Color(0xFF38335E),
    error = Color(0xFFFF8FA8),
)

@Composable
fun KnockOffTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) dark else light, content = content)

/** The spiky price sticker. */
object Sticker : Shape {
    private const val POINTS = 13

    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = Path()
        for (i in 0 until POINTS * 2) {
            val angle = PI * i / POINTS - 0.1
            val reach = if (i % 2 == 0) 1.0 else 0.78
            val x = size.width / 2 * (1 + reach * cos(angle)).toFloat()
            val y = size.height / 2 * (1 + reach * sin(angle)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return Outline.Generic(path)
    }
}
