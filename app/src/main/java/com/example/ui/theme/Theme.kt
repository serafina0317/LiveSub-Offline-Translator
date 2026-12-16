package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LumaColorScheme = darkColorScheme(
    primary = LumaIceMistAccent,
    onPrimary = LumaBgTop,
    primaryContainer = Color(0xFF233347),
    onPrimaryContainer = LumaTextPrimary,
    secondary = Color(0xFF9EB4CA),
    onSecondary = LumaBgTop,
    secondaryContainer = Color(0xFF1C2939),
    onSecondaryContainer = LumaIceMistAccent,
    tertiary = LumaStatusGreen,
    onTertiary = LumaBgTop,
    background = LumaBgTop,
    onBackground = LumaTextPrimary,
    surface = LumaFrostedSurface,
    onSurface = LumaTextPrimary,
    surfaceVariant = LumaElevatedSurface,
    onSurfaceVariant = LumaTextSecondary,
    outline = LumaHairline,
    outlineVariant = LumaHairline,
    error = LumaErrorSoft,
    onError = Color(0xFF2B0B0E),
    errorContainer = LumaErrorContainer,
    onErrorContainer = Color(0xFFFAD2CF)
)

@Composable
fun MyApplicationTheme(
    @Suppress("UNUSED_PARAMETER") darkTheme: Boolean = true,
    @Suppress("UNUSED_PARAMETER") dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = LumaColorScheme,
        typography = Typography,
        content = content
    )
}
