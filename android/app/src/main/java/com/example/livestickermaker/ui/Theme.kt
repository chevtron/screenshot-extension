package com.example.livestickermaker.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Violet = Color(0xFF7C3AED)
private val Pink = Color(0xFFEC4899)

@Composable
fun LiveStickerTheme(content: @Composable () -> Unit) {
    val colors = if (isSystemInDarkTheme()) {
        darkColorScheme(primary = Color(0xFFA78BFA), secondary = Pink)
    } else {
        lightColorScheme(primary = Violet, secondary = Pink)
    }
    MaterialTheme(colorScheme = colors, content = content)
}
