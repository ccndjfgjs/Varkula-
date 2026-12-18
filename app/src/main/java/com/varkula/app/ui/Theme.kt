package com.varkula.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Тёплая палитра в духе популярных чат-клиентов: кремовый фон и терракотовый акцент.
private val Light = lightColorScheme(
    primary = Color(0xFFC15F3C),
    onPrimary = Color.White,
    background = Color(0xFFF9F5F0),
    onBackground = Color(0xFF2B2A27),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF2B2A27),
    surfaceVariant = Color(0xFFF0EBE3),
    onSurfaceVariant = Color(0xFF6B675E),
    secondaryContainer = Color(0xFFEFE6DA),
    onSecondaryContainer = Color(0xFF2B2A27),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFE08A67),
    onPrimary = Color(0xFF2B1B12),
    background = Color(0xFF262624),
    onBackground = Color(0xFFF0EEE6),
    surface = Color(0xFF30302E),
    onSurface = Color(0xFFF0EEE6),
    surfaceVariant = Color(0xFF3A3A37),
    onSurfaceVariant = Color(0xFFB7B3A7),
    secondaryContainer = Color(0xFF3F3B36),
    onSecondaryContainer = Color(0xFFF0EEE6),
)

@Composable
fun VarkulaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        content = content,
    )
}
