package com.gustavo.escaner.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColors = darkColorScheme(
    primary = Color(0xFF82D5C3),
    onPrimary = Color(0xFF00382F),
    primaryContainer = Color(0xFF005046),
    onPrimaryContainer = Color(0xFFB9F3E5),
    secondary = Color(0xFFB1CCC4),
    onSecondary = Color(0xFF1D3530),
    secondaryContainer = Color(0xFF354B45),
    onSecondaryContainer = Color(0xFFCDE8E0),
    tertiary = Color(0xFFA7CDDF),
    onTertiary = Color(0xFF0D3445),
    background = Color(0xFF0C1211),
    onBackground = Color(0xFFE0E8E4),
    surface = Color(0xFF121B19),
    onSurface = Color(0xFFE0E8E4),
    surfaceVariant = Color(0xFF24312E),
    onSurfaceVariant = Color(0xFFC3CCC8),
    surfaceDim = Color(0xFF080D0C),
    surfaceBright = Color(0xFF293330),
    surfaceContainerLowest = Color(0xFF070B0A),
    surfaceContainerLow = Color(0xFF101816),
    surfaceContainer = Color(0xFF141D1B),
    surfaceContainerHigh = Color(0xFF1C2724),
    surfaceContainerHighest = Color(0xFF24312E),
    outline = Color(0xFF8D9793),
    outlineVariant = Color(0xFF3D4945),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    inverseSurface = Color(0xFF1C2724),
    inverseOnSurface = Color(0xFFE0E8E4),
    inversePrimary = Color(0xFF82D5C3),
    scrim = Color.Black,
)

@Composable
fun EscanerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColors,
        typography = Typography(),
        content = content,
    )
}
