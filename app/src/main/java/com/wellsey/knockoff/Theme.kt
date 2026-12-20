package com.wellsey.knockoff

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight

val Ink = Color(0xFF17133A)
/** The yellow of a fluorescent market price card. */
val Fluoro = Color(0xFFEBFF1F)
val Pink = Color(0xFFFF4F9A)

private val Bricolage = FontFamily(
    Font(R.font.bricolage_regular, FontWeight.Normal),
    Font(R.font.bricolage_bold, FontWeight.Bold),
    Font(R.font.bricolage_heavy, FontWeight.ExtraBold),
)

private val type = Typography().run {
    Typography(
        headlineLarge = headlineLarge.copy(fontFamily = Bricolage, fontWeight = FontWeight.ExtraBold),
        headlineSmall = headlineSmall.copy(fontFamily = Bricolage, fontWeight = FontWeight.ExtraBold),
        titleLarge = titleLarge.copy(fontFamily = Bricolage, fontWeight = FontWeight.ExtraBold),
        titleMedium = titleMedium.copy(fontFamily = Bricolage, fontWeight = FontWeight.Bold),
        bodyLarge = bodyLarge.copy(fontFamily = Bricolage),
        bodyMedium = bodyMedium.copy(fontFamily = Bricolage),
        bodySmall = bodySmall.copy(fontFamily = Bricolage),
        labelLarge = labelLarge.copy(fontFamily = Bricolage, fontWeight = FontWeight.Bold),
        labelMedium = labelMedium.copy(fontFamily = Bricolage, fontWeight = FontWeight.Bold),
    )
}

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
    background = Color(0xFF0E0C1F), onBackground = Color.White,
    surface = Color(0xFF0E0C1F), onSurface = Color.White,
    surfaceVariant = Color(0xFF2D2852), onSurfaceVariant = Color(0xFFBDB8D6),
    surfaceContainer = Color(0xFF1D193D), surfaceContainerHigh = Color(0xFF242047), surfaceContainerLow = Color(0xFF1D193D),
    secondaryContainer = Color(0xFF2D2852), onSecondaryContainer = Color.White,
    outline = Color(0xFF7F7A9E), outlineVariant = Color(0xFF38335E),
    error = Color(0xFFFF8FA8),
)

@Composable
fun KnockOffTheme(content: @Composable () -> Unit) {
    val night = isSystemInDarkTheme()
    val accent by Look.accent.collectAsState()
    val base = if (night) dark else light
    val scheme = if (accent == 0) base else Color(Suite.tuned(accent, night)).let { base.copy(primary = it, onPrimary = if (night) Ink else Color.White) }
    MaterialTheme(colorScheme = scheme, typography = type, content = content)
}

/** A card's background, and a shade that reads clearly on it. */
data class Accent(val back: Color, val text: Color)

private val accents = mapOf(
    OWN_REPO to Color(0xFF2CCB9A), "Adios" to Color(0xFFFF7C6B), "are-we-still-on" to Color(0xFFFFC95C),
    "bants-android" to Color(0xFFFFD23F), "Burrow" to Color(0xFFF2BC62), "dead-letter" to Color(0xFFFF8F7D),
    "gig-calendar" to Color(0xFFFFC93C), "Folio-For-Android" to Color(0xFFF08A6E), "Glimpse" to Color(0xFFB79BFF),
    "Natter" to Color(0xFF34D399), "PocketTool" to Color(0xFF8FA6FF), "Rudder" to Color(0xFFFF8A4C), "snippy" to Color(0xFFC792FC), "Sundial" to Color(0xFFFFA35C),
)
private val spares = listOf(Color(0xFF7FD8FF), Color(0xFFFF9AC6), Color(0xFFB6E56B), Color(0xFFC9B4FF), Color(0xFFFFC27A))

/** Each app's own colour. Apps we've not met get one that stays the same every time. */
fun accentOf(app: StoreApp): Accent {
    val back = accents[app.repo] ?: spares[app.repo.hashCode().mod(spares.size)]
    // A very dark version of the same colour, so it belongs to the card
    val text = Color(back.red * 0.14f, back.green * 0.12f, back.blue * 0.14f)
    return Accent(back, if (back.luminance() > 0.2f) text else Color.White)
}
