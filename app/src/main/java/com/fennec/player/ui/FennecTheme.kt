package com.fennec.player.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Navy = Color(0xFF06152E)
val DeepNavy = Color(0xFF031027)
val PanelBlue = Color(0xFF0D2347)
val BrightBlue = Color(0xFF078EF5)
val CyanAccent = Color(0xFF17C8FF)
val SoftWhite = Color(0xFFEAF4FF)
val MutedText = Color(0xFFAABBD1)

private val FennecColors = darkColorScheme(
    primary = BrightBlue,
    secondary = CyanAccent,
    background = Navy,
    surface = PanelBlue,
    onPrimary = Color.White,
    onSecondary = DeepNavy,
    onBackground = SoftWhite,
    onSurface = SoftWhite,
    error = Color(0xFFFF6B75)
)

@Composable
fun FennecTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = FennecColors, content = content)
}
