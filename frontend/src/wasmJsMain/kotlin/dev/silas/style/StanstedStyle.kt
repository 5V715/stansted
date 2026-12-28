package dev.silas.style

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val lightColors =
    lightColorScheme(
        primary = Color(0xFF1F5FA8),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFD6E3FF),
        onPrimaryContainer = Color(0xFF001B3D),
        secondaryContainer = Color(0xFFDCE2F2),
        onSecondaryContainer = Color(0xFF141C29),
        background = Color(0xFFF7F8FB),
        surface = Color(0xFFF7F8FB),
        surfaceContainerLow = Color(0xFFFFFFFF),
        surfaceContainer = Color(0xFFEEF0F5),
        surfaceContainerHigh = Color(0xFFE6E9EF),
        surfaceVariant = Color(0xFFE0E3EB),
        outlineVariant = Color(0xFFD3D7E0),
    )

private val darkColors =
    darkColorScheme(
        primary = Color(0xFFA9C7FF),
        onPrimary = Color(0xFF00305F),
        primaryContainer = Color(0xFF0D4786),
        onPrimaryContainer = Color(0xFFD6E3FF),
        secondaryContainer = Color(0xFF2B3342),
        onSecondaryContainer = Color(0xFFDCE2F2),
        background = Color(0xFF111318),
        surface = Color(0xFF111318),
        surfaceContainerLow = Color(0xFF191C21),
        surfaceContainer = Color(0xFF1D2026),
        surfaceContainerHigh = Color(0xFF272A31),
        surfaceVariant = Color(0xFF2B2F37),
        outlineVariant = Color(0xFF3A3F49),
    )

@Composable
fun StanstedTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) darkColors else lightColors,
        content = content,
    )
}
