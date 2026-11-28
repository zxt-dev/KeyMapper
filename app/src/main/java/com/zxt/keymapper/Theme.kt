package com.zxt.keymapper

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Bg = Color(0xFF0E1116)
val Surface1 = Color(0xFF161B22)
val Surface2 = Color(0xFF1E2430)
val Outline = Color(0xFF2A3342)
val Accent = Color(0xFF7C5CFF)
val Teal = Color(0xFF22D3A5)
val Pink = Color(0xFFFF5C93)
val Orange = Color(0xFFFF9F43)
val Danger = Color(0xFFFF5C7A)
val TextHi = Color(0xFFEAF0F7)
val TextLo = Color(0xFF8B97A8)

@Composable
fun KeyMapperTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent,
            onPrimary = Color.White,
            secondary = Teal,
            background = Bg,
            surface = Surface1,
            onSurface = TextHi,
            onBackground = TextHi,
            surfaceVariant = Surface2,
            onSurfaceVariant = TextLo,
            error = Danger,
            outline = Outline
        ),
        content = content
    )
}
