package com.ahmedmunna.basseq.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Accent = Color(0xFFFF9800)
val Bg = Color(0xFF0B0B0D)
val Surface1 = Color(0xFF17181C)
val Surface2 = Color(0xFF24262C)
val TextDim = Color(0xFF8B8F98)

@Composable
fun BassEqTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent,
            onPrimary = Color.Black,
            background = Bg,
            surface = Surface1,
            onBackground = Color.White,
            onSurface = Color.White,
        ),
        content = content
    )
}
