package de.kontoradar.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val RadarTeal = Color(0xFF0F5C54)
val RadarTealContainer = Color(0xFFD5EFEA)
val RadarAmber = Color(0xFF8C4A00)
val RadarAmberContainer = Color(0xFFFFE7CC)
val RadarCoral = Color(0xFF9E1C24)
val RadarCoralContainer = Color(0xFFFFDAD9)
val RadarSurface = Color(0xFFF6F8F7)

private val LightColors = lightColorScheme(
    primary = RadarTeal,
    onPrimary = Color.White,
    primaryContainer = RadarTealContainer,
    onPrimaryContainer = Color(0xFF00201C),
    secondary = RadarAmber,
    onSecondary = Color.White,
    secondaryContainer = RadarAmberContainer,
    onSecondaryContainer = Color(0xFF2D1600),
    error = RadarCoral,
    errorContainer = RadarCoralContainer,
    onErrorContainer = Color(0xFF410006),
    background = RadarSurface,
    surface = Color.White,
    onSurface = Color(0xFF141D1C),
    surfaceVariant = Color(0xFFE7ECEA),
    onSurfaceVariant = Color(0xFF434C4A)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF7FD6CA),
    onPrimary = Color(0xFF003731),
    primaryContainer = Color(0xFF0F4F48),
    onPrimaryContainer = Color(0xFFD5EFEA),
    secondary = Color(0xFFFFB873),
    onSecondary = Color(0xFF4A2800),
    secondaryContainer = Color(0xFF5E3500),
    onSecondaryContainer = Color(0xFFFFE7CC),
    error = Color(0xFFFFB3B0),
    errorContainer = Color(0xFF7A1019),
    onErrorContainer = Color(0xFFFFDAD9),
    background = Color(0xFF0F1514),
    surface = Color(0xFF172120),
    onSurface = Color(0xFFDDE4E2),
    surfaceVariant = Color(0xFF263231),
    onSurfaceVariant = Color(0xFFBAC9C6)
)

@Composable
fun KontoRadarTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        content = content
    )
}
